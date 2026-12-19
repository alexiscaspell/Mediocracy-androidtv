package org.jellyfin.androidtv.ui.itemdetail

import android.content.ActivityNotFoundException
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.data.model.DataRefreshService
import org.jellyfin.androidtv.data.repository.ItemMutationRepository
import org.jellyfin.androidtv.data.repository.ItemRepository
import org.jellyfin.androidtv.integration.mediocracy.parseSubtitleOffsetSeconds
import org.jellyfin.androidtv.integration.mediocracy.subtitleLabel
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.util.TimeUtils
import org.jellyfin.androidtv.util.apiclient.getSeriesOverview
import org.jellyfin.androidtv.util.popupMenu
import org.jellyfin.androidtv.util.sdk.TrailerUtils.getExternalTrailerIntent
import org.jellyfin.androidtv.util.sdk.compat.canResume
import org.jellyfin.androidtv.util.sdk.compat.copyWithUserData
import org.jellyfin.androidtv.util.showIfNotEmpty
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.liveTvApi
import org.jellyfin.sdk.api.client.extensions.mediaInfoApi
import org.jellyfin.sdk.api.client.extensions.tvShowsApi
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.PlaybackInfoDto
import org.jellyfin.sdk.model.api.SeriesTimerInfoDto
import org.jellyfin.sdk.model.extensions.ticks
import org.jellyfin.sdk.model.serializer.toUUID
import org.koin.android.ext.android.inject
import timber.log.Timber
import java.time.Instant
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

fun FullDetailsFragment.deleteItem(
	api: ApiClient,
	item: BaseItemDto,
	dataRefreshService: DataRefreshService,
	navigationRepository: NavigationRepository,
) = lifecycleScope.launch {
	Timber.i("Deleting item ${item.name} (id=${item.id})")

	try {
		withContext(Dispatchers.IO) {
			api.libraryApi.deleteItem(item.id)
		}
	} catch (error: ApiClientException) {
		Timber.e(error, "Failed to delete item ${item.name} (id=${item.id})")
		Toast.makeText(
			context,
			getString(R.string.item_deletion_failed, item.name),
			Toast.LENGTH_LONG
		).show()
		return@launch
	}

	dataRefreshService.lastDeletedItemId = item.id

	if (navigationRepository.canGoBack) navigationRepository.goBack()
	else navigationRepository.navigate(Destinations.home)

	Toast.makeText(context, getString(R.string.item_deleted, item.name), Toast.LENGTH_LONG).show()
}

fun FullDetailsFragment.showDetailsMenu(
	view: View,
	baseItemDto: BaseItemDto,
) = popupMenu(requireContext(), view) {
	// for each button check if it exists (not-null) and is invisible (overflow prevention)
	if (queueButton?.isVisible == false) {
		item(getString(R.string.lbl_add_to_queue)) { addItemToQueue() }
	}

	if (shuffleButton?.isVisible == false) {
		item(getString(R.string.lbl_shuffle_all)) { shufflePlay() }
	}

	if (trailerButton?.isVisible == false) {
		item(getString(R.string.lbl_play_trailers)) { playTrailers() }
	}

	if (favButton?.isVisible == false) {
		val favoriteStringRes = when (baseItemDto.userData?.isFavorite) {
			true -> R.string.lbl_remove_favorite
			else -> R.string.lbl_add_favorite
		}

		item(getString(favoriteStringRes)) { toggleFavorite() }
	}

	if (goToSeriesButton?.isVisible == false) {
		item(getString(R.string.lbl_goto_series)) { gotoSeries() }
	}
}.showIfNotEmpty()

fun FullDetailsFragment.createFakeSeriesTimerBaseItemDto(timer: SeriesTimerInfoDto) = BaseItemDto(
	id = requireNotNull(timer.id).toUUID(),
	type = BaseItemKind.FOLDER,
	mediaType = MediaType.UNKNOWN,
	seriesTimerId = timer.id,
	name = timer.name,
	overview = timer.getSeriesOverview(requireContext()),
)

fun FullDetailsFragment.toggleFavorite() {
	val itemMutationRepository by inject<ItemMutationRepository>()
	val dataRefreshService by inject<DataRefreshService>()

	lifecycleScope.launch {
		val userData = itemMutationRepository.setFavorite(
			item = mBaseItem.id,
			favorite = !(mBaseItem.userData?.isFavorite ?: false)
		)
		mBaseItem = mBaseItem.copyWithUserData(userData)
		favButton.isActivated = userData.isFavorite
		dataRefreshService.lastFavoriteUpdate = Instant.now()
	}
}

