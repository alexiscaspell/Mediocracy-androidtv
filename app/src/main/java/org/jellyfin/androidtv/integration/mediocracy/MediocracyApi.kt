package org.jellyfin.androidtv.integration.mediocracy

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.HttpClientOptions
import org.jellyfin.sdk.api.okhttp.OkHttpFactory
import timber.log.Timber
import java.io.File
import kotlin.time.Duration.Companion.seconds

@Serializable
data class SubtitleOffset(
	@SerialName("item_id") val itemId: String,
	@SerialName("stream_key") val streamKey: String,
	@SerialName("offset_seconds") val offsetSeconds: Double = 0.0,
	val label: String = "",
)

@Serializable
private data class SubtitleOffsetList(val offsets: List<SubtitleOffset> = emptyList())

@Serializable
data class TorrentHit(
	val title: String = "",
	val magnet: String = "",
	@SerialName("size_bytes") val sizeBytes: Long = 0,
	val seeders: Int = 0,
	val leechers: Int = 0,
	val indexer: String = "",
	@SerialName("vendor_id") val vendorId: String = "",
	@SerialName("info_hash") val infoHash: String = "",
	@SerialName("live_seeders") val liveSeeders: Boolean = false,
)

@Serializable
private data class TorrentHitList(val results: List<TorrentHit> = emptyList())

@Serializable
data class TorrentVendor(
	val id: String = "",
	val name: String = "",
	val kind: String = "",
	val enabled: Boolean = true,
	val builtin: Boolean = false,
)

@Serializable
private data class VendorList(val vendors: List<TorrentVendor> = emptyList())

@Serializable
data class TorrentJob(
	val id: String = "",
	@SerialName("node_id") val nodeId: String = "",
	@SerialName("rel_dir") val relDir: String = "",
	val title: String = "",
	@SerialName("created_at") val createdAt: String = "",
	val agent: TorrentAgentStatus? = null,
)

@Serializable
data class TorrentAgentStatus(
	val state: String = "",
	@SerialName("progress_pct") val progressPct: Double = 0.0,
	val error: String = "",
	@SerialName("bytes_complete") val bytesComplete: Long = 0,
	@SerialName("bytes_total") val bytesTotal: Long = 0,
	@SerialName("download_bytes_sec") val downloadBytesSec: Long = 0,
	@SerialName("eta_seconds") val etaSeconds: Long = 0,
)

@Serializable
private data class JobList(val jobs: List<TorrentJob> = emptyList())

@Serializable
data class TranscodePreset(
	val id: String = "",
	val label: String = "",
	@SerialName("max_height") val maxHeight: Int = 0,
	val suffix: String = "",
)

@Serializable
data class TranscodeProbe(
	val container: String = "",
	@SerialName("video_codec") val videoCodec: String = "",
	@SerialName("bit_depth") val bitDepth: Int = 8,
	val width: Int = 0,
	val height: Int = 0,
	@SerialName("audio_codec") val audioCodec: String = "",
	val compatible: Boolean = false,
	val reason: String = "",
	@SerialName("recommended_preset") val recommendedPreset: String = "compat",
	val presets: List<TranscodePreset> = emptyList(),
)

@Serializable
data class TranscodeProbeResp(
	@SerialName("item_id") val itemId: String = "",
	@SerialName("node_id") val nodeId: String = "",
	@SerialName("rel_path") val relPath: String = "",
	val probe: TranscodeProbe = TranscodeProbe(),
)

@Serializable
data class TranscodeJobStatus(
	val id: String = "",
	val state: String = "",
	val title: String = "",
	@SerialName("output_rel_path") val outputRelPath: String = "",
	val preset: String = "",
	@SerialName("progress_pct") val progressPct: Double = 0.0,
	val speed: String = "",
	val error: String = "",
	@SerialName("updated_at") val updatedAt: String = "",
)

@Serializable
data class TranscodeJob(
	val id: String = "",
	@SerialName("node_id") val nodeId: String = "",
	val status: TranscodeJobStatus = TranscodeJobStatus(),
)

@Serializable
private data class TranscodeJobList(val jobs: List<TranscodeJob> = emptyList())

