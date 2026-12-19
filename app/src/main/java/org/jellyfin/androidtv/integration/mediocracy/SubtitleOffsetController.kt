package org.jellyfin.androidtv.integration.mediocracy

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import java.util.UUID
import kotlin.math.round

/** Soft cap matching deploy/web/mediocracy-subtitle-offset.js (±999s / 3 digits). */
const val SUBTITLE_OFFSET_LIMIT_SECONDS = 999.0

fun clampSubtitleOffsetSeconds(value: Double): Double {
	val rounded = round(value * 10.0) / 10.0
	return rounded.coerceIn(-SUBTITLE_OFFSET_LIMIT_SECONDS, SUBTITLE_OFFSET_LIMIT_SECONDS)
}

/** Accept " -15.6 ", "-15,6", "+3" (locale decimal comma or period). */
fun parseSubtitleOffsetSeconds(raw: String?): Double? {
	if (raw.isNullOrBlank()) return null
	var s = raw.trim().replace(Regex("\\s+"), "")
	val lastComma = s.lastIndexOf(',')
	val lastDot = s.lastIndexOf('.')
	s = when {
		lastComma >= 0 && lastDot >= 0 && lastComma > lastDot ->
			s.replace(".", "").replace(',', '.')
		lastComma >= 0 && lastDot >= 0 ->
			s.replace(",", "")
		lastComma >= 0 ->
			s.replace(',', '.')
		else -> s
	}
	return s.toDoubleOrNull()?.let(::clampSubtitleOffsetSeconds)
}