fun FullDetailsFragment.togglePlayed() {
	val itemMutationRepository by inject<ItemMutationRepository>()
	val dataRefreshService by inject<DataRefreshService>()

	lifecycleScope.launch {
		val userData = itemMutationRepository.setPlayed(
			item = mBaseItem.id,
			played = !(mBaseItem.userData?.played ?: false)
		)
		mBaseItem = mBaseItem.copyWithUserData(userData)
		mWatchedToggleButton.isActivated = userData.played

		// Adjust resume
		mResumeButton?.apply {
			isVisible = mBaseItem.canResume
		}

		// Force lists to re-fetch
		dataRefreshService.lastPlayback = Instant.now()
		when (mBaseItem.type) {
			BaseItemKind.MOVIE -> dataRefreshService.lastMoviePlayback = Instant.now()
			BaseItemKind.EPISODE -> dataRefreshService.lastTvPlayback = Instant.now()
			else -> Unit
		}

		showMoreButtonIfNeeded()
	}
}

fun FullDetailsFragment.playTrailers() {
	val localTrailerCount = mBaseItem.localTrailerCount ?: 0

	// External trailer
	if (localTrailerCount < 1) try {
		val intent = getExternalTrailerIntent(requireContext(), mBaseItem)
		if (intent != null) startActivity(intent)
	} catch (exception: ActivityNotFoundException) {
		Timber.w(exception, "Unable to open external trailer")
		Toast.makeText(
			requireContext(),
			getString(R.string.no_player_message),
			Toast.LENGTH_LONG
		).show()
	} else lifecycleScope.launch {
		val api by inject<ApiClient>()

		try {
			val trailers = withContext(Dispatchers.IO) {
				api.userLibraryApi.getLocalTrailers(mBaseItem.id).content
			}
			play(trailers, 0, false)
		} catch (exception: ApiClientException) {
			Timber.e(exception, "Error retrieving trailers for playback")
			Toast.makeText(
				requireContext(),
				getString(R.string.msg_video_playback_error),
				Toast.LENGTH_LONG
			).show()
		}
	}
}

fun FullDetailsFragment.getItem(id: UUID, callback: (item: BaseItemDto?) -> Unit) {
	val api by inject<ApiClient>()

	lifecycleScope.launch {
		val response = try {
			withContext(Dispatchers.IO) {
				// Prefer Items?ids=&Fields=… so MediaStreams/MediaSources are present
				// (userLibraryApi.getItem omits those optional fields, which made the
				// Subtitles button report "no subs" even when the web client showed them).
				api.itemsApi.getItems(
					ids = listOf(id),
					fields = ItemRepository.itemFields,
					limit = 1,
				).content.items.firstOrNull()
					?: api.userLibraryApi.getItem(itemId = id).content
			}
		} catch (err: ApiClientException) {
			Timber.w(err, "Failed to get item $id")
			null
		}

		callback(response)
	}
}

fun FullDetailsFragment.populatePreviousButton() {
	if (mBaseItem.type != BaseItemKind.EPISODE) return

	val api by inject<ApiClient>()

	lifecycleScope.launch {
		val siblings = withContext(Dispatchers.IO) {
			api.tvShowsApi.getEpisodes(
				seriesId = requireNotNull(mBaseItem.seriesId),
				adjacentTo = mBaseItem.id,
			).content
		}

		val currentIndex = siblings.items.indexOfFirst { it.id == mBaseItem.id }
		val previousItem = siblings.items.getOrNull(currentIndex - 1)?.id

		mPrevItemId = previousItem
		mPrevButton.isVisible = previousItem != null

		showMoreButtonIfNeeded()
	}
}

fun FullDetailsFragment.getNextUpEpisode(callback: (BaseItemDto?) -> Unit) {
	lifecycleScope.launch {
		val nextUpEpisode = getNextUpEpisode()
		callback(nextUpEpisode)
	}
}

suspend fun FullDetailsFragment.getNextUpEpisode(): BaseItemDto? {
	val api by inject<ApiClient>()

	try {
		val episodes = withContext(Dispatchers.IO) {
			api.tvShowsApi.getNextUp(
				seriesId = mBaseItem.seriesId ?: mBaseItem.id,
				fields = ItemRepository.itemFields,
				limit = 1,
			).content
		}
		return episodes.items.firstOrNull()
	} catch (err: ApiClientException) {
		Timber.w(err, "Failed to get next up items")
		return null
	}
}

