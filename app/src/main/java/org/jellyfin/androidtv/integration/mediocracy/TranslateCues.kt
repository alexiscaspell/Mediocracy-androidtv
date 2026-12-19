package org.jellyfin.androidtv.integration.mediocracy

data class SrtCue(val startMs: Long, val endMs: Long, val text: String)

fun parseSrt(srt: String): List<SrtCue> {
	if (srt.isBlank()) return emptyList()
	return srt.replace("\r\n", "\n").split(Regex("\n\n+")).mapNotNull { block ->
		val lines = block.trim().lines()
		if (lines.size < 2) return@mapNotNull null
		val timeLine = lines.firstOrNull { it.contains("-->") } ?: return@mapNotNull null
		val parts = timeLine.split("-->")
		if (parts.size < 2) return@mapNotNull null
		val start = parseSrtTime(parts[0].trim())
		val end = parseSrtTime(parts[1].trim().substringBefore(' '))
		val text = lines.dropWhile { !it.contains("-->") }.drop(1).joinToString("\n").trim()
		if (text.isBlank()) null else SrtCue(start, end, text)
	}
}

private fun parseSrtTime(raw: String): Long {
	val clean = raw.replace(',', '.')
	val hms = clean.split(':')
	if (hms.size < 3) return 0
	val sec = hms[2].toDoubleOrNull() ?: 0.0
	val h = hms[0].toLongOrNull() ?: 0
	val m = hms[1].toLongOrNull() ?: 0
	return ((h * 3600 + m * 60) * 1000) + (sec * 1000).toLong()
}

/** Jellyfin offset convention: a cue shows at (cue time - offset), positive = earlier. */
fun cueTextAt(cues: List<SrtCue>, positionMs: Long, offsetSeconds: Double): String {
	val t = positionMs + (offsetSeconds * 1000).toLong()
	return cues.filter { t in it.startMs until it.endMs }.joinToString("\n") { it.text }
}

private val cueTagRegex = Regex("""<[^>]+>|\{\\[^}]*\}""")

fun stripCueTags(text: String): String = text.replace(cueTagRegex, "").trim()
