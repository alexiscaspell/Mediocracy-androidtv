package org.jellyfin.androidtv.integration.mediocracy

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.MediaStreamType
import timber.log.Timber

class TranslateController(
	private val api: MediocracyApi,
	private val jellyfin: ApiClient,
	private val offsetController: SubtitleOffsetController,
) {
	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
	private val _cues = MutableStateFlow<List<SrtCue>>(emptyList())
	val cues = _cues.asStateFlow()
	private val _busy = MutableStateFlow(false)
	val busy = _busy.asStateFlow()
	private val _status = MutableStateFlow<String?>(null)
	val status = _status.asStateFlow()

	fun clear() {
		_cues.value = emptyList()
		_status.value = null
	}

	fun translate(item: BaseItemDto?, target: String) {
		if (_busy.value) return
		if (item == null) {
			_status.value = "No playing item"
			return
		}
		_busy.value = true
		_status.value = "Translating…"
		scope.launch {
			try {
				val full = resolveItem(item)
				val streams = subtitleStreams(full)
				if (streams.isEmpty()) {
					_status.value = "No subtitle track on this title"
					_cues.value = emptyList()
					return@launch
				}
				val selected = offsetController.selectedIndex.value
				val stale = subtitleStreams(item).firstOrNull { it.index == selected }
				val stream = when {
					selected >= 0 -> streams.firstOrNull { it.index == selected }
					else -> null
				} ?: stale?.let { old ->
					val key = mediaStreamKey(old)
					streams.firstOrNull { mediaStreamKey(it) == key }
						?: streams.firstOrNull { it.language.equals(old.language, ignoreCase = true) }
				} ?: pickSubtitleStream(streams) ?: streams.first()
				if (selected < 0 || stream.index != selected) {
					// Keep offset/controller in sync so a later translate uses the same track.
					offsetController.selectStream(stream)
				}
				val mediaSourceId = full.mediaSources?.firstOrNull()?.id
					?: item.mediaSources?.firstOrNull()?.id
					?: full.id.toString()
				val sourceLang = stream.language
					?.lowercase()
					?.substringBefore('-')
					?.takeIf { it.isNotBlank() }
					?: "auto"
				Timber.i(
					"translate item=%s source=%s idx=%d target=%s mediaSource=%s",
					full.id, sourceLang, stream.index, target, mediaSourceId,
				)
				val result = api.translate(
					itemId = full.id.toString(),
					mediaSourceId = mediaSourceId,
					streamIndex = stream.index,
					streamKey = mediaStreamKey(stream),
					source = sourceLang,
					target = target,
				)
				if (!result.ok || result.srt.isBlank()) {
					_cues.value = emptyList()
					_status.value = result.error.ifBlank { "Translate failed" }
					Timber.w("translate failed: %s", _status.value)
				} else {
					val parsed = parseSrt(result.srt)
					_cues.value = parsed
					_status.value = if (parsed.isEmpty()) {
						"Translation empty"
					} else {
						"Showing ${target.uppercase()} (${parsed.size} lines)"
					}
					Timber.i("translate ok cues=%d", parsed.size)
				}
			} catch (e: Exception) {
				Timber.w(e, "translate crashed")
				_cues.value = emptyList()
				_status.value = e.message ?: "Translate failed"
			} finally {
				_busy.value = false
			}
		}
	}

	private fun subtitleStreams(item: BaseItemDto): List<org.jellyfin.sdk.model.api.MediaStream> {
		val fromItem = item.mediaStreams.orEmpty().filter { it.type == MediaStreamType.SUBTITLE }
		if (fromItem.isNotEmpty()) return fromItem
		return item.mediaSources.orEmpty()
			.flatMap { it.mediaStreams.orEmpty() }
			.filter { it.type == MediaStreamType.SUBTITLE }
			.distinctBy { it.index }
	}

	private suspend fun resolveItem(item: BaseItemDto): BaseItemDto {
		// Always refresh: a sidecar added during playback can renumber streams, so the
		// index the player still holds may now point at audio.
		return withContext(Dispatchers.IO) {
			runCatching { jellyfin.userLibraryApi.getItem(itemId = item.id).content }
				.getOrDefault(item)
		}
	}
}
