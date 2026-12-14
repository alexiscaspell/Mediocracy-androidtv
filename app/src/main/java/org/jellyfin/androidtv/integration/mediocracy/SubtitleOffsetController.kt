package org.jellyfin.androidtv.integration.mediocracy

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

	private var itemId: UUID? = null
	private var streamKey: String? = null
	private var label: String = ""
	private var saved = emptyMap<String, Double>()
	private var saveJob: Job? = null
	var currentItem: BaseItemDto? = null
		private set

	fun bindItem(item: BaseItemDto?) {
		currentItem = item
		itemId = item?.id
		val subs = item?.mediaStreams.orEmpty().filter { it.type == MediaStreamType.SUBTITLE }
		_streams.value = subs
		val stream = pickSubtitleStream(subs) ?: pickSubtitleStream(item?.mediaStreams)
		selectStream(stream)
		_seconds.value = 0.0
		if (itemId == null) return
		scope.launch {
			saved = api.listOffsets(itemId.toString()).associate { it.streamKey to it.offsetSeconds }
			// Re-resolve against the active stream (may be Spanish external with a file: key).
			_seconds.value = currentStreamOffset()?.let(::clampSubtitleOffsetSeconds) ?: 0.0
		}
	}

	fun selectStream(stream: MediaStream?) {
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
