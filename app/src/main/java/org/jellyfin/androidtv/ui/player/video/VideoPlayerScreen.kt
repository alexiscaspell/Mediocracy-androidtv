package org.jellyfin.androidtv.ui.player.video

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.jellyfin.androidtv.integration.mediocracy.TranslateController
import org.jellyfin.androidtv.integration.mediocracy.cueTextAt
import org.jellyfin.androidtv.integration.mediocracy.SubtitleOffsetController
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.composable.rememberPlayerPositionInfo
import org.jellyfin.androidtv.ui.composable.rememberQueueEntry
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.map
import org.jellyfin.androidtv.data.service.BackgroundService
import org.jellyfin.androidtv.ui.ScreensaverLock
import org.jellyfin.androidtv.ui.player.base.PlayerSubtitles
import org.jellyfin.androidtv.ui.player.base.PlayerSurface
import org.jellyfin.androidtv.ui.player.base.toast.MediaToastRegistry
import org.jellyfin.androidtv.ui.player.video.toast.rememberPlaybackManagerMediaToastEmitter
import org.jellyfin.playback.core.PlaybackManager
import org.jellyfin.playback.core.model.PlayState
import org.jellyfin.playback.jellyfin.queue.baseItem
import org.koin.compose.koinInject

private const val DefaultVideoAspectRatio = 16f / 9f

@Composable
fun VideoPlayerScreen() {
	val playbackManager = koinInject<PlaybackManager>()

	val backgroundService = koinInject<BackgroundService>()
	LaunchedEffect(backgroundService) {
		backgroundService.clearBackgrounds()
	}

	val playing by remember {
		playbackManager.state.playState.map { it == PlayState.PLAYING }
	}.collectAsState(false)
	ScreensaverLock(
		enabled = playing,
	)

	val videoSize by playbackManager.state.videoSize.collectAsState()
	val aspectRatio = videoSize.aspectRatio.takeIf { !it.isNaN() && it > 0f } ?: DefaultVideoAspectRatio

	val coroutineScope = rememberCoroutineScope()
	val mediaToastRegistry = remember { MediaToastRegistry(coroutineScope) }
	rememberPlaybackManagerMediaToastEmitter(playbackManager, mediaToastRegistry)
	val translate = koinInject<TranslateController>()
	val offsetController = koinInject<SubtitleOffsetController>()
	val cues by translate.cues.collectAsState()
	val translateStatus by translate.status.collectAsState()
	val translateBusy by translate.busy.collectAsState()
	val offset by offsetController.seconds.collectAsState()
	val shiftCues by offsetController.shiftCues.collectAsState()
	val position by rememberPlayerPositionInfo(playbackManager, precision = 200.milliseconds)
	val entry by rememberQueueEntry(playbackManager)
	LaunchedEffect(entry?.baseItem?.id) {
		translate.clear()
	}

	Box(
		modifier = Modifier
			.background(Color.Black)
			.fillMaxSize()
	) {
		PlayerSurface(
			playbackManager = playbackManager,
			modifier = Modifier
				.aspectRatio(aspectRatio, videoSize.height < videoSize.width)
				.fillMaxSize()
				.align(Alignment.Center)
		)

		VideoPlayerOverlay(
			playbackManager = playbackManager,
			mediaToastRegistry = mediaToastRegistry,
		)

		val subtitlePlane = Modifier
			.aspectRatio(aspectRatio, videoSize.height < videoSize.width)
			.fillMaxSize()
			.align(Alignment.Center)
		val overlayCues = when {
			cues.isNotEmpty() -> cues
			offset != 0.0 -> shiftCues
			else -> emptyList()
		}
		if (overlayCues.isEmpty()) {
			PlayerSubtitles(
				playbackManager = playbackManager,
				modifier = subtitlePlane,
			)
		} else {
			TranslatedSubtitles(
				text = cueTextAt(overlayCues, position.active.inWholeMilliseconds, offset),
				modifier = subtitlePlane,
			)
		}

		if (!translateStatus.isNullOrBlank() && (translateBusy || cues.isEmpty())) {
			Text(
				text = translateStatus.orEmpty(),
				color = Color.White,
				modifier = Modifier
					.align(Alignment.BottomCenter)
					.padding(bottom = 160.dp, start = 48.dp, end = 48.dp)
					.background(
						Color.Black.copy(alpha = 0.9f),
						shape = RoundedCornerShape(10.dp),
					)
					.padding(horizontal = 16.dp, vertical = 10.dp)
			)
		}
	}
}
