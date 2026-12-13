package org.jellyfin.androidtv.ui.base

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.times

@Immutable
data class SeekbarColors(
	val backgroundColor: Color,
	val bufferColor: Color,
	val progressColor: Color,
	val knobColor: Color,
)

object SeekbarDefaults {
	@ReadOnlyComposable
	@Composable
	fun colors(
		backgroundColor: Color = JellyfinTheme.colorScheme.rangeControlBackground,
		bufferColor: Color = JellyfinTheme.colorScheme.seekbarBuffer,
		progressColor: Color = JellyfinTheme.colorScheme.rangeControlFill,
		knobColor: Color = JellyfinTheme.colorScheme.rangeControlKnob,
	) = SeekbarColors(
		backgroundColor = backgroundColor,
		bufferColor = bufferColor,
		progressColor = progressColor,
		knobColor = knobColor,
	)
}

@Composable
fun Seekbar(
	modifier: Modifier = Modifier,
	interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
	progress: Duration = Duration.ZERO,
	buffer: Duration = Duration.ZERO,
	duration: Duration = Duration.ZERO,
	seekForwardAmount: Duration = duration / 100,
	seekRewindAmount: Duration = duration / 100,
	onScrubbing: ((scrubbing: Boolean) -> Unit)? = null,
	onSeek: ((progress: Duration) -> Unit)? = null,
	enabled: Boolean = true,
	colors: SeekbarColors = SeekbarDefaults.colors(),
) {
	val durationMs = duration.inWholeMilliseconds.toFloat().coerceAtLeast(1f)
	val progressPercentage = progress.inWholeMilliseconds.toFloat() / durationMs
	val bufferPercentage = buffer.inWholeMilliseconds.toFloat() / durationMs
	val seekForwardPercentage = seekForwardAmount.inWholeMilliseconds.toFloat() / durationMs
	val seekRewindPercentage = seekRewindAmount.inWholeMilliseconds.toFloat() / durationMs

	Seekbar(
		modifier = modifier,
		interactionSource = interactionSource,
		progress = progressPercentage,
		buffer = bufferPercentage,
		seekForwardAmount = seekForwardPercentage,
		seekRewindAmount = seekRewindPercentage,
		onScrubbing = onScrubbing,
		onSeek = if (onSeek == null) null else { progress -> onSeek(progress.toDouble() * duration) },
		enabled = enabled,
		colors = colors,
	)
}

@Composable
fun Seekbar(
	modifier: Modifier = Modifier,
	interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
	progress: Float = 0f,
	buffer: Float = 0f,
	seekForwardAmount: Float = 0.01f,
	seekRewindAmount: Float = 0.01f,
	onScrubbing: ((scrubbing: Boolean) -> Unit)? = null,
	onSeek: ((progress: Float) -> Unit)? = null,
	enabled: Boolean = true,
	colors: SeekbarColors = SeekbarDefaults.colors(),
) {
	val coroutineScope = rememberCoroutineScope()
	val focused by interactionSource.collectIsFocusedAsState()
	var progressOverride by remember { mutableStateOf<Float?>(null) }
	val visibleProgress = progressOverride ?: progress
	val knobAlpha by animateFloatAsState(if (focused) 1f else 0f)
	val barScale by animateFloatAsState(if (focused) 1.8f else 1f)
	var scrubCancelJob by remember { mutableStateOf<Job?>(null) }
	// Hold acceleration: each repeated KeyDown while scrubbing increases step size.
	var holdSteps by remember { mutableIntStateOf(0) }
	var lastDir by remember { mutableIntStateOf(0) }

	fun stepAmount(forward: Boolean): Float {
		val base = if (forward) seekForwardAmount else seekRewindAmount
		// 1x → ~8x over a sustained hold; caps so a full scrub still takes several presses.
		val factor = (1f + holdSteps / 2f).coerceAtMost(8f)
		return (base * factor).coerceAtMost(0.08f)
	}

	Box(
		modifier = modifier
			.onKeyEvent {
				if (!enabled) return@onKeyEvent false

				val isForward = it.key == Key.DirectionRight
				val isRewind = it.key == Key.DirectionLeft
				val isScrubbing = isForward || isRewind
				val isKeyUp = it.type == KeyEventType.KeyUp
				val isKeyDown = it.type == KeyEventType.KeyDown
				val dir = when {
					isForward -> 1
					isRewind -> -1
					else -> 0
				}

				if (isScrubbing && isKeyDown) {
					if (dir != lastDir) {
						holdSteps = 0
						lastDir = dir
					} else {
						holdSteps += 1
					}
					scrubCancelJob?.cancel()
					onScrubbing?.invoke(true)

					val delta = stepAmount(isForward)
					val newProgress = if (isForward) {
						(visibleProgress + delta).coerceAtMost(1f)
					} else {
						(visibleProgress - delta).coerceAtLeast(0f)
					}
					if (visibleProgress != newProgress) {
						progressOverride = newProgress
						onSeek?.invoke(newProgress)
					}
					return@onKeyEvent true
				}

				if (isScrubbing && isKeyUp) {
					holdSteps = 0
					lastDir = 0
					scrubCancelJob?.cancel()
					scrubCancelJob = coroutineScope.launch {
						delay(350.milliseconds)
						onScrubbing?.invoke(false)
						progressOverride = null
					}
					return@onKeyEvent true
				}

				false
			}
			.focusable(interactionSource = interactionSource, enabled = enabled)
			.drawWithContent {
				val barHeight = size.height * (0.45f * barScale).coerceAtMost(1f)
				val top = (size.height - barHeight) / 2f
				val barCornerRadius = CornerRadius(barHeight, barHeight)

				// Background bar
				drawRoundRect(
					color = colors.backgroundColor,
					topLeft = Offset(0f, top),
					size = size.copy(height = barHeight),
					cornerRadius = barCornerRadius,
				)

				// Buffer bar
				if (buffer > 0f) {
					drawRoundRect(
						color = colors.bufferColor,
						topLeft = Offset(0f, top),
						size = size.copy(
							width = buffer * size.width,
							height = barHeight,
						),
						cornerRadius = barCornerRadius,
					)
				}

				// Progress bar
				if (visibleProgress > 0f) {
					drawRoundRect(
						color = colors.progressColor,
						topLeft = Offset(0f, top),
						size = size.copy(
							width = visibleProgress * size.width,
							height = barHeight,
						),
						cornerRadius = barCornerRadius,
					)
				}

				// Progress knob — larger when focused for TV readability
				val knobRadius = min(size.height * 0.55f, 18f) * if (focused) 1.25f else 1f
				drawCircle(
					color = colors.knobColor,
					alpha = if (focused) 1f else knobAlpha,
					center = center.copy(
						x = (visibleProgress * size.width).coerceIn(knobRadius, size.width - knobRadius),
					),
					radius = knobRadius,
				)
			}
	)
}
