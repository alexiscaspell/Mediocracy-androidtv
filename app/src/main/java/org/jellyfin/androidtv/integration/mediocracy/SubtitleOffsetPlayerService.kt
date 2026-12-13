package org.jellyfin.androidtv.integration.mediocracy

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.plus
import org.jellyfin.playback.core.plugin.PlayerService
import org.jellyfin.playback.core.queue.queue
import org.jellyfin.playback.jellyfin.queue.baseItem
import kotlin.time.Duration.Companion.seconds

class SubtitleOffsetPlayerService(
	private val controller: SubtitleOffsetController,
) : PlayerService() {
	override suspend fun onInitialize() {
		val main = coroutineScope + Dispatchers.Main
		manager.queue.entry.onEach { entry ->
			controller.bindItem(entry?.baseItem)
		}.launchIn(main)

		controller.seconds.onEach { value ->
			manager.backend.setSubtitleOffset(value.seconds)
		}.launchIn(main)
	}
}
