package org.jellyfin.androidtv.integration.mediocracy

import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import org.jellyfin.playback.core.plugin.PlayerService
import org.jellyfin.playback.core.queue.queue
import org.jellyfin.playback.jellyfin.queue.baseItem
import kotlin.time.Duration.Companion.seconds

class SubtitleOffsetPlayerService(
	private val controller: SubtitleOffsetController,
) : PlayerService() {
	override suspend fun onInitialize() {
		manager.queue.entry.onEach { entry ->
			controller.bindItem(entry?.baseItem)
		}.launchIn(coroutineScope)

		controller.seconds.onEach { value ->
			manager.backend.setSubtitleOffset(value.seconds)
		}.launchIn(coroutineScope)
	}
}