fun FullDetailsFragment.resumePlayback(v: View) {
	if (mBaseItem.type != BaseItemKind.SERIES) {
		val pos = (mBaseItem.userData?.playbackPositionTicks?.ticks
			?: Duration.ZERO) - resumePreroll.milliseconds
		play(mBaseItem, pos.inWholeMilliseconds.toInt(), false)
		return
	}

	lifecycleScope.launch {
		val nextUpEpisode = getNextUpEpisode()
		if (nextUpEpisode == null) {
			Toast.makeText(
				requireContext(),
				getString(R.string.msg_video_playback_error),
				Toast.LENGTH_LONG
			).show()
		} else if (nextUpEpisode.userData?.playbackPositionTicks == 0L) {
			play(nextUpEpisode, 0, false)
		} else {
			showResumeMenu(v, nextUpEpisode)
		}
	}
}

fun FullDetailsFragment.showResumeMenu(
	view: View,
	nextUpEpisode: BaseItemDto
) = popupMenu(requireContext(), view) {
	val pos = (nextUpEpisode.userData?.playbackPositionTicks?.ticks
		?: Duration.ZERO) - resumePreroll.milliseconds
	item(
		getString(
			R.string.lbl_resume_from,
			TimeUtils.formatMillis(pos.inWholeMilliseconds)
		)
	) {
		play(nextUpEpisode, pos.inWholeMilliseconds.toInt(), false)
	}
	item(getString(R.string.lbl_from_beginning)) {
		play(nextUpEpisode, 0, false)
	}
}.showIfNotEmpty()

fun FullDetailsFragment.getLiveTvSeriesTimer(
	id: String,
	callback: (timer: SeriesTimerInfoDto) -> Unit,
) {
	val api by inject<ApiClient>()

	lifecycleScope.launch {
		runCatching {
			withContext(Dispatchers.IO) {
				api.liveTvApi.getSeriesTimer(id).content
			}
		}.onSuccess { timer ->
			callback(timer)
		}
	}
}

fun FullDetailsFragment.getLiveTvProgram(
	id: UUID,
	callback: (program: BaseItemDto) -> Unit,
) {
	val api by inject<ApiClient>()

	lifecycleScope.launch {
		runCatching {
			withContext(Dispatchers.IO) {
				api.liveTvApi.getProgram(id.toString()).content
			}
		}.onSuccess { program ->
			callback(program)
		}
	}
}

fun FullDetailsFragment.createLiveTvSeriesTimer(
	seriesTimer: SeriesTimerInfoDto,
	callback: () -> Unit,
) {
	val api by inject<ApiClient>()

	lifecycleScope.launch {
		runCatching {
			withContext(Dispatchers.IO) {
				api.liveTvApi.createSeriesTimer(seriesTimer)
			}
		}.onSuccess {
			callback()
		}
	}
}

fun FullDetailsFragment.getLiveTvDefaultTimer(
	id: UUID,
	callback: (seriesTimer: SeriesTimerInfoDto) -> Unit,
) {
	val api by inject<ApiClient>()

	lifecycleScope.launch {
		runCatching {
			withContext(Dispatchers.IO) {
				api.liveTvApi.getDefaultTimer(id.toString()).content
			}
		}.onSuccess { seriesTimer ->
			callback(seriesTimer)
		}
	}
}

fun FullDetailsFragment.cancelLiveTvSeriesTimer(
	timerId: String,
	callback: () -> Unit,
) {
	val api by inject<ApiClient>()

	lifecycleScope.launch {
		runCatching {
			withContext(Dispatchers.IO) {
				api.liveTvApi.cancelTimer(timerId)
			}
		}.onSuccess {
			callback()
		}
	}
}

fun FullDetailsFragment.getLiveTvChannel(
	id: UUID,
	callback: (channel: BaseItemDto) -> Unit,
) {
	val api by inject<ApiClient>()

	lifecycleScope.launch {
		runCatching {
			withContext(Dispatchers.IO) {
				api.liveTvApi.getChannel(id).content
			}
		}.onSuccess { channel ->
			callback(channel)
		}
	}
}

fun FullDetailsFragment.openMediocracyDownload() {
	val navigationRepository by inject<NavigationRepository>()
	val name = mBaseItem?.seriesName ?: mBaseItem?.name
	navigationRepository.navigate(Destinations.mediocracyDownload(name))
}

