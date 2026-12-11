package com.dashdeck.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

/**
 * Draws the home screen at the head unit's 1280x720 with sample data, so it
 * can be looked at before installing. Only runs when DASHDECK_PREVIEWS is set
 * to an output folder.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PreviewScreenshots {

    private val outDir = System.getenv("DASHDECK_PREVIEWS")

    @Test
    @Config(qualifiers = "w1280dp-h720dp-land-mdpi")
    fun homeMdpi() = shoot("home-160dpi", sample = true)

    @Test
    @Config(qualifiers = "w853dp-h480dp-land-hdpi")
    fun homeHdpi() = shoot("home-240dpi", sample = true)

    @Test
    @Config(qualifiers = "w1280dp-h720dp-land-mdpi")
    fun firstLaunch() = shoot("home-first-launch", sample = false)

    @Test
    @Config(qualifiers = "w1280dp-h720dp-land-mdpi")
    fun settings() {
        assumeTrue(outDir != null)
        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        save(activity.window.decorView, "settings")
    }

    private fun shoot(name: String, sample: Boolean) {
        assumeTrue(outDir != null)
        val context = ApplicationProvider.getApplicationContext<Context>()
        if (sample) {
            fakeApp(context, Prefs.WAZE, "Waze")
            fakeApp(context, Prefs.SPOTIFY, "Spotify")
            Prefs(context).obdEnabled = true
            Prefs(context).obdAddress = "00:11:22:33:44:55"
            fakeSong(context)
        }
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        if (sample) {
            ObdClient.stop()
            Bus.car.post(CarData("Connected to OBDLink LX", true, 62, 2150, 91, 18, 14.2))
            Bus.nav.post(NavInfo(Prefs.WAZE, "Turn right onto Pacific Hwy", "400 m · arrive 5:42 pm"))
        }
        shadowOf(Looper.getMainLooper()).idle()
        save(controller.get().window.decorView, name)
    }

    private fun fakeApp(context: Context, pkg: String, label: String) {
        val pm = shadowOf(context.packageManager)
        val app = ApplicationInfo().apply { packageName = pkg; name = label; nonLocalizedLabel = label }
        pm.installPackage(PackageInfo().apply { packageName = pkg; applicationInfo = app })
        val activity = ActivityInfo().apply {
            packageName = pkg; name = "$pkg.Main"; applicationInfo = app; nonLocalizedLabel = label
        }
        pm.addActivityIfNotPresent(ComponentName(pkg, "$pkg.Main"))
        pm.addResolveInfoForIntent(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg),
            ResolveInfo().apply { activityInfo = activity; nonLocalizedLabel = label },
        )
    }

    private fun fakeSong(context: Context) {
        val art = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
        Canvas(art).drawPaint(Paint().apply {
            shader = LinearGradient(0f, 0f, 400f, 400f, Color.parseColor("#FF4E8A"), Color.parseColor("#3A2BFF"), Shader.TileMode.CLAMP)
        })
        val session = MediaSession(context, "preview")
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "Sample Song Title")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "Sample Artist")
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art)
                .build()
        )
        session.setPlaybackState(
            PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1f).build()
        )
        session.isActive = true
        val msm = context.getSystemService(MediaSessionManager::class.java)
        shadowOf(msm).addController(session.controller)
    }

    private fun save(view: android.view.View, name: String) {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(outDir!!).mkdirs()
        FileOutputStream(File(outDir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
