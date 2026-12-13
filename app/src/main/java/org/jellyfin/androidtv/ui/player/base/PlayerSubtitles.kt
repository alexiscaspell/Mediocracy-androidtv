package org.jellyfin.androidtv.ui.player.base

import android.graphics.Typeface
import android.util.TypedValue
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.TypefaceCompat
import androidx.core.graphics.alpha
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.playback.core.PlaybackManager
import org.jellyfin.playback.core.ui.PlayerSubtitleView
import org.koin.compose.koinInject

@OptIn(UnstableApi::class)
@Composable
fun PlayerSubtitles(
	modifier: Modifier = Modifier,
	playbackManager: PlaybackManager = koinInject(),
	userPreferences: UserPreferences = koinInject(),
) {
	val context = LocalContext.current
	val textSize = userPreferences[UserPreferences.subtitlesTextSize]
	val bottomPad = userPreferences[UserPreferences.subtitlesOffsetPosition]
	val textColor = userPreferences[UserPreferences.subtitlesTextColor].toInt()
	val backgroundColor = userPreferences[UserPreferences.subtitlesBackgroundColor].toInt()
	val strokeColor = userPreferences[UserPreferences.subtitleTextStrokeColor].toInt()
	val textWeight = userPreferences[UserPreferences.subtitlesTextWeight]
	val typeface = TypefaceCompat.create(context, Typeface.DEFAULT, textWeight, false)

	AndroidView(
		factory = { ctx -> PlayerSubtitleView(ctx) },
		modifier = modifier,
		update = { view ->
			view.playbackManager = playbackManager
			for (i in 0 until view.childCount) {
				val child = view.getChildAt(i) as? SubtitleView ?: continue
				child.setFixedTextSize(TypedValue.COMPLEX_UNIT_DIP, textSize)
				child.setBottomPaddingFraction(bottomPad)
				child.setStyle(
					CaptionStyleCompat(
						textColor,
						backgroundColor,
						0,
						if (strokeColor.alpha > 0) CaptionStyleCompat.EDGE_TYPE_OUTLINE else CaptionStyleCompat.EDGE_TYPE_NONE,
						strokeColor,
						typeface,
					)
				)
			}
		}
	)
}