fun FullDetailsFragment.showTranscodeMenu() {
	val item = mBaseItem ?: return
	val ctx = context ?: return
	val api by inject<org.jellyfin.androidtv.integration.mediocracy.MediocracyApi>()
	val itemId = item.id.toString().replace("-", "")
	val title = item.name ?: "Media"
	Toast.makeText(ctx, "Probing media compatibility…", Toast.LENGTH_SHORT).show()
	lifecycleScope.launch {
		val resp = api.transcodeProbe(itemId)
		val c = context ?: return@launch
		if (resp == null) {
			Toast.makeText(c, "Could not probe media file", Toast.LENGTH_LONG).show()
			return@launch
		}
		val p = resp.probe
		val presets = p.presets.ifEmpty {
			listOf(
				org.jellyfin.androidtv.integration.mediocracy.TranscodePreset("compat", "Compatible 1080p (H.264 / AAC MP4)", 1080, "1080p H264"),
				org.jellyfin.androidtv.integration.mediocracy.TranscodePreset("720p", "720p (H.264 / AAC MP4)", 720, "720p H264"),
				org.jellyfin.androidtv.integration.mediocracy.TranscodePreset("480p", "480p (H.264 / AAC MP4)", 480, "480p H264"),
			)
		}
		val labels = presets.map {
			it.label + if (it.id == p.recommendedPreset) " (Recommended)" else ""
		}.toTypedArray()
		val header = if (p.compatible) "Already compatible (${p.videoCodec.uppercase()} ${p.height}p)" else p.reason
		android.app.AlertDialog.Builder(c)
			.setTitle("Transcode version — $header")
			.setItems(labels) { _, which ->
				val chosen = presets[which]
				lifecycleScope.launch {
					val ok = api.transcodeStart(itemId, chosen.id, title)
					val c2 = context ?: return@launch
					Toast.makeText(
						c2,
						if (ok) "Transcode queued (${chosen.label}) — check Download → Jobs" else "Failed to start transcode",
						Toast.LENGTH_LONG,
					).show()
				}
			}
			.setNegativeButton(android.R.string.cancel, null)
			.show()
	}
}

private fun BaseItemDto.subtitleStreams(): List<MediaStream> {
	val fromItem = mediaStreams.orEmpty().filter { it.type == MediaStreamType.SUBTITLE }
	if (fromItem.isNotEmpty()) return fromItem
	return mediaSources.orEmpty()
		.flatMap { it.mediaStreams.orEmpty() }
		.filter { it.type == MediaStreamType.SUBTITLE }
		.distinctBy { it.index }
}

fun FullDetailsFragment.showSubtitleOffsetMenu(view: View) {
	val controller by inject<org.jellyfin.androidtv.integration.mediocracy.SubtitleOffsetController>()
	val userRepository by inject<org.jellyfin.androidtv.auth.repository.UserRepository>()
	val api by inject<ApiClient>()
	val item = mBaseItem ?: return
	val existing = item.subtitleStreams()
	if (existing.isNotEmpty()) {
		controller.bindItem(item)
		showSubtitleStreamPicker(view, controller, userRepository, existing)
		return
	}
	// Remote .strm titles often have empty Item.MediaStreams; PlaybackInfo probes the
	// real file and returns embedded/external tracks (same source the web player uses).
	Toast.makeText(requireContext(), R.string.loading, Toast.LENGTH_SHORT).show()
	lifecycleScope.launch {
		val streams = withContext(Dispatchers.IO) {
			runCatching {
				val refreshed = api.itemsApi.getItems(
					ids = listOf(item.id),
					fields = ItemRepository.itemFields,
					limit = 1,
				).content.items.firstOrNull()
				val fromItem = refreshed?.subtitleStreams().orEmpty()
				if (fromItem.isNotEmpty()) {
					withContext(Dispatchers.Main) {
						mBaseItem = refreshed
						controller.bindItem(refreshed)
					}
					return@runCatching fromItem
				}
				val playback = api.mediaInfoApi.getPostedPlaybackInfo(
					itemId = item.id,
					data = PlaybackInfoDto(
						enableDirectPlay = true,
						enableDirectStream = true,
						enableTranscoding = true,
						allowVideoStreamCopy = true,
						allowAudioStreamCopy = true,
					),
				).content
				playback.mediaSources
					.flatMap { it.mediaStreams.orEmpty() }
					.filter { it.type == MediaStreamType.SUBTITLE }
					.distinctBy { it.index }
			}.onFailure { Timber.w(it, "Failed to resolve subtitle streams for %s", item.id) }
				.getOrDefault(emptyList())
		}
		controller.bindItem(mBaseItem ?: item)
		if (streams.isEmpty()) {
			Toast.makeText(requireContext(), R.string.msg_no_subtitles, Toast.LENGTH_SHORT).show()
			return@launch
		}
		showSubtitleStreamPicker(view, controller, userRepository, streams)
	}
}

