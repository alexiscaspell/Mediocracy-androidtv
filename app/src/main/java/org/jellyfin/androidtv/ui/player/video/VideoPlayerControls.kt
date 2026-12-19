package org.jellyfin.androidtv.ui.player.video

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.integration.mediocracy.SubtitleFetchController
import org.jellyfin.androidtv.integration.mediocracy.SubtitleFetchPhase
import org.jellyfin.androidtv.integration.mediocracy.SubtitleOffsetController
import org.jellyfin.androidtv.integration.mediocracy.TranslateController
import org.jellyfin.androidtv.ui.base.Icon
import org.jellyfin.androidtv.ui.base.LocalTextStyle
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.base.popover.Popover
import org.jellyfin.androidtv.ui.composable.rememberPlayerPositionInfo
import org.jellyfin.androidtv.ui.composable.rememberQueueEntry
import org.jellyfin.androidtv.ui.player.base.PlayerSeekbar
import org.jellyfin.playback.core.PlaybackManager
import org.jellyfin.playback.core.model.PlayState
import org.jellyfin.playback.core.queue.queue
import org.jellyfin.playback.jellyfin.queue.baseItem
import org.jellyfin.sdk.model.api.MediaStreamType
import org.koin.compose.koinInject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit

@Composable
fun VideoPlayerControls(
	playbackManager: PlaybackManager = koinInject(),
	onPlaybackInfoClick: () -> Unit = {},
) {
	val playState by playbackManager.state.playState.collectAsState()
	val entry by rememberQueueEntry(playbackManager)
	val item = entry?.baseItem
	val offsetController = koinInject<SubtitleOffsetController>()
	val translateController = koinInject<TranslateController>()
	val selectedSubIndex by offsetController.selectedIndex.collectAsState()

	var showSubs by remember { mutableStateOf(false) }
	var showAudio by remember { mutableStateOf(false) }
	var showSettings by remember { mutableStateOf(false) }
	var showTranslate by remember { mutableStateOf(false) }
	var showFetchSubs by remember { mutableStateOf(false) }

	val subtitleOptions = remember(item?.id, item?.mediaStreams) {
		buildList {
			add(TrackOption(id = -1, label = "Off"))
			item?.mediaStreams.orEmpty()
				.filter { it.type == MediaStreamType.SUBTITLE }
				.forEach { stream ->
					add(
						TrackOption(
							id = stream.index,
							label = stream.displayTitle ?: stream.language ?: "Subtitle ${stream.index}",
							language = stream.language,
						)
					)
				}
		}
	}
	val audioOptions = remember(item?.id, item?.mediaStreams) {
		item?.mediaStreams.orEmpty()
			.filter { it.type == MediaStreamType.AUDIO }
			.map { stream ->
				TrackOption(
					id = stream.index,
					label = stream.displayTitle ?: stream.language ?: "Audio ${stream.index}",
					language = stream.language,
				)
			}
	}
	var selectedAudioId by remember(item?.id) {
		mutableIntStateOf(audioOptions.firstOrNull()?.id ?: -1)
	}

	val seekbarFocus = remember { FocusRequester() }
	val seekbarInteraction = remember { MutableInteractionSource() }
	val seekbarFocused by seekbarInteraction.collectIsFocusedAsState()

	Column(
		verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
		modifier = Modifier.padding(bottom = 4.dp),
	) {
		// Progress row: default OSD focus so Left/Right scrub the timeline (buttons stay below).
		Row(
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(12.dp),
			modifier = Modifier
				.fillMaxWidth()
				.focusRestorer()
				.focusGroup()
				.onVisibilityChanged { visible ->
					if (visible) seekbarFocus.requestFocus()
				},
		) {
			PositionText(playbackManager, end = false)
			PlayerSeekbar(
				playbackManager = playbackManager,
				colors = MediocracyPlayerTheme.seekbarColors,
				interactionSource = seekbarInteraction,
				modifier = Modifier
					.weight(1f)
					.heightIn(min = if (seekbarFocused) 28.dp else 18.dp)
					.height(if (seekbarFocused) 28.dp else 18.dp)
					.focusRequester(seekbarFocus),
			)
			PositionText(playbackManager, end = true)
		}

		Row(
			horizontalArrangement = Arrangement.spacedBy(8.dp),
			verticalAlignment = Alignment.CenterVertically,
			modifier = Modifier
				.fillMaxWidth()
				.focusRestorer()
				.focusGroup(),
		) {
			PreviousEntryButton(playbackManager)
			RewindButton(playbackManager)
			PlayPauseButton(playbackManager, playState)
			FastForwardButton(playbackManager)
			NextEntryButton(playbackManager)

			Spacer(Modifier.weight(1f))

			Box {
				OsdIconButton(onClick = { showSubs = true }) {
					Icon(
						imageVector = ImageVector.vectorResource(R.drawable.ic_select_subtitle),
						contentDescription = stringResource(R.string.lbl_subtitle_track),
					)
				}
				TrackPickerSheet(
					expanded = showSubs,
					title = stringResource(R.string.lbl_subtitle_track),
					options = subtitleOptions,
					selectedId = selectedSubIndex,
					onDismiss = { showSubs = false },
					onSelect = { option ->
						val stream = item?.mediaStreams?.firstOrNull { it.index == option.id }
						translateController.clear()
						offsetController.selectStream(stream)
						playbackManager.backend.selectSubtitleTrack(
							language = option.language,
							label = option.label.takeIf { option.id >= 0 },
							enabled = option.id >= 0,
						)
					},
				)
			}

			Box {
				TranslateButton(expanded = showTranslate, onExpandedChange = { showTranslate = it })
			}

			Box {
				SubtitleFetchButton(
					expanded = showFetchSubs,
					onExpandedChange = { showFetchSubs = it },
					playbackManager = playbackManager,
				)
			}

			Box {
				OsdIconButton(
					onClick = { showAudio = true },
					enabled = audioOptions.isNotEmpty(),
				) {
					Icon(
						imageVector = ImageVector.vectorResource(R.drawable.ic_select_audio),
						contentDescription = stringResource(R.string.lbl_audio_track),
					)
				}
				TrackPickerSheet(
					expanded = showAudio,
					title = stringResource(R.string.lbl_audio_track),
					options = audioOptions,
					selectedId = selectedAudioId,
					onDismiss = { showAudio = false },
					onSelect = { option ->
						selectedAudioId = option.id
						playbackManager.backend.selectAudioTrack(option.language, option.label)
					},
				)
			}

			Box {
				OsdIconButton(onClick = { showSettings = true }) {
					Icon(
						imageVector = ImageVector.vectorResource(R.drawable.ic_settings),
						contentDescription = stringResource(R.string.lbl_settings),
					)
				}
				PlayerSettingsSheet(
					expanded = showSettings,
					onDismiss = { showSettings = false },
					onPlaybackInfoClick = onPlaybackInfoClick,
					playbackManager = playbackManager,
					offsetController = offsetController,
					audioTrack = audioOptions.indexOfFirst { it.id == selectedAudioId }.coerceAtLeast(0),
				)
			}
		}
	}
}

