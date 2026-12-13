package org.jellyfin.androidtv.ui.player.video

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import org.jellyfin.androidtv.ui.base.button.IconButton
import org.jellyfin.androidtv.ui.base.button.IconButtonDefaults

/** Transparent OSD control; focused state mirrors web hover (red + scale 1.15). */
@Composable
fun OsdIconButton(
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
	enabled: Boolean = true,
	content: @Composable BoxScope.() -> Unit,
) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	IconButton(
		onClick = onClick,
		enabled = enabled,
		modifier = modifier.scale(if (focused) 1.15f else 1f),
		colors = IconButtonDefaults.colors(
			containerColor = Color.Transparent,
			contentColor = MediocracyPlayerTheme.Text,
			focusedContainerColor = Color.Transparent,
			focusedContentColor = MediocracyPlayerTheme.Accent,
			disabledContainerColor = Color.Transparent,
			disabledContentColor = MediocracyPlayerTheme.TextMuted.copy(alpha = 0.45f),
		),
		contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
		interactionSource = interaction,
		content = content,
	)
}