private fun FullDetailsFragment.showSubtitleStreamPicker(
	view: View,
	controller: org.jellyfin.androidtv.integration.mediocracy.SubtitleOffsetController,
	userRepository: org.jellyfin.androidtv.auth.repository.UserRepository,
	streams: List<MediaStream>,
) {
	popupMenu(requireContext(), view) {
		streams.forEach { stream ->
			val label = stream.subtitleLabel()
			item(label) {
				controller.selectStream(stream)
				showSubtitleOffsetActions(controller, userRepository, stream)
			}
		}
	}.show()
}

private fun FullDetailsFragment.showSubtitleOffsetActions(
	controller: org.jellyfin.androidtv.integration.mediocracy.SubtitleOffsetController,
	userRepository: org.jellyfin.androidtv.auth.repository.UserRepository,
	stream: org.jellyfin.sdk.model.api.MediaStream,
) {
	controller.selectStream(stream)
	val ctx = requireContext()
	val density = resources.displayMetrics.density
	val pad = (16 * density).toInt()
	val gap = (8 * density).toInt()

	val valueInput = EditText(ctx).apply {
		inputType = InputType.TYPE_CLASS_NUMBER or
			InputType.TYPE_NUMBER_FLAG_SIGNED or
			InputType.TYPE_NUMBER_FLAG_DECIMAL
		imeOptions = EditorInfo.IME_ACTION_DONE
		textSize = 28f
		gravity = Gravity.CENTER
		setPadding(pad, pad, pad, pad)
		hint = "-15.6"
		setSelectAllOnFocus(true)
	}
	fun refreshValue() {
		valueInput.setText("%+.1f".format(controller.seconds.value))
		valueInput.setSelection(valueInput.text.length)
	}
	fun applyTypedValue() {
		val parsed = parseSubtitleOffsetSeconds(valueInput.text?.toString())
		if (parsed != null) {
			controller.setSeconds(parsed, persist = true)
			refreshValue()
		} else {
			refreshValue()
			Toast.makeText(ctx, R.string.msg_subtitle_offset_invalid, Toast.LENGTH_SHORT).show()
		}
	}
	refreshValue()
	valueInput.setOnEditorActionListener { _, actionId, _ ->
		if (actionId == EditorInfo.IME_ACTION_DONE) {
			applyTypedValue()
			true
		} else {
			false
		}
	}
	valueInput.setOnFocusChangeListener { _, hasFocus ->
		if (!hasFocus) applyTypedValue()
	}

	fun nudgeButton(label: String, delta: Double) = Button(ctx).apply {
		text = label
		setOnClickListener {
			controller.nudge(delta)
			refreshValue()
		}
	}

	fun nudgeRow(vararg steps: Pair<String, Double>) = LinearLayout(ctx).apply {
		orientation = LinearLayout.HORIZONTAL
		gravity = Gravity.CENTER
		steps.forEach { (label, delta) -> addView(nudgeButton(label, delta)) }
	}

	// Fine + coarse steps so ±15.6 is reachable without hundreds of clicks (matches web ±999).
	val fineNudges = nudgeRow("−0.5" to -0.5, "−0.1" to -0.1, "+0.1" to 0.1, "+0.5" to 0.5)
	val coarseNudges = nudgeRow("−10" to -10.0, "−1" to -1.0, "+1" to 1.0, "+10" to 10.0)

	val reset = Button(ctx).apply {
		text = getString(R.string.lbl_subtitle_offset_reset)
		setOnClickListener {
			controller.clearOffset()
			refreshValue()
		}
	}
	val delete = Button(ctx).apply {
		text = getString(R.string.lbl_delete_subtitle)
		setOnClickListener {
			val uid = userRepository.currentUser.value?.id?.toString().orEmpty()
			controller.deleteExternalSubtitle(uid) { ok ->
				Toast.makeText(
					ctx,
					if (ok) R.string.msg_subtitle_deleted else R.string.msg_subtitle_delete_failed,
					Toast.LENGTH_LONG
				).show()
			}
		}
	}

	val hint = TextView(ctx).apply {
		text = getString(R.string.lbl_subtitle_offset_hint)
		gravity = Gravity.CENTER
		textSize = 12f
		setPadding(pad / 2, 0, pad / 2, gap)
	}

	val root = LinearLayout(ctx).apply {
		orientation = LinearLayout.VERTICAL
		setPadding(pad, gap, pad, gap)
		addView(valueInput)
		addView(hint)
		addView(fineNudges)
		addView(coarseNudges)
		addView(reset)
		addView(delete)
	}

	android.app.AlertDialog.Builder(ctx)
		.setTitle(stream.subtitleLabel())
		.setView(root)
		.setPositiveButton(android.R.string.ok) { _, _ -> applyTypedValue() }
		.show()
}