@Composable
private fun PlayPauseButton(
	playbackManager: PlaybackManager,
	playState: PlayState,
) {
	OsdIconButton(
		onClick = {
			when (playState) {
				PlayState.STOPPED,
				PlayState.ERROR -> playbackManager.state.play()
				PlayState.PLAYING -> playbackManager.state.pause()
				PlayState.PAUSED -> playbackManager.state.unpause()
			}
		},
	) {
		AnimatedContent(playState) { state ->
			when (state) {
				PlayState.PLAYING -> Icon(
					imageVector = ImageVector.vectorResource(R.drawable.ic_pause),
					contentDescription = stringResource(R.string.lbl_pause),
				)
				PlayState.STOPPED,
				PlayState.PAUSED,
				PlayState.ERROR -> Icon(
					imageVector = ImageVector.vectorResource(R.drawable.ic_play),
					contentDescription = stringResource(R.string.lbl_play),
				)
			}
		}
	}
}

@Composable
private fun RewindButton(playbackManager: PlaybackManager) = OsdIconButton(
	onClick = { playbackManager.state.rewind() },
) {
	Icon(
		imageVector = ImageVector.vectorResource(R.drawable.ic_rewind),
		contentDescription = stringResource(R.string.rewind),
	)
}

@Composable
private fun FastForwardButton(playbackManager: PlaybackManager) = OsdIconButton(
	onClick = { playbackManager.state.fastForward() },
) {
	Icon(
		imageVector = ImageVector.vectorResource(R.drawable.ic_fast_forward),
		contentDescription = stringResource(R.string.fast_forward),
	)
}

@Composable
private fun PreviousEntryButton(playbackManager: PlaybackManager) {
	val entryIndex by playbackManager.queue.entryIndex.collectAsState()
	val scope = rememberCoroutineScope()
	OsdIconButton(
		enabled = entryIndex > 0,
		onClick = { scope.launch { playbackManager.queue.previous() } },
	) {
		Icon(
			imageVector = ImageVector.vectorResource(R.drawable.ic_previous),
			contentDescription = stringResource(R.string.lbl_prev_item),
		)
	}
}

