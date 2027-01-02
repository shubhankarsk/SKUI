package com.example.glasslauncher

import android.app.KeyguardManager
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import androidx.annotation.RequiresApi
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.AndroidUiDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * The wallpaper of the phone with Home already on it. When an app is left, the phone shows its wallpaper from the first movement of the finger on, and lets Home
 * through only up to half a second later. With an ordinary wallpaper Home is bare for that long. With this one everything is in its place from the beginning, as
 * on an iPhone.
 *
 * It is a still picture. It is drawn anew when Home has changed and never in between, takes no touches, and shows nothing but the photo on a locked phone and in
 * the hands of another launcher. Its owner chooses it once, in Android's own dialog.
 */
class HomeWallpaper : WallpaperService() {
    override fun onCreate() {
        super.onCreate()
        LauncherState.init(this)
    }

    override fun onCreateEngine(): Engine = Paper()

    private inner class Paper : Engine() {
        private val scope = CoroutineScope(SupervisorJob() + AndroidUiDispatcher.Main)
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private var there = false
        private var dark = false

        private val later = Handler(Looper.getMainLooper())
        private val redraw = Runnable { draw() }
        /** What was drawn last. As long as it is the same there is nothing to do, and Android asks often, also in the middle of a movement. */
        private var drawn: List<Any?>? = null

        private val screen = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                // What lies on Home is nobody's business before the phone is unlocked.
                dark = intent.action == Intent.ACTION_SCREEN_OFF
                later.removeCallbacks(redraw)
                // Just after the phone was opened Home lies over this, and every moment is needed for its icons.
                if (dark) draw() else later.postDelayed(redraw, 1200L)
            }
        }

        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder)
            setTouchEventsEnabled(false)
            val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_USER_PRESENT) }
            // Only the system itself may send these two.
            registerReceiver(screen, filter)
            scope.launch {
                snapshotFlow { listOf(HomePicture.shot, HomePicture.empty, LauncherState.wallpaper, LauncherState.frosted, LauncherState.backdrop, LauncherState.prefs.wallpaperDim, LauncherState.prefs.wallpaperBlur) }.collect { draw() }
            }
            scope.launch {
                snapshotFlow { LauncherState.wallpaper }.collect { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) notifyColorsChanged() }
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            there = true
            drawn = null
            draw()
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) {
            there = true
            drawn = null
            draw()
        }

        override fun onVisibilityChanged(visible: Boolean) {
            if (visible) draw()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            there = false
            drawn = null
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            scope.cancel()
            later.removeCallbacks(redraw)
            runCatching { unregisterReceiver(screen) }
            super.onDestroy()
        }

        @RequiresApi(Build.VERSION_CODES.O_MR1)
        override fun onComputeColors(): WallpaperColors? = photo()?.let { runCatching { WallpaperColors.fromBitmap(readable(it)) }.getOrNull() }

        private fun photo(): Bitmap? = (if (LauncherState.prefs.wallpaperBlur) LauncherState.frosted else null) ?: LauncherState.wallpaper?.asAndroidBitmap()

        /** The colours are counted on a small copy that lies in ordinary memory. */
        private fun readable(photo: Bitmap): Bitmap {
            val plain = if (photo.config == Bitmap.Config.HARDWARE) photo.copy(Bitmap.Config.ARGB_8888, false) else photo
            return Bitmap.createScaledBitmap(plain, 64, 128, true)
        }

        private fun draw() {
            if (!there) return
            val shows = listOf(photo(), LauncherState.backdrop, LauncherState.prefs.wallpaperDim, shotToShow(), HomePicture.empty)
            if (shows == drawn) return
            val holder = surfaceHolder
            val canvas = runCatching { holder.surface.lockHardwareCanvas() }.getOrNull() ?: return
            try {
                lay(canvas)
                drawn = shows
            } finally {
                runCatching { holder.surface.unlockCanvasAndPost(canvas) }
            }
        }

        private fun shotToShow() =
            if (dark || getSystemService(KeyguardManager::class.java).isKeyguardLocked || !isDefaultHome()) null else HomePicture.shot?.takeIf { it.fits }

        private fun lay(canvas: Canvas) {
            val wide = canvas.width.toFloat()
            val high = canvas.height.toFloat()
            canvas.drawColor(0xFF000000.toInt())
            val photo = photo()?.takeUnless { it.isRecycled }
            if (photo != null) canvas.drawBitmap(photo, null, covering(photo.width, photo.height, wide, high), paint)
            val dim = LauncherState.prefs.wallpaperDim.coerceIn(0f, 0.9f)
            if (dim > 0f) canvas.drawColor((dim * 255f).toInt() shl 24)
            // An app may be left on its side, where Home does not stand.
            if (high < wide) return
            val shot = shotToShow() ?: return
            val icons = shot.icons.asAndroidBitmap().takeUnless { it.isRecycled } ?: return
            // As small as Home is when it is let through, so that it only has to come forward.
            val back = 1f - Motion.SINK * RECEDED
            canvas.save()
            canvas.scale(back, back, wide / 2f, high / 2f)
            // The app that is open comes back to its place by itself.
            HomePicture.empty?.let { empty ->
                val place = RectF(empty.left - 3f, empty.top - 3f, empty.right + 3f, empty.bottom + 3f)
                // In the Dock there is glass under it and not the bare photo, and in the middle of the glass that is the softened photo under a tint.
                val glass = LauncherState.backdrop?.takeUnless { it.isRecycled }
                if (glass != null && LauncherState.prefs.showDockGlass && shot.dock?.contains(empty.center) == true) {
                    canvas.save()
                    canvas.clipRect(place)
                    canvas.drawBitmap(glass, null, covering(glass.width, glass.height, wide, high), paint)
                    canvas.drawColor(GlassMix.base.copy(alpha = LauncherState.prefs.glassTint.coerceIn(0f, 1f)).toArgb())
                    canvas.restore()
                }
                canvas.clipOutRect(place)
            }
            canvas.drawBitmap(icons, null, RectF(0f, 0f, wide, high), paint)
            canvas.restore()
        }
    }

    companion object {
        /** How far back Home stands while an app is closing, in parts of [Motion.SINK]. */
        const val RECEDED = 0.68f

        /** Where a photo of that size lies on a screen that it covers. */
        internal fun covering(photoWide: Int, photoHigh: Int, wide: Float, high: Float): RectF {
            val scale = maxOf(wide / photoWide, high / photoHigh)
            val x = (wide - photoWide * scale) / 2f
            val y = (high - photoHigh * scale) / 2f
            return RectF(x, y, x + photoWide * scale, y + photoHigh * scale)
        }

        /** Whether the phone uses it now. */
        fun chosen(context: Context): Boolean = runCatching { WallpaperManager.getInstance(context).wallpaperInfo?.component == ComponentName(context, HomeWallpaper::class.java) }.getOrDefault(false)

        /** Android's own page for it, where its owner has the last word. */
        fun choose(context: Context) {
            val exact = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(context, HomeWallpaper::class.java))
            if (runCatching { context.startActivity(exact.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure) {
                runCatching { context.startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
    }
}
