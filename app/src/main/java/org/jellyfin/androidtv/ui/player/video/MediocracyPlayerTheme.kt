package org.jellyfin.androidtv.ui.player.video

import androidx.compose.ui.graphics.Color
import org.jellyfin.androidtv.ui.base.SeekbarColors

/** Netflix-style colors matching deploy/web/mediocracy-theme.css player OSD. */
object MediocracyPlayerTheme {
	val Accent = Color(0xFFE50914)
	val AccentHover = Color(0xFFF6121D)
	val Text = Color.White
	val TextMuted = Color(0xFFB3B3B3)
	val Panel = Color(0xFF16161E)
	val PanelBorder = Color(0xFF5A5A6A)
	val FocusRing = Color.White
	val SeekBackground = Color.White.copy(alpha = 0.25f)
	val SeekBuffer = Color.White.copy(alpha = 0.42f)

	val seekbarColors = SeekbarColors(
		backgroundColor = SeekBackground,
		bufferColor = SeekBuffer,
		progressColor = Accent,
		knobColor = Accent,
	)
}
