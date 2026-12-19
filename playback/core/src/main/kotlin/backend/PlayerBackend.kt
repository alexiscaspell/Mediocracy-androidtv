package org.jellyfin.playback.core.backend

import org.jellyfin.playback.core.mediastream.MediaStream
import org.jellyfin.playback.core.model.PositionInfo
import org.jellyfin.playback.core.queue.QueueEntry
import org.jellyfin.playback.core.support.PlaySupportReport
import org.jellyfin.playback.core.timedevent.TimedEvent
import org.jellyfin.playback.core.ui.PlayerSubtitleView
import org.jellyfin.playback.core.ui.PlayerSurfaceView
import kotlin.time.Duration

/**
 * Implementation for a media player backend. A backend is unaware of queues and can only play or
 * preload items.
 */
interface PlayerBackend {
	// Testing
	fun supportsStream(stream: MediaStream): PlaySupportReport

	// UI
	fun setSurfaceView(surfaceView: PlayerSurfaceView?)
	fun setSubtitleView(surfaceView: PlayerSubtitleView?)

	// Data retrieval

	fun setListener(eventListener: PlayerBackendEventListener?)
	fun getPositionInfo(): PositionInfo

	// Mutation

	fun prepareItem(item: QueueEntry)
	fun playItem(item: QueueEntry)

	fun play()
	fun pause()
	fun stop()

	fun seekTo(position: Duration)
	fun setScrubbing(scrubbing: Boolean)

	fun setSpeed(speed: Float)

	fun setTimedEvents(timedEvents: List<TimedEvent>)

	/**
	 * Shift subtitle timing (Jellyfin convention): a cue shows at its time minus [offset],
	 * so positive values show subtitles earlier and negative values later.
	 */
	fun setSubtitleOffset(offset: Duration) {}

	/** Enable or disable text (subtitle) tracks. */
	fun setSubtitleEnabled(enabled: Boolean) {}

	/**
	 * Prefer a subtitle track by ISO language and/or display label.
	 * Pass [enabled]=false to turn subtitles off.
	 */
	fun selectSubtitleTrack(language: String?, label: String?, enabled: Boolean) {}

	/**
	 * Add an external subtitle file (e.g. gateway sidecar URL) to the current item and select it.
	 * Used after mid-playback attach when PlaybackInfo was not re-resolved yet.
	 */
	fun addExternalSubtitle(
		url: String,
		language: String?,
		label: String?,
		mimeType: String = "application/x-subrip",
	) {}

	/** Prefer an audio track by ISO language and/or display label. */
	fun selectAudioTrack(language: String?, label: String?) {}
}

