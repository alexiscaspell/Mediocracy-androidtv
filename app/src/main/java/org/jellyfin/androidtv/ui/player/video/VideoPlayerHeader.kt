package org.jellyfin.androidtv.ui.player.video

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Offset
import org.jellyfin.androidtv.ui.base.LocalTextStyle
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.player.base.PlayerHeader
import org.jellyfin.sdk.model.api.BaseItemDto

@Composable
@Stable
fun VideoPlayerHeader(
	item: BaseItemDto?,
) {
	PlayerHeader {
		if (item != null) {
			Text(
				text = item.name.orEmpty(),
				overflow = TextOverflow.Ellipsis,
				maxLines = 1,
				style = LocalTextStyle.current.copy(
					color = MediocracyPlayerTheme.Text,
					fontSize = 24.sp,
					fontWeight = FontWeight.Bold,
					shadow = Shadow(
						color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.9f),
						offset = Offset(0f, 2f),
						blurRadius = 10f,
					),
				),
			)

			val secondary = item.seriesName.orEmpty()
			if (secondary.isNotBlank()) {
				Text(
					text = secondary,
					overflow = TextOverflow.Ellipsis,
					maxLines = 1,
					style = LocalTextStyle.current.copy(
						color = MediocracyPlayerTheme.TextMuted,
						fontSize = 16.sp,
						fontWeight = FontWeight.SemiBold,
					),
				)
			}
		}
	}
}