@Serializable
data class TvShow(
	val id: Int = 0,
	val name: String = "",
	val premiered: String = "",
	val summary: String = "",
	val image: TvShowImage? = null,
	@SerialName("year_span") val yearSpan: String = "",
	val seasons: List<TvSeasonInfo> = emptyList(),
)

@Serializable
data class TvSeasonInfo(val number: Int = 0)

@Serializable
data class TvShowImage(val medium: String = "", val original: String = "") {
	fun bestUrl(): String = medium.ifBlank { original }
}

@Serializable
private data class TvShowList(val shows: List<TvShow> = emptyList())

@Serializable
data class TvEpisode(
	val id: Int = 0,
	val name: String = "",
	val number: Int = 0,
	val season: Int = 0,
	val summary: String = "",
	val airdate: String = "",
	val image: TvShowImage? = null,
)

@Serializable
private data class SeasonList(val episodes: List<TvEpisode> = emptyList(), val season: Int = 0)

@Serializable
data class SubtitleLibItem(
	val id: String = "",
	val title: String = "",
	val type: String = "",
	val year: Int = 0,
	@SerialName("rel_path") val relPath: String = "",
	@SerialName("imdb_id") val imdbId: String = "",
	val season: Int = 0,
	val episode: Int = 0,
)

@Serializable
private data class SubtitleLibList(val items: List<SubtitleLibItem> = emptyList())

@Serializable
data class SubtitleSearchHit(
	val id: String = "",
	val title: String = "",
	val language: String = "",
	val release: String = "",
	val provider: String = "",
	val source: String = "",
	val downloads: Int = 0,
	@SerialName("hearing_impaired") val hearingImpaired: Boolean = false,
	@SerialName("file_id") val fileId: Long = 0,
	@SerialName("download_url") val downloadUrl: String = "",
	@SerialName("jellyfin_subtitle_id") val jellyfinSubtitleId: String = "",
	@SerialName("item_id") val itemId: String = "",
)

@Serializable
private data class SubtitleSearchList(
	val results: List<SubtitleSearchHit> = emptyList(),
	val error: String = "",
)

@Serializable
data class SubtitleAttachResult(
	val ok: Boolean = false,
	@SerialName("rel_path") val relPath: String = "",
	@SerialName("item_id") val itemId: String = "",
	val source: String = "",
	val error: String = "",
)

data class SubtitleSearchOutcome(
	val results: List<SubtitleSearchHit> = emptyList(),
	val error: String = "",
)

@Serializable
data class TranslateResult(
	val srt: String = "",
	val vtt: String = "",
	val ok: Boolean = false,
	val error: String = "",
	val cues: Int = 0,
	val engine: String = "",
)

@Serializable
data class StorageNode(
	@SerialName("node_id") val nodeId: String = "",
	@SerialName("agent_url") val agentUrl: String = "",
	@SerialName("free_bytes") val freeBytes: Long = 0,
	val healthy: Boolean = true,
	val status: String = "",
)

@Serializable
data class UploadResult(
	@SerialName("node_id") val nodeId: String = "",
	@SerialName("size_bytes") val sizeBytes: Long = 0,
	val ok: Boolean = false,
	val error: String = "",
)

@Serializable
data class AutosyncResult(
	@SerialName("offset_seconds") val offsetSeconds: Double = 0.0,
	val confidence: Double = 0.0,
	val method: String = "",
	val reliable: Boolean = false,
	val saved: Boolean = false,
	val reason: String = "",
	val language: String = "",
	val error: String = "",
)

