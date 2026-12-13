package org.jellyfin.androidtv.integration.mediocracy

data class DownloadFilterState(
	val sort: String = "seeders",
	val resolution: String = "any",
	val sizeMin: String = "any",
	val sizeMax: String = "any",
	val language: String = "any",
	val subtitles: String = "any",
	val source: String = "all",
)

fun detectResolution(title: String): String {
	val t = title.lowercase()
	if (Regex("""\b(2160p|4k|uhd|2160)\b""").containsMatchIn(t)) return "2160p"
	if (Regex("""\b(1080p|1080|fhd)\b""").containsMatchIn(t)) return "1080p"
	if (Regex("""\b(720p|720)\b""").containsMatchIn(t)) return "720p"
	if (Regex("""\b(480p|576p|360p|sd)\b""").containsMatchIn(t)) return "sd"
	return "unknown"
}

fun detectLanguage(title: String): String {
	val t = title.lowercase().replace('.', ' ').replace('_', ' ')
	if (Regex("""\b(multi|dual|dual[\s-]?audio|dual[\s-]?lang|truefrench|vf\+vo)\b""").containsMatchIn(t)) return "multi"
	if (Regex("""\b(latino|latam|castellano|espanol|español|spanish|spa|esp|es-la|es-es)\b""").containsMatchIn(t)) return "es"
	if (Regex("""\b(english|eng|en-us|en-gb|yify|yts)\b""").containsMatchIn(t)) return "en"
	if (Regex("""\b(french|francais|français|vff|vfq|vostfr|german|deutsch|italian|ita|portuguese|brazilian|russian|japanese)\b""").containsMatchIn(t)) {
		return "other"
	}
	return "unknown"
}

fun detectSubtitles(title: String): String {
	val t = title.lowercase().replace('.', ' ').replace('_', ' ')
	if (Regex("""\b(nosub|no[\s-]?subs?|without[\s-]?subs?)\b""").containsMatchIn(t)) return "none"
	if (Regex("""\b(subs?|subbed|softsub|hardsub|subpack|forced|srt|vost|multi[\s-]?sub)\b""").containsMatchIn(t)) return "with"
	return "unknown"
}

private fun sizeBucket(key: String): Long {
	val gb = when (key) {
		"1gb" -> 1L; "2gb" -> 2L; "3gb" -> 3L; "5gb" -> 5L
		"8gb" -> 8L; "10gb" -> 10L; "15gb" -> 15L; "20gb" -> 20L
		else -> 0L
	}
	return gb * 1024 * 1024 * 1024
}

fun filterTorrentHits(raw: List<TorrentHit>, f: DownloadFilterState): List<TorrentHit> {
	val min = sizeBucket(f.sizeMin)
	val max = sizeBucket(f.sizeMax)
	val out = raw.filter { hit ->
		val size = hit.sizeBytes
		if (min > 0 && size < min) return@filter false
		if (max > 0 && size > max) return@filter false
		if (f.resolution != "any") {
			val res = detectResolution(hit.title)
			if (f.resolution == "sd") {
				if (res != "sd" && res != "unknown") return@filter false
			} else if (res != f.resolution) return@filter false
		}
		if (f.language != "any") {
			val lang = detectLanguage(hit.title)
			when {
				f.language == "other" && lang != "other" -> return@filter false
				f.language != "other" && lang != f.language && !(f.language == "en" && lang == "unknown") -> return@filter false
			}
		}
		if (f.subtitles != "any") {
			val subs = detectSubtitles(hit.title)
			if (f.subtitles == "with" && subs != "with") return@filter false
			if (f.subtitles == "none" && subs == "with") return@filter false
		}
		true
	}
	val keys = when (f.sort) {
		"size" -> listOf("size")
		"size_seeders" -> listOf("size", "seeders")
		"seeders_size" -> listOf("seeders", "size")
		else -> listOf("seeders")
	}
	return out.sortedWith { a, b ->
		for (key in keys) {
			val av = if (key == "size") a.sizeBytes else a.seeders.toLong()
			val bv = if (key == "size") b.sizeBytes else b.seeders.toLong()
			if (av != bv) return@sortedWith bv.compareTo(av)
		}
		0
	}
}
