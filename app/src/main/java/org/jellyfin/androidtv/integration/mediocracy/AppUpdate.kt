package org.jellyfin.androidtv.integration.mediocracy

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Request
import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.HttpClientOptions
import org.jellyfin.sdk.api.okhttp.OkHttpFactory
import timber.log.Timber
import java.io.File
import kotlin.time.Duration.Companion.seconds

@Serializable
private data class GitHubRelease(
	@SerialName("tag_name") val tagName: String = "",
	val name: String = "",
	@SerialName("html_url") val htmlUrl: String = "",
	val assets: List<GitHubAsset> = emptyList(),
)

@Serializable
private data class GitHubAsset(
	val name: String = "",
	val size: Long = 0,
	@SerialName("browser_download_url") val browserDownloadUrl: String = "",
)

@Serializable
data class AppUpdateInfo(
	val source: String = "",
	val repo: String = "",
	val tag: String = "",
	val version: String = "",
	val name: String = "",
	@SerialName("html_url") val htmlUrl: String = "",
	val channel: String = "",
	@SerialName("asset_name") val assetName: String = "",
	@SerialName("asset_size") val assetSize: Long = 0,
	@SerialName("download_url") val downloadUrl: String = "",
)

object AppVersions {
	fun normalize(raw: String): String = raw.trim().removePrefix("v").removePrefix("V")

	fun compare(current: String, latest: String): Int {
		val left = parts(normalize(current))
		val right = parts(normalize(latest))
		for (i in 0 until 3) {
			val diff = left.core[i].compareTo(right.core[i])
			if (diff != 0) return diff
		}
		return left.pre.compareTo(right.pre)
	}

	fun isNewer(current: String, latest: String): Boolean = compare(current, latest) < 0

	private data class VersionParts(val core: IntArray, val pre: Int)

	private fun parts(version: String): VersionParts {
		val dash = version.indexOf('-')
		val core = if (dash >= 0) version.substring(0, dash) else version
		val pre = if (dash >= 0) version.substring(dash + 1) else ""
		val nums = core.split('.').map { it.toIntOrNull() ?: 0 }
		val padded = IntArray(3) { index -> nums.getOrElse(index) { 0 } }
		val preRank = when {
			pre.isBlank() -> 1000
			else -> pre.substringAfter('.', pre).filter { it.isDigit() }.toIntOrNull() ?: 0
		}
		return VersionParts(padded, preRank)
	}
}