class MediocracyApi(
	private val api: ApiClient,
	private val okHttpFactory: OkHttpFactory,
	private val httpClientOptions: HttpClientOptions,
) {
	private val json = Json { ignoreUnknownKeys = true; isLenient = true }

	private fun authHeaders(): Pair<String, String>? {
		val base = api.baseUrl?.trimEnd('/') ?: return null
		val token = api.accessToken ?: return null
		return base to token
	}

	private fun authValue(token: String) =
		"""MediaBrowser Client="Mediocracy TV", Device="Android TV", DeviceId="tv", Version="1.0.0", Token="$token""""

	private suspend fun <T> getJson(path: String, decoder: (String) -> T, fallback: T): T = withContext(Dispatchers.IO) {
		val (base, token) = authHeaders() ?: return@withContext fallback
		val request = Request.Builder().url("$base$path").get()
			.header("X-Emby-Token", token)
			.header("Authorization", authValue(token))
			.build()
		runCatching {
			okHttpFactory.createClient(httpClientOptions).newCall(request).execute().use { resp ->
				val body = resp.body?.string().orEmpty()
				if (!resp.isSuccessful) {
					Timber.w("GET %s -> %s %s", path, resp.code, body.take(200))
					return@withContext fallback
				}
				decoder(body)
			}
		}.onFailure { Timber.w(it, "GET %s failed", path) }.getOrDefault(fallback)
	}

	private suspend fun sendJson(
		method: String,
		path: String,
		payload: String,
		timeoutSeconds: Long? = null,
	): Pair<Boolean, String> = withContext(Dispatchers.IO) {
		val (base, token) = authHeaders() ?: return@withContext false to "not signed in"
		val body = payload.toRequestBody("application/json; charset=utf-8".toMediaType())
		val builder = Request.Builder().url("$base$path")
			.header("X-Emby-Token", token)
			.header("Authorization", authValue(token))
		val request = when (method) {
			"PUT" -> builder.put(body)
			"POST" -> builder.post(body)
			"DELETE" -> builder.delete(body)
			else -> builder.post(body)
		}.build()
		val options = if (timeoutSeconds == null) {
			httpClientOptions
		} else {
			httpClientOptions.copy(
				requestTimeout = timeoutSeconds.seconds,
				socketTimeout = timeoutSeconds.seconds,
			)
		}
		runCatching {
			okHttpFactory.createClient(options).newCall(request).execute().use { resp ->
				val text = resp.body?.string().orEmpty()
				resp.isSuccessful to if (resp.isSuccessful) text else text.ifBlank { "HTTP ${resp.code}" }
			}
		}.getOrElse { false to (it.message ?: "error") }
	}

	suspend fun listOffsets(itemId: String) = getJson(
		"/mediocracy/subtitle-offsets?item_id=${enc(itemId)}",
		{ json.decodeFromString<SubtitleOffsetList>(it).offsets },
		emptyList(),
	)

	suspend fun putOffset(offset: SubtitleOffset) {
		sendJson("PUT", "/mediocracy/subtitle-offsets", json.encodeToString(SubtitleOffset.serializer(), offset))
	}

	suspend fun deleteOffset(itemId: String, streamKey: String) {
		val path = "/mediocracy/subtitle-offsets?item_id=${enc(itemId)}&stream_key=${enc(streamKey)}"
		val (base, token) = authHeaders() ?: return
		withContext(Dispatchers.IO) {
			val request = Request.Builder().url("$base$path").delete()
				.header("X-Emby-Token", token)
				.header("Authorization", authValue(token))
				.build()
			runCatching { okHttpFactory.createClient(httpClientOptions).newCall(request).execute().close() }
		}
	}

	suspend fun torrentSearch(q: String, category: String = "all", vendors: String = "", sort: String = "seeders") = getJson(
		buildString {
			append("/mediocracy/torrent/search?q=${enc(q)}&category=${enc(category)}&sort=${enc(sort)}")
			if (vendors.isNotBlank() && vendors != "all") append("&vendors=${enc(vendors)}")
		},
		{ json.decodeFromString<TorrentHitList>(it).results },
		emptyList(),
	)

	suspend fun torrentAdd(magnet: String, relDir: String, title: String, nodeId: String = ""): String {
		val payload = """{"magnet":${jsonStr(magnet)},"rel_dir":${jsonStr(relDir)},"title":${jsonStr(title)},"node_id":${jsonStr(nodeId)}}"""
		val (ok, text) = sendJson("POST", "/mediocracy/torrent/add", payload)
		return if (ok) text else throw IllegalStateException(text)
	}

	suspend fun torrentJobs() = getJson(
		"/mediocracy/torrent/jobs",
		{
			runCatching { json.decodeFromString<JobList>(it).jobs }.getOrElse { _ ->
				json.decodeFromString<List<TorrentJob>>(it)
			}
		},
		emptyList(),
	)

	suspend fun torrentCancel(jobId: String): Boolean {
		if (jobId.isBlank()) return false
		return sendJson("POST", "/mediocracy/torrent/jobs/${enc(jobId)}/cancel", "{}").first
	}

	suspend fun transcodeProbe(itemId: String): TranscodeProbeResp? = getJson(
		"/mediocracy/transcode/probe?item_id=${enc(itemId)}",
		{ json.decodeFromString<TranscodeProbeResp>(it) },
		null,
	)

	suspend fun transcodeStart(itemId: String, preset: String, title: String): Boolean {
		val payload = """{"item_id":${jsonStr(itemId)},"preset":${jsonStr(preset)},"title":${jsonStr(title)}}"""
		return sendJson("POST", "/mediocracy/transcode/start", payload).first
	}

	suspend fun transcodeJobs(): List<TranscodeJob> = getJson(
		"/mediocracy/transcode/jobs",
		{ json.decodeFromString<TranscodeJobList>(it).jobs },
		emptyList(),
	)

	suspend fun transcodeCancel(jobId: String): Boolean {
		if (jobId.isBlank()) return false
		return sendJson("POST", "/mediocracy/transcode/jobs/${enc(jobId)}/cancel", "{}").first
	}

	suspend fun listVendors() = getJson(
		"/mediocracy/torrent/vendors",
		{ json.decodeFromString<VendorList>(it).vendors },
		emptyList(),
	)

	suspend fun setVendorEnabled(id: String, enabled: Boolean) {
		sendJson("PUT", "/mediocracy/torrent/vendors/${enc(id)}", """{"enabled":$enabled}""")
	}

	suspend fun tvSearch(q: String) = getJson(
		"/mediocracy/meta/tv/search?q=${enc(q)}",
		{ json.decodeFromString<TvShowList>(it).shows },
		emptyList(),
	)

	suspend fun tvShow(id: Int) = getJson(
		"/mediocracy/meta/tv/$id",
		{ json.decodeFromString<TvShow>(it) },
		TvShow(),
	)

	suspend fun tvSeason(id: Int, season: Int) = getJson(
		"/mediocracy/meta/tv/$id/season/$season",
		{ json.decodeFromString<SeasonList>(it).episodes },
		emptyList(),
	)

	suspend fun subtitleLibrary(q: String) = getJson(
		"/mediocracy/subtitles/library?q=${enc(q)}",
		{ json.decodeFromString<SubtitleLibList>(it).items },
		emptyList(),
	)

	suspend fun subtitleSearch(
		item: SubtitleLibItem,
		language: String = "en",
	): SubtitleSearchOutcome = withContext(Dispatchers.IO) {
		val (base, token) = authHeaders() ?: return@withContext SubtitleSearchOutcome(error = "not signed in")
		val lang = language.ifBlank { "en" }.let { if (it.equals("any", ignoreCase = true)) "en" else it }
		val root = base.toHttpUrlOrNull()
			?: return@withContext SubtitleSearchOutcome(error = "bad server url")
		val url = root.newBuilder()
			.addPathSegments("mediocracy/subtitles/search")
			.addQueryParameter("item_id", item.id)
			.addQueryParameter("language", lang)
			.addQueryParameter("title", item.title)
			.addQueryParameter("q", item.title)
			.apply {
				if (item.imdbId.isNotBlank()) addQueryParameter("imdb_id", item.imdbId)
				if (item.season > 0) addQueryParameter("season", item.season.toString())
				if (item.episode > 0) addQueryParameter("episode", item.episode.toString())
			}
			.build()
		val request = Request.Builder().url(url).get()
			.header("X-Emby-Token", token)
			.header("Authorization", authValue(token))
			.build()
		runCatching {
			okHttpFactory.createClient(httpClientOptions).newCall(request).execute().use { resp ->
				val body = resp.body?.string().orEmpty()
				if (!resp.isSuccessful) {
					Timber.w("subtitle search HTTP %s: %s", resp.code, body.take(300))
					return@withContext SubtitleSearchOutcome(error = "HTTP ${resp.code}: ${body.take(160)}")
				}
				val parsed = runCatching { json.decodeFromString<SubtitleSearchList>(body) }
					.getOrElse { e ->
						Timber.w(e, "subtitle search decode failed: %s", body.take(300))
						return@withContext SubtitleSearchOutcome(error = "bad response: ${e.message}")
					}
				Timber.i(
					"subtitle search item=%s title=%s imdb=%s -> %d hits err=%s",
					item.id, item.title, item.imdbId, parsed.results.size, parsed.error,
				)
				SubtitleSearchOutcome(results = parsed.results, error = parsed.error)
			}
		}.getOrElse {
			Timber.w(it, "subtitle search failed")
			SubtitleSearchOutcome(error = it.message ?: "network error")
		}
	}

	suspend fun subtitleAttach(
		item: SubtitleLibItem,
		hit: SubtitleSearchHit,
		language: String,
	): SubtitleAttachResult {
		val lang = language.ifBlank { hit.language.ifBlank { "en" } }.let { if (it == "any") "en" else it }
		// Leave rel_path empty — gateway resolves from VirtualFolders + item Path
		// (absolute /media/... from the client previously wrote double-root sidecars).
		val payload = buildString {
			append("{")
			append("\"item_id\":${jsonStr(item.id)},")
			append("\"subtitle_id\":${jsonStr(hit.jellyfinSubtitleId.ifBlank { hit.id })},")
			append("\"source\":${jsonStr(hit.source.ifBlank { "jellyfin" })},")
			append("\"file_id\":${hit.fileId},")
			append("\"language\":${jsonStr(lang)},")
			append("\"rel_path\":\"\",")
			append("\"download_url\":${jsonStr(hit.downloadUrl)}")
			append("}")
		}
		val (ok, text) = sendJson("POST", "/mediocracy/subtitles/attach", payload)
		if (!ok) {
			return SubtitleAttachResult(ok = false, error = text.ifBlank { "attach failed" })
		}
		return runCatching { json.decodeFromString<SubtitleAttachResult>(text) }
			.getOrElse { SubtitleAttachResult(ok = true) }
			.let { if (it.ok) it else it.copy(ok = true) }
	}

	/** Absolute URL for a local sidecar served by the gateway (includes api_key). */
	fun sidecarFileUrl(relPath: String): String? {
		if (relPath.isBlank()) return null
		val (base, token) = authHeaders() ?: return null
		val encPath = enc(relPath)
		return "$base/mediocracy/subtitles/file?rel_path=$encPath&api_key=${enc(token)}"
	}

	/**
	 * Server-side Sub Autosync: samples audio around [positionSec], transcribes it and
	 * aligns dialogue with the subtitle cues. [audioTrack] is the ordinal among the
	 * file's audio tracks (0 = first). Saves the offset when reliable.
	 */
	suspend fun subtitleAutosync(
		itemId: String,
		mediaSourceId: String,
		streamIndex: Int,
		streamKey: String,
		label: String,
		positionSec: Double,
		audioTrack: Int,
	): AutosyncResult {
		val payload = """{"item_id":${jsonStr(itemId)},"media_source_id":${jsonStr(mediaSourceId)},"stream_index":$streamIndex,""" +
			""""stream_key":${jsonStr(streamKey)},"label":${jsonStr(label)},"position_sec":$positionSec,"audio_track":$audioTrack}"""
		val (ok, text) = sendJson("POST", "/mediocracy/subtitle-autosync", payload, timeoutSeconds = 300)
		if (!ok) return AutosyncResult(error = text.take(200))
		return runCatching { json.decodeFromString<AutosyncResult>(text) }
			.getOrElse {
				Timber.w(it, "autosync decode failed: %s", text.take(300))
				AutosyncResult(error = "bad response")
			}
	}

	/** Subtitle stream as SRT (Jellyfin converts text formats); empty when unavailable. */
	suspend fun subtitleSrt(itemId: String, mediaSourceId: String, streamIndex: Int): String = getJson(
		"/Videos/${enc(itemId)}/${enc(mediaSourceId)}/Subtitles/$streamIndex/Stream.srt",
		{ it },
		"",
	)

	suspend fun subtitleDelete(itemId: String, userId: String, streamIndex: Int): Boolean {
		val payload = """{"item_id":${jsonStr(itemId)},"user_id":${jsonStr(userId)},"stream_index":$streamIndex}"""
		return sendJson("POST", "/mediocracy/subtitles/delete", payload).first
	}

	suspend fun translate(
		itemId: String,
		mediaSourceId: String,
		streamIndex: Int,
		target: String,
		source: String = "auto",
		streamKey: String = "",
	): TranslateResult {
		val payload =
			"""{"item_id":${jsonStr(itemId)},"media_source_id":${jsonStr(mediaSourceId)},"stream_index":$streamIndex,"stream_key":${jsonStr(streamKey)},"source":${jsonStr(source.ifBlank { "auto" })},"target":${jsonStr(target)}}"""
		var ok = false
		var text = ""
		repeat(3) { attempt ->
			val result = sendJson("POST", "/mediocracy/subtitles/translate", payload, timeoutSeconds = 90)
			ok = result.first
			text = result.second
			if (ok) return@repeat
			val retryable = text.contains("502") || text.contains("503") || text.contains("504") ||
				text.contains("pending", ignoreCase = true) ||
				text.contains("timeout", ignoreCase = true) ||
				text.contains("timed out", ignoreCase = true)
			Timber.w("translate HTTP failed attempt=%d: %s", attempt + 1, text.take(300))
			if (!retryable || attempt == 2) return@repeat
			delay(2_000L * (attempt + 1))
		}
		if (!ok) {
			return TranslateResult(ok = false, error = text.ifBlank { "HTTP error" })
		}
		return runCatching { json.decodeFromString<TranslateResult>(text) }
			.getOrElse {
				Timber.w(it, "translate decode failed: %s", text.take(300))
				TranslateResult(ok = false, error = "bad response")
			}
			.let { if (it.srt.isBlank()) it.copy(ok = false, error = it.error.ifBlank { "empty translation" }) else it.copy(ok = true) }
	}

	suspend fun folders(parent: String = "") = getJson(
		if (parent.isBlank()) "/mediocracy/folders"
		else "/mediocracy/folders?parent=${enc(parent)}",
		{ runCatching { json.decodeFromString<List<String>>(it) }.getOrDefault(emptyList()) },
		emptyList(),
	)

	suspend fun createFolder(name: String) {
		sendJson("POST", "/mediocracy/folders", """{"name":${jsonStr(name)}}""")
	}

	suspend fun nodes() = getJson("/mediocracy/nodes", {
		runCatching { json.decodeFromString<List<StorageNode>>(it) }.getOrDefault(emptyList())
	}, emptyList())

	/** Cloudflare-safe chunk size (under ~100MB request body limit). */
	private val uploadChunkBytes = 90L * 1024L * 1024L

	suspend fun uploadFile(
		relPath: String,
		file: File,
		nodeId: String = "",
		onProgress: (loaded: Long, total: Long) -> Unit = { _, _ -> },
	): UploadResult = withContext(Dispatchers.IO) {
		val (base, token) = authHeaders() ?: return@withContext UploadResult(error = "not signed in")
		val encodedRel = relPath.trim('/').split('/').filter { it.isNotBlank() }.joinToString("/") { enc(it) }
		runCatching {
			if (file.length() <= uploadChunkBytes) {
				putUpload("$base/mediocracy/upload/$encodedRel", file, token, nodeId, onProgress)
			} else {
				uploadChunked(base, encodedRel, file, token, nodeId, onProgress)
			}
		}.getOrElse { UploadResult(error = it.message ?: "upload failed") }
	}

	private fun uploadChunked(
		base: String,
		encodedRel: String,
		file: File,
		token: String,
		preferredNode: String,
		onProgress: (Long, Long) -> Unit,
	): UploadResult {
		val totalChunks = ((file.length() + uploadChunkBytes - 1) / uploadChunkBytes).toInt().coerceAtLeast(1)
		val uploadId = java.util.UUID.randomUUID().toString().replace("-", "")
		var stickyNode = preferredNode
		var uploadedBase = 0L
		file.inputStream().use { input ->
			for (index in 0 until totalChunks) {
				val chunkLen = minOf(uploadChunkBytes, file.length() - uploadedBase)
				val chunkBytes = ByteArray(chunkLen.toInt())
				var read = 0
				while (read < chunkBytes.size) {
					val n = input.read(chunkBytes, read, chunkBytes.size - read)
					if (n < 0) break
					read += n
				}
				val q = buildString {
					append("upload_id=${enc(uploadId)}&index=$index&total=$totalChunks")
					if (stickyNode.isNotBlank()) append("&node=${enc(stickyNode)}")
				}
				val result = putBytes(
					"$base/mediocracy/upload-chunk/$encodedRel?$q",
					chunkBytes,
					token,
				) { loaded -> onProgress(uploadedBase + loaded, file.length()) }
				if (!result.ok && result.error.isNotBlank()) return result
				if (result.nodeId.isNotBlank()) stickyNode = result.nodeId
				uploadedBase += chunkLen
				onProgress(uploadedBase, file.length())
			}
		}
		val fq = buildString {
			append("upload_id=${enc(uploadId)}&total=$totalChunks")
			if (stickyNode.isNotBlank()) append("&node=${enc(stickyNode)}")
		}
		return postEmpty("$base/mediocracy/upload-finalize/$encodedRel?$fq", token)
			.let { if (it.nodeId.isBlank() && stickyNode.isNotBlank()) it.copy(nodeId = stickyNode, ok = true) else it }
	}

	private fun putUpload(
		url: String,
		file: File,
		token: String,
		nodeId: String,
		onProgress: (Long, Long) -> Unit,
	): UploadResult {
		val fullUrl = if (nodeId.isNotBlank()) "$url?node=${enc(nodeId)}" else url
		val total = file.length().coerceAtLeast(1L)
		val body = object : RequestBody() {
			override fun contentType() = "application/octet-stream".toMediaType()
			override fun contentLength() = file.length()
			override fun writeTo(sink: okio.BufferedSink) {
				val buf = ByteArray(256 * 1024)
				var sent = 0L
				file.inputStream().use { input ->
					while (true) {
						val n = input.read(buf)
						if (n < 0) break
						sink.write(buf, 0, n)
						sent += n
						onProgress(sent, total)
					}
				}
			}
		}
		return executePut(fullUrl, body, token)
	}

	private fun putBytes(
		url: String,
		bytes: ByteArray,
		token: String,
		onProgress: (Long) -> Unit = {},
	): UploadResult {
		val total = bytes.size.toLong().coerceAtLeast(1L)
		val body = object : RequestBody() {
			override fun contentType() = "application/octet-stream".toMediaType()
			override fun contentLength() = bytes.size.toLong()
			override fun writeTo(sink: okio.BufferedSink) {
				val step = 256 * 1024
				var sent = 0
				while (sent < bytes.size) {
					val n = minOf(step, bytes.size - sent)
					sink.write(bytes, sent, n)
					sent += n
					onProgress(sent.toLong())
				}
			}
		}
		return executePut(url, body, token)
	}

	private fun executePut(url: String, body: RequestBody, token: String): UploadResult {
		val request = Request.Builder().url(url).put(body)
			.header("X-Emby-Token", token)
			.header("Authorization", authValue(token))
			.build()
		return runCatching {
			okHttpFactory.createClient(httpClientOptions).newCall(request).execute().use { resp ->
				val text = resp.body?.string().orEmpty()
				if (!resp.isSuccessful) return UploadResult(ok = false, error = text.ifBlank { "HTTP ${resp.code}" })
				runCatching { json.decodeFromString<UploadResult>(text) }
					.getOrDefault(UploadResult(ok = true))
					.copy(ok = true)
			}
		}.getOrElse { UploadResult(ok = false, error = it.message ?: "upload failed") }
	}

	private fun postEmpty(url: String, token: String): UploadResult {
		val request = Request.Builder().url(url).post(ByteArray(0).toRequestBody(null))
			.header("X-Emby-Token", token)
			.header("Authorization", authValue(token))
			.build()
		return runCatching {
			okHttpFactory.createClient(httpClientOptions).newCall(request).execute().use { resp ->
				val text = resp.body?.string().orEmpty()
				if (!resp.isSuccessful) return UploadResult(ok = false, error = text.ifBlank { "HTTP ${resp.code}" })
				runCatching { json.decodeFromString<UploadResult>(text) }
					.getOrDefault(UploadResult(ok = true))
					.copy(ok = true)
			}
		}.getOrElse { UploadResult(ok = false, error = it.message ?: "finalize failed") }
	}

	private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")
	private fun jsonStr(s: String) = "\"${s.replace("\\", "\\\\").replace("\"", "\\\"")}\""
}
