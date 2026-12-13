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
import java.util.UUID
import kotlin.math.round

class SubtitleOffsetController(
	private val api: MediocracyApi,
) {
	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
	private val _seconds = MutableStateFlow(0.0)
	val seconds: StateFlow<Double> = _seconds.asStateFlow()

	private var itemId: UUID? = null
	private var streamKey: String? = null
	private var label: String = ""
	private var saveJob: Job? = null

	fun bindItem(item: BaseItemDto?) {
		itemId = item?.id
		val stream = pickSubtitleStream(item?.mediaStreams)
		streamKey = stream?.let(::mediaStreamKey)
		label = stream?.subtitleLabel().orEmpty()
		_seconds.value = 0.0
		if (itemId == null || streamKey == null) return
		scope.launch {
			val list = api.listOffsets(itemId.toString())
			val match = list.firstOrNull { it.streamKey == streamKey }
			_seconds.value = match?.offsetSeconds ?: 0.0
		}
	}

	fun setSeconds(value: Double, persist: Boolean = true) {
		val rounded = round(value * 10.0) / 10.0
		_seconds.value = rounded
		if (persist) scheduleSave()
	}

	fun nudge(delta: Double) {
		setSeconds(_seconds.value + delta, persist = true)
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
