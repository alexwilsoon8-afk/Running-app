package com.dashdeck.launcher

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView

/**
 * Shows and controls whatever is playing: Spotify, YouTube Music, the radio
 * app, anything that uses Android's standard media controls.
 */
class MediaPanel(private val root: View, private val accent: Int) {
    private val context = root.context
    private val art: ImageView = root.findViewById(R.id.mediaArt)
    private val title: TextView = root.findViewById(R.id.mediaTitle)
    private val artist: TextView = root.findViewById(R.id.mediaArtist)
    private val source: TextView = root.findViewById(R.id.mediaSource)
    private val hint: TextView = root.findViewById(R.id.mediaHint)
    private val play: ImageButton = root.findViewById(R.id.mediaPlay)
    private val prev: ImageButton = root.findViewById(R.id.mediaPrev)
    private val next: ImageButton = root.findViewById(R.id.mediaNext)

    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var controller: MediaController? = null

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { pick(it) }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = render()
        override fun onPlaybackStateChanged(state: PlaybackState?) = render()
        override fun onSessionDestroyed() = refresh()
    }

    init {
        source.setTextColor(accent)
        play.backgroundTintList = ColorStateList.valueOf(accent)
        play.setOnClickListener { togglePlay() }
        prev.setOnClickListener { controller?.transportControls?.skipToPrevious() }
        next.setOnClickListener { controller?.transportControls?.skipToNext() }
        art.setOnClickListener { Launch.app(context, controller?.packageName ?: Prefs.SPOTIFY) }
        hint.setOnClickListener {
            Launch.settings(context, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        }
    }

    fun start() {
        try {
            sessions.addOnActiveSessionsChangedListener(sessionsListener, MediaListenerService.component(context), main)
            hint.visibility = View.GONE
            refresh()
        } catch (e: SecurityException) {
            // Song info not allowed yet.
            controller = null
            hint.visibility = View.VISIBLE
            render()
        }
    }

    fun stop() {
        try { sessions.removeOnActiveSessionsChangedListener(sessionsListener) } catch (_: Exception) { }
        controller?.unregisterCallback(callback)
        controller = null
    }

    private fun refresh() {
        try {
            pick(sessions.getActiveSessions(MediaListenerService.component(context)))
        } catch (_: SecurityException) {
            pick(null)
        }
    }

    private fun pick(list: List<MediaController>?) {
        val best = list?.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: list?.firstOrNull()
        if (best?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(callback)
            controller = best
            best?.registerCallback(callback, main)
        }
        render()
    }

    private fun togglePlay() {
        val c = controller
        if (c == null) {
            // Nothing playing yet: open Spotify (or whatever music app is installed).
            Launch.app(context, Prefs.SPOTIFY)
            return
        }
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause()
        else c.transportControls.play()
    }

    private fun render() {
        val c = controller
        val meta = c?.metadata
        if (c == null || meta == null) {
            title.text = "Nothing playing"
            artist.text = "Press play to open Spotify"
            source.text = "Music"
            showPlaceholderArt()
            play.setImageResource(R.drawable.ic_play)
            return
        }
        title.text = meta.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: ""
        artist.text = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: ""
        source.text = appName(c.packageName)
        val bitmap: Bitmap? = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        if (bitmap != null) {
            art.imageTintList = null
            art.setPadding(0, 0, 0, 0)
            art.setImageBitmap(bitmap)
        } else {
            showPlaceholderArt()
        }
        val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
        play.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
    }

    /** Music note, kept small so it doesn't fill the whole card. */
    private fun showPlaceholderArt() {
        val pad = (40 * context.resources.displayMetrics.density).toInt()
        art.setPadding(pad, pad, pad, pad)
        art.setImageResource(R.drawable.ic_music)
        art.imageTintList = ColorStateList.valueOf(0x33FFFFFF)
    }

    private fun appName(pkg: String): String = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) {
        "Music"
    }
}