class SubtitleOffsetController(
	private val api: MediocracyApi,
) {
	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
	private val _seconds = MutableStateFlow(0.0)
	val seconds: StateFlow<Double> = _seconds.asStateFlow()
	private val _streams = MutableStateFlow<List<MediaStream>>(emptyList())
	val streams: StateFlow<List<MediaStream>> = _streams.asStateFlow()
	private val _selectedIndex = MutableStateFlow(-1)
	val selectedIndex: StateFlow<Int> = _selectedIndex.asStateFlow()

	private val _autosyncBusy = MutableStateFlow(false)
	val autosyncBusy: StateFlow<Boolean> = _autosyncBusy.asStateFlow()
	private val _autosyncStatus = MutableStateFlow<String?>(null)
	val autosyncStatus: StateFlow<String?> = _autosyncStatus.asStateFlow()

	private val _shiftCues = MutableStateFlow<List<SrtCue>>(emptyList())
	/**
	 * Cues of the selected track, loaded while a non-zero offset is active. The player
	 * overlay renders them shifted, since the native renderer cannot show cues early.
	 */
	val shiftCues: StateFlow<List<SrtCue>> = _shiftCues.asStateFlow()
	private var shiftCuesKey: String? = null
	private var shiftCuesJob: Job? = null

	private var itemId: UUID? = null
	private var streamKey: String? = null
	private var label: String = ""
	private var saved = emptyMap<String, Double>()
	private var saveJob: Job? = null
	var currentItem: BaseItemDto? = null
		private set

	init {
		scope.launch {
			combine(_seconds, _selectedIndex) { _, _ -> }.collect { refreshShiftCues() }
		}
	}

	fun bindItem(item: BaseItemDto?) {
		currentItem = item
		itemId = item?.id
		val subs = item?.mediaStreams.orEmpty().filter { it.type == MediaStreamType.SUBTITLE }
		_streams.value = subs
		val stream = pickSubtitleStream(subs) ?: pickSubtitleStream(item?.mediaStreams)
		selectStream(stream)
		_seconds.value = 0.0
		refreshShiftCues()
		if (itemId == null) return
		scope.launch {
			saved = api.listOffsets(itemId.toString()).associate { it.streamKey to it.offsetSeconds }
			// Re-resolve against the active stream (may be Spanish external with a file: key).
			_seconds.value = currentStreamOffset()?.let(::clampSubtitleOffsetSeconds) ?: 0.0
			refreshShiftCues()
		}
	}

	fun selectStream(stream: MediaStream?) {
		if (!_autosyncBusy.value) _autosyncStatus.value = null
		_selectedIndex.value = stream?.index ?: -1
		streamKey = stream?.let(::mediaStreamKey)
		label = stream?.subtitleLabel().orEmpty()
		_seconds.value = currentStreamOffset()?.let(::clampSubtitleOffsetSeconds) ?: 0.0
	}

	private fun currentStreamOffset(): Double? {
		val idx = _selectedIndex.value
		val stream = _streams.value.firstOrNull { it.index == idx }
			?: currentItem?.mediaStreams?.firstOrNull { it.type == MediaStreamType.SUBTITLE && it.index == idx }
			?: return streamKey?.let { saved[it] }
		return lookupSavedOffset(saved, stream) ?: streamKey?.let { saved[it] }
	}

	fun setSeconds(value: Double, persist: Boolean = true) {
		_seconds.value = clampSubtitleOffsetSeconds(value)
		if (persist) scheduleSave()
	}

	fun nudge(delta: Double) {
		setSeconds(_seconds.value + delta, persist = true)
	}

	/** Runs Sub Autosync for the selected subtitle track and applies the result. */
	fun autosync(positionSec: Double, audioTrack: Int) {
		val item = currentItem ?: return
		val idx = _selectedIndex.value
		if (idx < 0) {
			_autosyncStatus.value = "Turn on a subtitle track first"
			return
		}
		if (_autosyncBusy.value) return
		_autosyncBusy.value = true
		_autosyncStatus.value = "Listening to the dialogue… (up to a minute)"
		val key = streamKey
		val itemLabel = label
		scope.launch {
			val res = api.subtitleAutosync(
				itemId = item.id.toString(),
				mediaSourceId = item.mediaSources?.firstOrNull()?.id ?: item.id.toString(),
				streamIndex = idx,
				streamKey = key.orEmpty(),
				label = itemLabel,
				positionSec = positionSec,
				audioTrack = audioTrack,
			)
			_autosyncStatus.value = when {
				res.error.isNotBlank() -> "Autosync failed: ${res.error}"
				!res.reliable -> "Could not sync reliably: ${res.reason.ifBlank { "no clear match" }}"
				// Ignore a result for a track the user switched away from meanwhile.
				_selectedIndex.value != idx -> null
				else -> {
					val value = clampSubtitleOffsetSeconds(res.offsetSeconds)
					key?.let { saved = saved + (it to value) }
					setSeconds(value, persist = !res.saved)
					"Synced: %+.1fs (confidence %d%%)".format(value, (res.confidence * 100).toInt())
				}
			}
			_autosyncBusy.value = false
		}
	}

	private fun refreshShiftCues() {
		val item = currentItem
		val idx = _selectedIndex.value
		if (item == null || idx < 0) {
			shiftCuesKey = null
			shiftCuesJob?.cancel()
			_shiftCues.value = emptyList()
			return
		}
		if (_seconds.value == 0.0) return
		val key = "${item.id}:$idx"
		if (key == shiftCuesKey) return
		shiftCuesKey = key
		_shiftCues.value = emptyList()
		shiftCuesJob?.cancel()
		shiftCuesJob = scope.launch {
			val srt = api.subtitleSrt(
				itemId = item.id.toString(),
				mediaSourceId = item.mediaSources?.firstOrNull()?.id ?: item.id.toString(),
				streamIndex = idx,
			)
			val cues = parseSrt(srt)
				.map { it.copy(text = stripCueTags(it.text)) }
				.filter { it.text.isNotBlank() }
			if (shiftCuesKey == key) _shiftCues.value = cues
		}
	}

	fun clearOffset() {
		val id = itemId ?: return
		val key = streamKey ?: return
		_seconds.value = 0.0
		scope.launch { api.deleteOffset(id.toString(), key) }
	}

	fun deleteExternalSubtitle(userId: String, onDone: (Boolean) -> Unit) {
		val item = currentItem ?: return onDone(false)
		val idx = _selectedIndex.value
		if (idx < 0) return onDone(false)
		scope.launch {
			onDone(api.subtitleDelete(item.id.toString(), userId, idx))
		}
	}

	private fun scheduleSave() {
		val id = itemId ?: return
		val key = streamKey ?: return
		saveJob?.cancel()
		saveJob = scope.launch {
			delay(400)
			api.putOffset(
				SubtitleOffset(
					itemId = id.toString(),
					streamKey = key,
					offsetSeconds = _seconds.value,
					label = label,
				)
			)
		}
	}
}
