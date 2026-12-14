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
	// Stable emb key — do NOT include Index (shifts across library refreshes).
	return "emb:${stream.language.orEmpty()}:${stream.codec.orEmpty()}:${stream.title.orEmpty()}"
}

fun mediaStreamKeyCandidates(stream: MediaStream): List<String> {
	val keys = mutableListOf<String>()
	val primary = mediaStreamKey(stream)
	if (primary.isNotEmpty()) keys += primary
	// Legacy keys that included Index (older TV builds).
	if (stream.path.isNullOrBlank()) {
		keys += "emb:${stream.language.orEmpty()}:${stream.codec.orEmpty()}:${stream.title.orEmpty()}:${stream.index}"
	}
	return keys
}

/**
 * Resolve a saved offset for [stream], matching web lookupOffset():
 * primary/legacy keys, emb: prefix fuzzy, then single/lang-matched file: keys.
 */
fun lookupSavedOffset(saved: Map<String, Double>, stream: MediaStream): Double? {
	for (key in mediaStreamKeyCandidates(stream)) {
		saved[key]?.let { return it }
	}
	if (stream.path.isNullOrBlank()) {
		val prefix = "emb:${stream.language.orEmpty()}:${stream.codec.orEmpty()}:"
		saved.entries.firstOrNull { it.key.startsWith(prefix) }?.value?.let { return it }
	}
	val isExternal = stream.isExternal == true || !stream.path.isNullOrBlank()
	if (isExternal) {
		val fileKeys = saved.keys.filter { it.startsWith("file:") }
		when {
			fileKeys.size == 1 -> return saved[fileKeys[0]]
			!stream.path.isNullOrBlank() -> {
				val base = stream.path!!.replace('\\', '/').substringAfterLast('/').lowercase()
				fileKeys.firstOrNull { it.lowercase().contains(base) }?.let { return saved[it] }
			}
		}
		val lang = stream.language.orEmpty().lowercase()
		if (lang.isNotEmpty()) {
			fileKeys.firstOrNull {
				val fk = it.lowercase()
				fk.contains(".$lang.") || fk.contains(".$lang")
			}?.let { return saved[it] }
		}
	}
	return null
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
