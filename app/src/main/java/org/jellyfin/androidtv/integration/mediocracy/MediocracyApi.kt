package org.jellyfin.androidtv.integration.mediocracy

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.HttpClientOptions
import org.jellyfin.sdk.api.okhttp.OkHttpFactory
import timber.log.Timber

@Serializable
data class SubtitleOffset(
	@SerialName("item_id") val itemId: String,
	@SerialName("stream_key") val streamKey: String,
	@SerialName("offset_seconds") val offsetSeconds: Double = 0.0,
	val label: String = "",
)

@Serializable
private data class SubtitleOffsetList(
	val offsets: List<SubtitleOffset> = emptyList(),
)

class MediocracyApi(
	private val api: ApiClient,
	private val okHttpFactory: OkHttpFactory,
	private val httpClientOptions: HttpClientOptions,
) {
	private val json = Json { ignoreUnknownKeys = true }

	suspend fun listOffsets(itemId: String): List<SubtitleOffset> = withContext(Dispatchers.IO) {
		val base = api.baseUrl?.trimEnd('/') ?: return@withContext emptyList()
		val token = api.accessToken ?: return@withContext emptyList()
		val url = "$base/mediocracy/subtitle-offsets?item_id=${java.net.URLEncoder.encode(itemId, "UTF-8")}"
		val request = Request.Builder()
			.url(url)
			.get()
			.header("X-Emby-Token", token)
			.header("Authorization", """MediaBrowser Client="Mediocracy TV", Device="Android TV", DeviceId="tv", Version="1.0.0", Token="$token"""")
			.build()
		runCatching {
			okHttpFactory.createClient(httpClientOptions).newCall(request).execute().use { resp ->
				if (!resp.isSuccessful) {
					Timber.w("subtitle-offsets GET %s", resp.code)
					return@withContext emptyList()
				}
				val body = resp.body?.string().orEmpty()
				json.decodeFromString<SubtitleOffsetList>(body).offsets
			}
		}.onFailure { Timber.w(it, "subtitle-offsets GET failed") }.getOrDefault(emptyList())
	}

	suspend fun putOffset(offset: SubtitleOffset) = withContext(Dispatchers.IO) {
		val base = api.baseUrl?.trimEnd('/') ?: return@withContext
		val token = api.accessToken ?: return@withContext
		val payload = json.encodeToString(SubtitleOffset.serializer(), offset)
		val request = Request.Builder()
			.url("$base/mediocracy/subtitle-offsets")
			.put(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
			.header("X-Emby-Token", token)
			.header("Authorization", """MediaBrowser Client="Mediocracy TV", Device="Android TV", DeviceId="tv", Version="1.0.0", Token="$token"""")
			.build()
		runCatching {
			okHttpFactory.createClient(httpClientOptions).newCall(request).execute().use { resp ->
				if (!resp.isSuccessful) Timber.w("subtitle-offsets PUT %s", resp.code)
			}
		}.onFailure { Timber.w(it, "subtitle-offsets PUT failed") }
	}
}
