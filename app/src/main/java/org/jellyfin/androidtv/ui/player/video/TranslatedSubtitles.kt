package org.jellyfin.androidtv.ui.player.video

import android.graphics.Typeface
import android.util.TypedValue
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.TypefaceCompat
import androidx.core.graphics.alpha
import androidx.core.text.HtmlCompat
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import org.jellyfin.androidtv.preference.UserPreferences
import org.koin.compose.koinInject

/** Renders translated SRT text with the same style/size/position as native ExoPlayer subtitles. */
@OptIn(UnstableApi::class)
@Composable
fun TranslatedSubtitles(
	text: String,
	modifier: Modifier = Modifier,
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
		modifier = modifier,
		factory = { ctx ->
			SubtitleView(ctx).apply {
				setUserDefaultStyle()
				setUserDefaultTextSize()
			}
		},
		update = { view ->
			view.setFixedTextSize(TypedValue.COMPLEX_UNIT_DIP, textSize)
			view.setBottomPaddingFraction(bottomPad)
			view.setStyle(
				CaptionStyleCompat(
					textColor,
					backgroundColor,
					0,
					if (strokeColor.alpha > 0) CaptionStyleCompat.EDGE_TYPE_OUTLINE else CaptionStyleCompat.EDGE_TYPE_NONE,
					strokeColor,
					typeface,
				)
			)
			if (text.isBlank()) {
				view.setCues(emptyList())
			} else {
				// Jellyfin/LibreTranslate SRT often keeps <i>/<b>/<font>; ExoPlayer native
				// cues parse those as Spanned — plain setText() shows the tags literally.
				val html = text
					.replace("&nbsp;", " ")
					.replace("\n", "<br>")
				val spanned = HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_COMPACT)
				view.setCues(
					listOf(
						Cue.Builder()
							.setText(spanned)
							.build()
					)
				)
			}
		},
	)
}
