package org.jellyfin.androidtv.integration.mediocracy

import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType

/** Must match deploy/web/mediocracy-subtitle-offset.js streamKey(). */
fun mediaStreamKey(stream: MediaStream): String {
	val path = stream.path
	if (!path.isNullOrBlank()) {
		val name = path.replace('\\', '/').substringAfterLast('/')
		return "file:$name"
	}
	return "emb:${stream.language.orEmpty()}:${stream.codec.orEmpty()}:${stream.title.orEmpty()}:${stream.index}"
}

fun MediaStream.subtitleLabel(): String {
	val title = displayTitle ?: this.title ?: language ?: "Subtitle"
	return if (isExternal == true || !path.isNullOrBlank()) title else "$title (embedded)"
}

fun pickSubtitleStream(streams: List<MediaStream>?): MediaStream? {
	val subs = streams.orEmpty().filter { it.type == MediaStreamType.SUBTITLE }
	if (subs.isEmpty()) return null
	return subs.firstOrNull { it.isDefault == true }
		?: subs.firstOrNull { it.isExternal == true }
		?: subs.firstOrNull()
}