@Composable
private fun NextEntryButton(playbackManager: PlaybackManager) {
	val entryIndex by playbackManager.queue.entryIndex.collectAsState()
	val scope = rememberCoroutineScope()
	OsdIconButton(
		enabled = entryIndex < playbackManager.queue.estimatedSize - 1,
		onClick = { scope.launch { playbackManager.queue.next() } },
	) {
		Icon(
			imageVector = ImageVector.vectorResource(R.drawable.ic_next),
			contentDescription = stringResource(R.string.lbl_next_item),
		)
	}
}

private fun Duration.formatted(includeHours: Boolean): String {
	val totalSeconds = toInt(DurationUnit.SECONDS)
	val hours = totalSeconds / 3600
	val minutes = (totalSeconds % 3600) / 60
	val seconds = totalSeconds % 60
	return if (includeHours) "%02d:%02d:%02d".format(hours, minutes, seconds)
	else "%02d:%02d".format(minutes, seconds)
}

@Composable
private fun PositionText(
	playbackManager: PlaybackManager,
	end: Boolean,
) {
	val positionInfo by rememberPlayerPositionInfo(playbackManager, precision = 1.seconds)
	if (positionInfo.duration == Duration.ZERO) {
		Text(
			text = if (end) "--:--" else "00:00",
			style = LocalTextStyle.current.copy(
				color = MediocracyPlayerTheme.TextMuted,
				fontWeight = FontWeight.SemiBold,
				fontSize = 14.sp,
			),
		)
		return
	}
	val text by remember(end) {
		derivedStateOf {
			val includeHours = positionInfo.duration.inWholeMinutes >= 60
			if (end) positionInfo.duration.formatted(includeHours)
			else positionInfo.active.formatted(includeHours)
		}
	}
	Text(
		text = text,
		style = LocalTextStyle.current.copy(
			color = MediocracyPlayerTheme.TextMuted,
			fontWeight = FontWeight.SemiBold,
			fontSize = 14.sp,
		),
	)
}

private val translateLangs = listOf(
	"es" to "Spanish",
	"en" to "English",
	"pt" to "Portuguese",
	"fr" to "French",
	"de" to "German",
	"it" to "Italian",
)

