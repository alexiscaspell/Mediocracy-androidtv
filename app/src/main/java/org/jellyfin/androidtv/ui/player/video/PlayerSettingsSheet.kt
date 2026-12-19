package org.jellyfin.androidtv.ui.player.video

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.integration.mediocracy.SubtitleOffsetController
import org.jellyfin.androidtv.ui.base.Icon
import org.jellyfin.androidtv.ui.base.LocalTextStyle
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.base.popover.Popover
import org.jellyfin.playback.core.PlaybackManager
import org.koin.compose.koinInject

private val speedOptions = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)

@Composable
fun PlayerSettingsSheet(
	expanded: Boolean,
	onDismiss: () -> Unit,
	onPlaybackInfoClick: () -> Unit,
	playbackManager: PlaybackManager = koinInject(),
	offsetController: SubtitleOffsetController = koinInject(),
	audioTrack: Int = 0,
) {
	val speed by playbackManager.state.speed.collectAsState()
	val seconds by offsetController.seconds.collectAsState()
	val autosyncBusy by offsetController.autosyncBusy.collectAsState()
	val autosyncStatus by offsetController.autosyncStatus.collectAsState()
	Popover(
		expanded = expanded,
		onDismissRequest = onDismiss,
		alignment = Alignment.TopEnd,
		offset = DpOffset(0.dp, (-8).dp),
		backgroundColor = MediocracyPlayerTheme.Panel,
		shape = RoundedCornerShape(12.dp),
	) {
		SettingsSheetBody(
			seconds = seconds,
			speed = speed,
			onNudge = offsetController::nudge,
			onResetOffset = { offsetController.setSeconds(0.0) },
			autosyncBusy = autosyncBusy,
			autosyncStatus = autosyncStatus,
			onAutosync = {
				val positionSec = playbackManager.state.positionInfo.active.inWholeMilliseconds / 1000.0
				offsetController.autosync(positionSec, audioTrack)
			},
			onSpeed = { playbackManager.state.setSpeed(it) },
			onPlaybackInfoClick = {
				onPlaybackInfoClick()
				onDismiss()
			},
		)
	}
}

