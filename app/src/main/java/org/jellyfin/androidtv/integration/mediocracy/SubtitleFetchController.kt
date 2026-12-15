package org.jellyfin.androidtv.integration.mediocracy

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.playback.core.PlaybackManager
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.SubtitleDeliveryMethod
import timber.log.Timber

enum class SubtitleFetchPhase {
	Language,
	Results,
}

class SubtitleFetchController(
	private val api: MediocracyApi,
	private val jellyfin: ApiClient,
	private val offsetController: SubtitleOffsetController,
	private val playbackManager: PlaybackManager,
	context: Context,
) {
	private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

	private val _phase = MutableStateFlow(SubtitleFetchPhase.Language)
	val phase = _phase.asStateFlow()
	private val _busy = MutableStateFlow(false)
	val busy = _busy.asStateFlow()
	private val _status = MutableStateFlow<String?>(null)
	val status = _status.asStateFlow()
	private val _results = MutableStateFlow<List<SubtitleSearchHit>>(emptyList())
	val results = _results.asStateFlow()
	private val _language = MutableStateFlow(prefs.getString(KEY_LANG, "es") ?: "es")
	val language = _language.asStateFlow()
	private val _attachedStream = MutableStateFlow<MediaStream?>(null)
	val attachedStream = _attachedStream.asStateFlow()

	fun resetUi() {
		_phase.value = SubtitleFetchPhase.Language
		_results.value = emptyList()
		_status.value = null
		_attachedStream.value = null
	}

	fun search(item: BaseItemDto?, lang: String) {
		if (_busy.value) return
		if (item == null) {
			_status.value = "No playing item"
			return
		}
		val code = lang.ifBlank { "es" }
		_language.value = code
		prefs.edit().putString(KEY_LANG, code).apply()
		_busy.value = true
		_phase.value = SubtitleFetchPhase.Results
		_results.value = emptyList()
		_status.value = "Searching…"
		_attachedStream.value = null
		scope.launch {
			try {
				val full = resolveItem(item)
				val lib = toLibItem(full)
				val outcome = api.subtitleSearch(lib, code)
				_results.value = outcome.results
				_status.value = when {
					outcome.results.isNotEmpty() ->
						"${outcome.results.size} result${if (outcome.results.size == 1) "" else "s"}"
					outcome.error.isNotBlank() -> outcome.error
					else -> "No subtitles found"
				}
			} catch (e: Exception) {
				Timber.w(e, "subtitle fetch search failed")
				_results.value = emptyList()
				_status.value = e.message ?: "Search failed"
			} finally {
				_busy.value = false
			}
		}
	}

	fun attach(item: BaseItemDto?, hit: SubtitleSearchHit) {
		if (_busy.value) return
		if (item == null) {
			_status.value = "No playing item"
			return
		}
		_busy.value = true
		_status.value = "Attaching…"
		scope.launch {
			try {
				val full = resolveItem(item)
				val lib = toLibItem(full)
				val lang = hit.language.ifBlank { _language.value }.ifBlank { "es" }
				val result = api.subtitleAttach(lib, hit, lang)
				if (!result.ok) {
					_status.value = result.error.ifBlank { "Attach failed" }
					return@launch
				}
				_status.value = "Attached — loading track…"

				val jfLang = jellyfinLang(lang)
				val label = displayLabel(jfLang)
				val sidecarUrl = result.relPath.takeIf { it.isNotBlank() }?.let { api.sidecarFileUrl(it) }

				// Immediate path: feed ExoPlayer the gateway sidecar URL (works even when
				// Jellyfin's .strm probe has wiped the external from MediaStreams).
				if (!sidecarUrl.isNullOrBlank()) {
					playbackManager.backend.addExternalSubtitle(
						url = sidecarUrl,
						language = jfLang,
						label = label,
						mimeType = "application/x-subrip",
					)
				}

				delay(800)
				val refreshed = withContext(Dispatchers.IO) {
					runCatching { jellyfin.userLibraryApi.getItem(itemId = full.id).content }
						.getOrDefault(full)
				}
				offsetController.bindItem(refreshed)
				val stream = pickAttachedStream(refreshed, lang)
					?: syntheticExternalStream(result.relPath, jfLang, label)
				_attachedStream.value = stream
				if (stream != null) {
					offsetController.selectStream(stream)
					_status.value = "Using ${stream.displayTitle ?: stream.title ?: label}"
				} else {
					_status.value = "Attached — open CC to select the new track"
				}
			} catch (e: Exception) {
				Timber.w(e, "subtitle fetch attach failed")
				_status.value = e.message ?: "Attach failed"
			} finally {
				_busy.value = false
			}
		}
	}

	fun backToLanguage() {
		if (_busy.value) return
		_phase.value = SubtitleFetchPhase.Language
		_results.value = emptyList()
		_status.value = null
	}

	private fun pickAttachedStream(item: BaseItemDto, lang: String): MediaStream? {
		val want = lang.lowercase().take(2)
		val externals = item.mediaStreams.orEmpty()
			.filter { it.type == MediaStreamType.SUBTITLE && (it.isExternal == true || !it.path.isNullOrBlank()) }
		if (externals.isEmpty()) return null
		externals.asReversed().firstOrNull {
			val l = it.language.orEmpty().lowercase().take(2)
			want.isBlank() || l == want || (want == "es" && (l == "sp" || l == "es"))
		}?.let { return it }
		return externals.lastOrNull()
	}

	private fun syntheticExternalStream(relPath: String, lang: String, label: String): MediaStream? {
		if (relPath.isBlank()) return null
		return MediaStream(
			codec = "srt",
			language = lang,
			title = label,
			displayTitle = label,
			isInterlaced = false,
			type = MediaStreamType.SUBTITLE,
			index = 90,
			isExternal = true,
			isTextSubtitleStream = true,
			supportsExternalStream = true,
			path = relPath,
			deliveryMethod = SubtitleDeliveryMethod.EXTERNAL,
			deliveryUrl = "/mediocracy/subtitles/file?rel_path=" +
				java.net.URLEncoder.encode(relPath, Charsets.UTF_8.name()),
			isDefault = false,
			isForced = false,
			isHearingImpaired = false,
		)
	}

	private fun jellyfinLang(code: String): String {
		val c = code.lowercase().take(3)
		return when (c) {
			"es", "spa" -> "spa"
			"en", "eng" -> "eng"
			"pt", "por" -> "por"
			"fr", "fre", "fra" -> "fre"
			"de", "ger", "deu" -> "ger"
			"it", "ita" -> "ita"
			else -> c.ifBlank { "eng" }
		}
	}

	private fun displayLabel(lang: String): String = when (lang.lowercase()) {
		"spa", "es" -> "Spanish - SUBRIP - External"
		"eng", "en" -> "English - SUBRIP - External"
		else -> "${lang.uppercase()} - SUBRIP - External"
	}

	private fun toLibItem(item: BaseItemDto): SubtitleLibItem {
		val imdb = item.providerIds?.entries
			?.firstOrNull { it.key.equals("Imdb", ignoreCase = true) }
			?.value
			.orEmpty()
		return SubtitleLibItem(
			id = item.id.toString(),
			title = item.name.orEmpty(),
			type = item.type?.name.orEmpty(),
			relPath = "",
			imdbId = imdb,
			season = item.parentIndexNumber ?: 0,
			episode = item.indexNumber ?: 0,
		)
	}

	private suspend fun resolveItem(item: BaseItemDto): BaseItemDto {
		if (!item.mediaStreams.isNullOrEmpty() || !item.path.isNullOrBlank()) return item
		return withContext(Dispatchers.IO) {
			runCatching { jellyfin.userLibraryApi.getItem(itemId = item.id).content }
				.getOrDefault(item)
		}
	}

	companion object {
		private const val PREFS = "mediocracy_subs"
		private const val KEY_LANG = "fetch_lang"
		val languages = listOf(
			"es" to "Spanish",
			"en" to "English",
			"pt" to "Portuguese",
			"fr" to "French",
			"de" to "German",
			"it" to "Italian",
			"ja" to "Japanese",
			"ko" to "Korean",
			"zh" to "Chinese",
			"ar" to "Arabic",
			"hi" to "Hindi",
			"ru" to "Russian",
		)
	}
}