@Composable
private fun SubtitleFetchButton(
	expanded: Boolean,
	onExpandedChange: (Boolean) -> Unit,
	playbackManager: PlaybackManager,
	controller: SubtitleFetchController = koinInject(),
	translateController: TranslateController = koinInject(),
) {
	val busy by controller.busy.collectAsState()
	val status by controller.status.collectAsState()
	val phase by controller.phase.collectAsState()
	val results by controller.results.collectAsState()
	val language by controller.language.collectAsState()
	val attached by controller.attachedStream.collectAsState()
	val entry by rememberQueueEntry(playbackManager)

	LaunchedEffect(expanded) {
		if (expanded) controller.resetUi()
	}
	LaunchedEffect(attached) {
		val stream = attached ?: return@LaunchedEffect
		translateController.clear()
		playbackManager.backend.selectSubtitleTrack(
			language = stream.language,
			label = stream.displayTitle ?: stream.title,
			enabled = true,
		)
		onExpandedChange(false)
	}

	OsdIconButton(
		onClick = { onExpandedChange(true) },
		enabled = !busy && entry?.baseItem != null,
	) {
		Icon(
			imageVector = ImageVector.vectorResource(R.drawable.ic_download),
			contentDescription = stringResource(R.string.lbl_get_subtitles),
		)
	}
	Popover(
		expanded = expanded,
		onDismissRequest = { if (!busy) onExpandedChange(false) },
		alignment = Alignment.TopCenter,
		offset = DpOffset(0.dp, (-8).dp),
		backgroundColor = MediocracyPlayerTheme.Panel,
	) {
		Column(
			Modifier
				.widthIn(min = 280.dp, max = 420.dp)
				.heightIn(max = 360.dp)
				.verticalScroll(rememberScrollState())
				.padding(10.dp),
			verticalArrangement = Arrangement.spacedBy(4.dp),
		) {
			Text(
				text = stringResource(R.string.lbl_get_subtitles),
				style = LocalTextStyle.current.copy(
					color = MediocracyPlayerTheme.Text,
					fontWeight = FontWeight.Bold,
				),
				modifier = Modifier.padding(bottom = 4.dp),
			)
			if (!status.isNullOrBlank()) {
				Text(
					text = status.orEmpty(),
					style = LocalTextStyle.current.copy(
						color = if (status!!.contains("fail", ignoreCase = true) ||
							status!!.contains("No subtitle", ignoreCase = true)
						) {
							MediocracyPlayerTheme.Accent
						} else {
							MediocracyPlayerTheme.TextMuted
						},
					),
					modifier = Modifier.padding(bottom = 4.dp),
				)
			}
			when (phase) {
				SubtitleFetchPhase.Language -> {
					SubtitleFetchController.languages.forEach { (code, label) ->
						val mark = if (code == language) " · last" else ""
						OsdIconButton(
							enabled = !busy,
							onClick = { controller.search(entry?.baseItem, code) },
						) {
							Text(
								text = label + mark,
								style = LocalTextStyle.current.copy(color = MediocracyPlayerTheme.Text),
							)
						}
					}
				}
				SubtitleFetchPhase.Results -> {
					OsdIconButton(
						enabled = !busy,
						onClick = { controller.backToLanguage() },
					) {
						Text(
							text = "← Language",
							style = LocalTextStyle.current.copy(color = MediocracyPlayerTheme.TextMuted),
						)
					}
					results.forEach { hit ->
						val meta = listOfNotNull(
							hit.provider.ifBlank { hit.source }.ifBlank { null },
							hit.language.uppercase().ifBlank { null },
							hit.downloads.takeIf { it > 0 }?.let { "$it downloads" },
							"HI".takeIf { hit.hearingImpaired },
						).joinToString(" · ")
						OsdIconButton(
							enabled = !busy,
							onClick = { controller.attach(entry?.baseItem, hit) },
						) {
							Column {
								Text(
									text = hit.release.ifBlank { hit.title }.ifBlank { "Subtitle" },
									style = LocalTextStyle.current.copy(color = MediocracyPlayerTheme.Text),
								)
								if (meta.isNotBlank()) {
									Text(
										text = meta,
										style = LocalTextStyle.current.copy(
											color = MediocracyPlayerTheme.TextMuted,
											fontSize = 12.sp,
										),
									)
								}
							}
						}
					}
				}
			}
		}
	}
}

@Composable
private fun TranslateButton(
	expanded: Boolean,
	onExpandedChange: (Boolean) -> Unit,
	controller: TranslateController = koinInject(),
	playbackManager: PlaybackManager = koinInject(),
) {
	val busy by controller.busy.collectAsState()
	val status by controller.status.collectAsState()
	val entry by rememberQueueEntry(playbackManager)
	LaunchedEffect(busy, status) {
		if (!busy && status?.startsWith("Showing") == true && expanded) {
			onExpandedChange(false)
		}
	}
	OsdIconButton(
		onClick = { onExpandedChange(true) },
		enabled = !busy,
	) {
		Icon(
			imageVector = ImageVector.vectorResource(R.drawable.ic_abc),
			contentDescription = stringResource(R.string.lbl_translate),
		)
	}
	Popover(
		expanded = expanded,
		onDismissRequest = { if (!busy) onExpandedChange(false) },
		alignment = Alignment.TopCenter,
		offset = DpOffset(0.dp, (-8).dp),
		backgroundColor = MediocracyPlayerTheme.Panel,
	) {
		Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
			Text(
				text = stringResource(R.string.lbl_translate),
				style = LocalTextStyle.current.copy(
					color = MediocracyPlayerTheme.Text,
					fontWeight = FontWeight.Bold,
				),
				modifier = Modifier.padding(bottom = 4.dp),
			)
			if (!status.isNullOrBlank()) {
				Text(
					text = status.orEmpty(),
					style = LocalTextStyle.current.copy(
						color = if (busy) MediocracyPlayerTheme.TextMuted else MediocracyPlayerTheme.Text,
					),
					modifier = Modifier.padding(bottom = 4.dp),
				)
			}
			translateLangs.forEach { (code, label) ->
				OsdIconButton(
					enabled = !busy,
					onClick = {
						controller.translate(entry?.baseItem, code)
					},
				) {
					Text(label, style = LocalTextStyle.current.copy(color = MediocracyPlayerTheme.Text))
				}
			}
			OsdIconButton(
				enabled = !busy,
				onClick = {
					controller.clear()
					onExpandedChange(false)
				},
			) {
				Text("Off", style = LocalTextStyle.current.copy(color = MediocracyPlayerTheme.TextMuted))
			}
		}
	}
}
