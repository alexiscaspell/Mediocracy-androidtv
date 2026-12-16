package org.jellyfin.androidtv.integration.mediocracy

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.plus
import org.jellyfin.playback.core.plugin.PlayerService
import org.jellyfin.playback.core.queue.queue
import org.jellyfin.playback.jellyfin.queue.baseItem
import org.jellyfin.sdk.model.api.MediaStreamType
import kotlin.time.Duration.Companion.seconds

class SubtitleOffsetPlayerService(
	private val controller: SubtitleOffsetController,
) : PlayerService() {
	override suspend fun onInitialize() {
		val main = coroutineScope + Dispatchers.Main
		manager.queue.entry.onEach { entry ->
			controller.bindItem(entry?.baseItem)
			applySelectedSubtitleTrack()
		}.launchIn(main)

		controller.selectedIndex.onEach {
			applySelectedSubtitleTrack()
		}.launchIn(main)

		controller.seconds.onEach { value ->
			manager.backend.setSubtitleOffset(value.seconds)
		}.launchIn(main)
	}

	private fun applySelectedSubtitleTrack() {
		val idx = controller.selectedIndex.value
		if (idx < 0) {
			manager.backend.selectSubtitleTrack(language = null, label = null, enabled = false)
			return
		}
		val stream = controller.streams.value.firstOrNull { it.index == idx }
			?: controller.currentItem?.mediaStreams?.firstOrNull {
				it.type == MediaStreamType.SUBTITLE && it.index == idx
			}
		manager.backend.selectSubtitleTrack(
			language = stream?.language,
			label = stream?.displayTitle ?: stream?.title,
			enabled = true,
		)
	}
}