@Composable
private fun SettingsSheetBody(
	seconds: Double,
	speed: Float,
	onNudge: (Double) -> Unit,
	onResetOffset: () -> Unit,
	autosyncBusy: Boolean,
	autosyncStatus: String?,
	onAutosync: () -> Unit,
	onSpeed: (Float) -> Unit,
	onPlaybackInfoClick: () -> Unit,
) {
	Column(
		Modifier.widthIn(min = 280.dp, max = 360.dp).padding(14.dp),
		verticalArrangement = Arrangement.spacedBy(10.dp),
	) {
		Text(
			text = stringResource(R.string.lbl_settings),
			style = LocalTextStyle.current.copy(
				color = MediocracyPlayerTheme.Text,
				fontWeight = FontWeight.Bold,
				fontSize = 16.sp,
			),
		)
		Text(
			text = stringResource(R.string.lbl_subtitle_offset),
			style = LocalTextStyle.current.copy(color = MediocracyPlayerTheme.TextMuted, fontSize = 13.sp),
		)
		Text(
			text = "%+.1fs".format(seconds),
			modifier = Modifier.padding(horizontal = 4.dp),
			style = LocalTextStyle.current.copy(color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp),
		)
		// Fine steps (same as before) + coarse ±1/±10 so large offsets like -15.6 are practical on D-pad.
		Row(
			horizontalArrangement = Arrangement.spacedBy(6.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			SheetChip("−0.5") { onNudge(-0.5) }
			SheetChip("−0.1") { onNudge(-0.1) }
			SheetChip("+0.1") { onNudge(0.1) }
			SheetChip("+0.5") { onNudge(0.5) }
		}
		Row(
			horizontalArrangement = Arrangement.spacedBy(6.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			SheetChip("−10") { onNudge(-10.0) }
			SheetChip("−1") { onNudge(-1.0) }
			SheetChip("+1") { onNudge(1.0) }
			SheetChip("+10") { onNudge(10.0) }
			SheetChip("0", onClick = onResetOffset)
		}
		SheetRow(
			label = if (autosyncBusy) "Sub Autosync — syncing…" else "Sub Autosync",
			icon = ImageVector.vectorResource(R.drawable.ic_subtitles),
			onClick = { if (!autosyncBusy) onAutosync() },
		)
		if (!autosyncStatus.isNullOrBlank()) {
			Text(
				text = autosyncStatus,
				modifier = Modifier.padding(horizontal = 4.dp),
				style = LocalTextStyle.current.copy(color = MediocracyPlayerTheme.TextMuted, fontSize = 12.sp),
			)
		}
		Text(
			text = "Playback speed",
			style = LocalTextStyle.current.copy(color = MediocracyPlayerTheme.TextMuted, fontSize = 13.sp),
		)
		Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
			speedOptions.forEach { option ->
				SheetChip(
					label = if (option == 1f) "1x" else "${option}x",
					selected = kotlin.math.abs(speed - option) < 0.01f,
				) { onSpeed(option) }
			}
		}
		SheetRow(
			label = stringResource(R.string.playback_info),
			icon = ImageVector.vectorResource(R.drawable.ic_info),
			onClick = onPlaybackInfoClick,
		)
	}
}

@Composable
fun TrackPickerSheet(
	expanded: Boolean,
	title: String,
	options: List<TrackOption>,
	selectedId: Int,
	onSelect: (TrackOption) -> Unit,
	onDismiss: () -> Unit,
) {
	Popover(
		expanded = expanded,
		onDismissRequest = onDismiss,
		alignment = Alignment.TopEnd,
		offset = DpOffset(0.dp, (-8).dp),
		backgroundColor = MediocracyPlayerTheme.Panel,
		shape = RoundedCornerShape(12.dp),
	) {
		TrackPickerBody(
			title = title,
			options = options,
			selectedId = selectedId,
			onSelect = {
				onSelect(it)
				onDismiss()
			},
		)
	}
}

@Composable
private fun TrackPickerBody(
	title: String,
	options: List<TrackOption>,
	selectedId: Int,
	onSelect: (TrackOption) -> Unit,
) {
	Column(
		Modifier.widthIn(min = 260.dp, max = 400.dp).padding(12.dp),
		verticalArrangement = Arrangement.spacedBy(6.dp),
	) {
		Text(
			text = title,
			modifier = Modifier.padding(bottom = 4.dp),
			style = LocalTextStyle.current.copy(
				color = MediocracyPlayerTheme.Text,
				fontWeight = FontWeight.Bold,
				fontSize = 16.sp,
			),
		)
		options.forEach { option ->
			SheetRow(
				label = option.label,
				selected = option.id == selectedId,
				onClick = { onSelect(option) },
			)
		}
	}
}

data class TrackOption(
	val id: Int,
	val label: String,
	val language: String? = null,
)

@Composable
private fun SheetChip(
	label: String,
	selected: Boolean = false,
	onClick: () -> Unit,
) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	val shape = RoundedCornerShape(8.dp)
	Text(
		text = label,
		style = LocalTextStyle.current.copy(
			color = Color.White,
			fontWeight = if (focused || selected) FontWeight.Bold else FontWeight.SemiBold,
			fontSize = 13.sp,
		),
		modifier = Modifier
			.scale(if (focused) 1.06f else 1f)
			.background(
				when {
					focused -> MediocracyPlayerTheme.Accent
					selected -> Color(0xFF3B1518)
					else -> Color(0xFF2A2A34)
				},
				shape,
			)
			.border(
				width = if (focused) 2.dp else 1.dp,
				color = when {
					focused -> MediocracyPlayerTheme.FocusRing
					selected -> MediocracyPlayerTheme.Accent
					else -> MediocracyPlayerTheme.PanelBorder
				},
				shape = shape,
			)
			.clickable(interactionSource = interaction, indication = null, onClick = onClick)
			.focusable(interactionSource = interaction)
			.padding(horizontal = 10.dp, vertical = 8.dp),
	)
}

@Composable
private fun SheetRow(
	label: String,
	onClick: () -> Unit,
	selected: Boolean = false,
	icon: ImageVector? = null,
) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	val shape = RoundedCornerShape(8.dp)
	Row(
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(10.dp),
		modifier = Modifier
			.fillMaxWidth()
			.scale(if (focused) 1.02f else 1f)
			.background(
				when {
					focused -> Color(0xFF3B1518)
					selected -> Color(0xFF2A1012)
					else -> Color.Transparent
				},
				shape,
			)
			.border(
				width = if (focused) 2.dp else 0.dp,
				color = if (focused) MediocracyPlayerTheme.FocusRing else Color.Transparent,
				shape = shape,
			)
			.clickable(interactionSource = interaction, indication = null, onClick = onClick)
			.focusable(interactionSource = interaction)
			.padding(horizontal = 12.dp, vertical = 10.dp),
	) {
		if (icon != null) {
			Icon(
				imageVector = icon,
				contentDescription = null,
				tint = if (focused) MediocracyPlayerTheme.Accent else Color.White,
			)
		}
		if (selected) {
			Text("✓", style = LocalTextStyle.current.copy(color = MediocracyPlayerTheme.Accent))
		}
		Text(
			text = label,
			style = LocalTextStyle.current.copy(
				color = Color.White,
				fontWeight = if (focused || selected) FontWeight.Bold else FontWeight.Normal,
			),
		)
	}
}
