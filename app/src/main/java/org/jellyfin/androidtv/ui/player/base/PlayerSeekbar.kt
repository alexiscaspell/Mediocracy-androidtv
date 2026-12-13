package org.jellyfin.androidtv.ui.player.base

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import org.jellyfin.androidtv.ui.base.Seekbar
import org.jellyfin.androidtv.ui.base.SeekbarColors
import org.jellyfin.androidtv.ui.base.SeekbarDefaults
import org.jellyfin.androidtv.ui.composable.rememberPlayerProgress
import org.jellyfin.playback.core.PlaybackManager
import org.jellyfin.playback.core.model.PlayState
import org.koin.compose.koinInject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.times

@Composable
fun PlayerSeekbar(
	modifier: Modifier = Modifier,
	colors: SeekbarColors = SeekbarDefaults.colors(),
	playbackManager: PlaybackManager = koinInject<PlaybackManager>(),
	interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
	val playState by playbackManager.state.playState.collectAsState()
	val positionInfo = playbackManager.state.positionInfo
	val progress by rememberPlayerProgress(
		playing = playState == PlayState.PLAYING,
		active = positionInfo.active,
		duration = positionInfo.duration,
	)
	// Seekbar scrub jumps farther than the skip buttons so holding Left/Right can
	// traverse a long movie quickly (accelerates further while held in Seekbar).
	val buttonSkip = remember { playbackManager.options.defaultFastForwardAmount() }
	val scrubStep = remember(positionInfo.duration, buttonSkip) {
		val pct = positionInfo.duration / 50 // ~2% of runtime
		maxOf(buttonSkip, pct, 30.seconds)
	}

	Seekbar(
		progress = progress.toDouble() * positionInfo.duration,
		buffer = positionInfo.buffer,
		duration = positionInfo.duration,
		seekForwardAmount = scrubStep,
		seekRewindAmount = scrubStep,
		onScrubbing = { scrubbing -> playbackManager.state.setScrubbing(scrubbing) },
		onSeek = { progress -> playbackManager.state.seek(progress) },
		modifier = modifier,
		interactionSource = interactionSource,
		colors = colors,
		enabled = positionInfo.duration > Duration.ZERO,
	)
}
