package org.jellyfin.playback.jellyfin.mediastream

import org.jellyfin.playback.core.mediastream.MediaStreamAudioTrack
import org.jellyfin.playback.core.mediastream.MediaStreamContainer
import org.jellyfin.playback.core.mediastream.MediaStreamSubtitleTrack
import org.jellyfin.playback.core.mediastream.MediaStreamVideoTrack
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.SubtitleDeliveryMethod

fun MediaInfo.getMediaStreamContainer() = MediaStreamContainer(
	format = requireNotNull(mediaSource.container)
)

fun MediaInfo.getTracks(api: ApiClient) =
	mediaSource.mediaStreams
		.orEmpty()
		.mapNotNull { it.getMediaStreamTrack(api) }

fun MediaStream.getMediaStreamTrack(api: ApiClient) = when (type) {
	MediaStreamType.AUDIO -> getAudioTrack(this)
	MediaStreamType.VIDEO -> getVideoTrack(this)
	MediaStreamType.SUBTITLE -> getSubtitleTrack(this, api)

	// Ignore other track types
	MediaStreamType.EMBEDDED_IMAGE,
	MediaStreamType.DATA,
	MediaStreamType.LYRIC -> null
}

private fun getAudioTrack(stream: MediaStream) = MediaStreamAudioTrack(
	codec = requireNotNull(stream.codec),
	bitrate = stream.bitRate ?: 0,
	channels = stream.channels ?: 1,
	sampleRate = stream.sampleRate ?: 0,
)

private fun getVideoTrack(stream: MediaStream) = MediaStreamVideoTrack(
	codec = requireNotNull(stream.codec),
	bitrate = stream.bitRate ?: 0,
	width = stream.width ?: 0,
	height = stream.height ?: 0,
	videoRange = stream.videoRangeType.name,
)

private fun getSubtitleTrack(stream: MediaStream, api: ApiClient): MediaStreamSubtitleTrack? {
	// External sidecars (including gateway-injected .strm sidecars) need a fetchable URL.
	val delivery = stream.deliveryUrl?.takeIf { it.isNotBlank() } ?: return null
	val method = stream.deliveryMethod
	val external = stream.isExternal == true ||
		method == SubtitleDeliveryMethod.EXTERNAL ||
		delivery.startsWith("/mediocracy/subtitles/file")
	if (!external && method != null && method != SubtitleDeliveryMethod.EXTERNAL) {
		return null
	}
	val absolute = runCatching {
		api.createUrl(delivery, ignorePathParameters = true)
	}.getOrElse { return null }
	val withAuth = appendApiKey(absolute, api.accessToken)
	val codec = stream.codec?.takeIf { it.isNotBlank() }
		?: delivery.substringAfterLast('.', "srt").substringBefore('?').ifBlank { "srt" }
	return MediaStreamSubtitleTrack(
		codec = codec,
		language = stream.language,
		label = stream.displayTitle ?: stream.title,
		url = withAuth,
	)
}

private fun appendApiKey(url: String, token: String?): String {
	if (token.isNullOrBlank()) return url
	if (url.contains("api_key=", ignoreCase = true) || url.contains("ApiKey=", ignoreCase = true)) {
		return url
	}
	val sep = if (url.contains('?')) '&' else '?'
	return "$url${sep}api_key=$token"
}
