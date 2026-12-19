package org.jellyfin.androidtv.integration.mediocracy

import java.util.Locale

fun showYear(premiered: String, yearSpan: String = ""): String {
	val y = premiered.take(4).ifBlank { yearSpan.replace(Regex("[^0-9].*$"), "") }
	return if (y.matches(Regex("\\d{4}"))) y else ""
}

fun stripReleasePrefix(title: String): String = title
	.replace(Regex("^www\\.[^\\s]+\\s*-\\s*", RegexOption.IGNORE_CASE), "")
	.replace(Regex("^\\[[^\\]]+]\\s*"), "")
	.replace(Regex("^\\([^)]+\\)\\s*"), "")
	.trim()

fun showNamePattern(name: String): String =
	name.trim()
		.replace(Regex("""[.*+?^${'$'}()|\[\]\\]""")) { "\\${it.value}" }
		.replace(Regex("\\s+"), "[\\s._\\-]+")

fun torrentMatchesShow(title: String, showName: String, season: Int?, episode: Int?, year: String): Boolean {
	if (title.isBlank() || showName.isBlank()) return false
	val core = stripReleasePrefix(title)
	val namePat = showNamePattern(showName)
	if (!Regex("^$namePat(?:[\\s._\\-]+|$)", RegexOption.IGNORE_CASE).containsMatchIn(core)) return false
	if (season != null && episode != null) {
		val ep = String.format(Locale.US, "[Ss]%02d[Ee]%02d(?!\\d)", season, episode)
		if (!Regex(ep).containsMatchIn(title)) return false
	} else if (season != null) {
		val seasonRe = Regex(String.format(Locale.US, "[Ss]%02d(?![Ee\\d])|[Ss]eason[\\s._\\-]*%d", season, season))
		if (!seasonRe.containsMatchIn(title) && !Regex("complete|pack|full.?season", RegexOption.IGNORE_CASE).containsMatchIn(title)) {
			return false
		}
	}
	if (showName.length <= 4) {
		val after = Regex("^$namePat[\\s._\\-]+(?:${year.ifBlank { "(?:19|20)\\d{2}" }}|[Ss]\\d{1,2})", RegexOption.IGNORE_CASE)
		if (!after.containsMatchIn(core)) return false
	}
	return true
}

fun scoreEpisodeTorrent(hit: TorrentHit, showName: String, season: Int, episode: Int, year: String, episodeName: String): Int {
	if (!torrentMatchesShow(hit.title, showName, season, episode, year)) return -1
	var score = hit.seeders * 10
	if (hit.liveSeeders) score += 100_000
	if (year.isNotBlank() && hit.title.contains(year)) score += 500
	val core = stripReleasePrefix(hit.title)
	val namePat = showNamePattern(showName)
	val startEp = Regex("^$namePat[\\s._\\-]+[Ss]${"%02d".format(season)}[Ee]${"%02d".format(episode)}", RegexOption.IGNORE_CASE)
	if (startEp.containsMatchIn(core)) score += 200
	if (episodeName.isNotBlank() && hit.title.lowercase().contains(episodeName.lowercase())) score += 80
	return score
}

fun pickBestEpisode(results: List<TorrentHit>, showName: String, season: Int, episode: Int, year: String, episodeName: String): TorrentHit? {
	var best: TorrentHit? = null
	var bestScore = -1
	for (hit in results) {
		val s = scoreEpisodeTorrent(hit, showName, season, episode, year, episodeName)
		if (s > bestScore) {
			bestScore = s
			best = hit
		}
	}
	return if (bestScore >= 0) best else null
}

fun pickSeasonPack(results: List<TorrentHit>, showName: String, season: Int, year: String): TorrentHit? =
	results
		.filter { torrentMatchesShow(it.title, showName, season, null, year) }
		.maxWithOrNull(compareBy<TorrentHit> { it.liveSeeders }.thenBy { it.seeders })

fun inferShowAndSeason(fileName: String): Pair<String, String>? {
	val base = fileName.substringAfterLast('/').substringBeforeLast('.')
	val m = Regex("^(.*?)[\\s._\\-]*[Ss](\\d{1,2})[Ee]\\d{1,2}", RegexOption.IGNORE_CASE).find(base)
		?: Regex("^(.*?)[\\s._\\-]*Season[\\s._\\-]*(\\d{1,2})", RegexOption.IGNORE_CASE).find(base)
		?: return null
	val show = m.groupValues[1].replace('.', ' ').replace('_', ' ').trim()
	val season = m.groupValues[2].toIntOrNull() ?: return null
	if (show.isBlank()) return null
	return show to "Season ${"%02d".format(season)}"
}