class AppUpdater(
	private val api: ApiClient,
	private val okHttpFactory: OkHttpFactory,
	private val httpClientOptions: HttpClientOptions,
) {
	private val json = Json { ignoreUnknownKeys = true; isLenient = true }

	fun currentVersion(): String = AppVersions.normalize(BuildConfig.VERSION_NAME)

	fun channel(): String = if (BuildConfig.DEBUG) "debug" else "release"

	suspend fun checkLatest(): Result<AppUpdateInfo> = withContext(Dispatchers.IO) {
		val gateway = checkGateway()
		if (gateway.isSuccess) return@withContext gateway
		val github = checkGitHubPublic()
		if (github.isSuccess) return@withContext github
		Result.failure(gateway.exceptionOrNull() ?: github.exceptionOrNull() ?: IllegalStateException("update check failed"))
	}

	suspend fun download(context: Context, info: AppUpdateInfo, onProgress: (Long, Long) -> Unit): Result<File> =
		withContext(Dispatchers.IO) {
			runCatching {
				val path = info.downloadUrl.ifBlank { "/mediocracy/app/apk?channel=${channel()}" }
				val githubDownload = path.startsWith("https://github.com/") || path.startsWith("https://api.github.com/")
				val request = if (githubDownload) {
					Request.Builder().url(path).get()
						.header("Accept", "application/octet-stream")
						.header("User-Agent", "Mediocracy-TV")
						.build()
				} else {
					val (base, token) = authHeaders() ?: error("Sign in to download the update")
					val url = if (path.startsWith("http")) path else "$base$path"
					Request.Builder().url(url).get()
						.header("X-Emby-Token", token)
						.header("Authorization", authValue(token))
						.build()
				}
				val options = httpClientOptions.copy(
					requestTimeout = 180.seconds,
					socketTimeout = 180.seconds,
				)
				val dir = File(context.cacheDir, "updates").apply { mkdirs() }
				val target = File(dir, info.assetName.ifBlank { "mediocracy-update.apk" })
				okHttpFactory.createClient(options).newCall(request).execute().use { resp ->
					if (!resp.isSuccessful) error(resp.body?.string()?.ifBlank { "HTTP ${resp.code}" } ?: "HTTP ${resp.code}")
					val body = resp.body ?: error("empty download")
					val total = body.contentLength().takeIf { it > 0 } ?: info.assetSize
					body.byteStream().use { input ->
						target.outputStream().use { output ->
							val buffer = ByteArray(64 * 1024)
							var copied = 0L
							while (true) {
								val read = input.read(buffer)
								if (read < 0) break
								output.write(buffer, 0, read)
								copied += read
								onProgress(copied, total)
							}
						}
					}
				}
				if (target.length() <= 0L) error("downloaded APK is empty")
				target
			}.onFailure { Timber.w(it, "app update download failed") }
		}

	fun canInstall(context: Context): Boolean =
		Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

	fun openInstallPermission(context: Context) {
		val intent = Intent(
			Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
			Uri.parse("package:${context.packageName}"),
		).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
		context.startActivity(intent)
	}

	fun install(context: Context, apk: File) {
		val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
		val intent = Intent(Intent.ACTION_VIEW).apply {
			setDataAndType(uri, "application/vnd.android.package-archive")
			addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
			addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
		}
		context.startActivity(intent)
	}

	private fun checkGateway(): Result<AppUpdateInfo> = runCatching {
		val (base, token) = authHeaders() ?: error("Sign in to check for updates")
		val request = Request.Builder()
			.url("$base/mediocracy/app/update?channel=${channel()}")
			.get()
			.header("X-Emby-Token", token)
			.header("Authorization", authValue(token))
			.build()
		okHttpFactory.createClient(httpClientOptions).newCall(request).execute().use { resp ->
			val body = resp.body?.string().orEmpty()
			if (!resp.isSuccessful) error(body.ifBlank { "HTTP ${resp.code}" })
			json.decodeFromString(AppUpdateInfo.serializer(), body)
		}
	}.onFailure { Timber.w(it, "gateway update check failed") }

	private fun checkGitHubPublic(): Result<AppUpdateInfo> = runCatching {
		val request = Request.Builder()
			.url("https://api.github.com/repos/alexiscaspell/Mediocracy/releases/latest")
			.get()
			.header("Accept", "application/vnd.github+json")
			.header("User-Agent", "Mediocracy-TV")
			.build()
		okHttpFactory.createClient(httpClientOptions).newCall(request).execute().use { resp ->
			val body = resp.body?.string().orEmpty()
			if (!resp.isSuccessful) error("GitHub release lookup failed (${resp.code})")
			val release = json.decodeFromString(GitHubRelease.serializer(), body)
			val asset = release.assets.firstOrNull { asset ->
				val name = asset.name.lowercase()
				name.endsWith(".apk") && if (channel() == "debug") name.contains("debug") else !name.contains("debug")
			} ?: release.assets.firstOrNull { it.name.lowercase().endsWith(".apk") }
				?: error("Latest GitHub release has no APK")
			AppUpdateInfo(
				source = "github",
				repo = "alexiscaspell/Mediocracy",
				tag = release.tagName,
				version = AppVersions.normalize(release.tagName),
				name = release.name,
				htmlUrl = release.htmlUrl,
				channel = channel(),
				assetName = asset.name,
				assetSize = asset.size,
				downloadUrl = asset.browserDownloadUrl,
			)
		}
	}.onFailure { Timber.w(it, "github update check failed") }

	private fun authHeaders(): Pair<String, String>? {
		val base = api.baseUrl?.trimEnd('/') ?: return null
		val token = api.accessToken ?: return null
		return base to token
	}

	private fun authValue(token: String) =
		"""MediaBrowser Client="Mediocracy TV", Device="Android TV", DeviceId="tv", Version="1.0.0", Token="$token""""
}
