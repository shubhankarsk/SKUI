package com.example.glasslauncher

import android.os.SystemClock
import androidx.compose.ui.layout.onSizeChanged
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.launch

/** Puts SKUI's lock screen in front of Samsung's each time the screen goes off. */
object LockScreen {
    /** Android only lets an app do this while the screen is off if it may appear over others. */
    fun allowed(context: Context): Boolean = EdgeService.running != null || Settings.canDrawOverlays(context)

    fun show(context: Context) {
        if (!LauncherState.prefs.lockScreen || !allowed(context)) return
        // Holding the phone to the ear during a call also turns the screen off.
        if (context.getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL) return
        shownAt = SystemClock.uptimeMillis()
        open(EdgeService.running ?: context)
    }

    private var shownAt = 0L

    /** Some phones drop a screen started while the display is off, so this tries again as it lights up. */
    fun showAgain(context: Context) {
        val guard = context.getSystemService(KeyguardManager::class.java)
        if (!guard.isKeyguardLocked || SystemClock.uptimeMillis() - shownAt < 700L) return
        if (!LauncherState.prefs.lockScreen || !allowed(context) || visible) return
        if (context.getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL) return
        (EdgeService.running ?: context).open(
            Intent(context, LockScreenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION).putExtra(LATE, "yes")
        )
    }

    internal var visible = false
    internal const val LATE = "late"

    fun open(context: Context) = context.open(
        Intent(context, LockScreenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
    )
}

/**
 * An iOS-style lock screen drawn over the phone's own. Samsung's lock stays on underneath: swiping up
 * asks Android to unlock, and Android checks the fingerprint, face or PIN itself.
 */
class LockScreenActivity : ComponentActivity() {

    private var wakes by mutableIntStateOf(0)

    private val unlocked = object : BroadcastReceiver() {
        // A fingerprint can unlock the phone without a swipe.
        override fun onReceive(context: Context, intent: Intent) {
            if (getSystemService(KeyguardManager::class.java).isDeviceSecure) leave()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LauncherState.init(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
        enableEdgeToEdge()
        registerReceiver(unlocked, IntentFilter(Intent.ACTION_USER_PRESENT))
        setContent {
            // Back must never open the phone.
            BackHandler { }
            LockFace(
                wakes = wakes,
                onUnlock = { then, cancelled -> unlock(then, cancelled) },
                onCamera = {
                    val secure = getSystemService(KeyguardManager::class.java).isKeyguardLocked
                    open(Intent(if (secure) MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        wakes++
    }

    override fun onPause() {
        super.onPause()
        Front.set(this, false)
    }

    override fun onStop() {
        super.onStop()
        LockScreen.visible = false
    }

    override fun onResume() {
        super.onResume()
        // A fingerprint may have opened the phone while a late start was on its way.
        val guard = getSystemService(KeyguardManager::class.java)
        if (intent?.getStringExtra(LockScreen.LATE) != null && !guard.isKeyguardLocked) return leave()
        LockScreen.visible = true
        Front.set(this, true)
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.isAppearanceLightStatusBars = false
        bars.hide(WindowInsetsCompat.Type.statusBars())
    }

    override fun onDestroy() {
        LockScreen.visible = false
        Front.set(this, false)
        unregisterReceiver(unlocked)
        super.onDestroy()
    }

    private fun leave() {
        if (isFinishing) return
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, android.R.anim.fade_out)
    }

    /** Runs [then] and goes away once Android has unlocked the phone, or calls [cancelled]. */
    private fun unlock(then: () -> Unit, cancelled: () -> Unit) {
        val guard = getSystemService(KeyguardManager::class.java)
        if (!guard.isKeyguardLocked) {
            then()
            leave()
            return
        }
        guard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() {
                then()
                leave()
            }

            override fun onDismissCancelled() = cancelled()
            override fun onDismissError() = cancelled()
        })
    }
}

@Composable
private fun LockFace(wakes: Int, onUnlock: (() -> Unit, () -> Unit) -> Unit, onCamera: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val torch = rememberTorch()
    val topInset = rememberTopInset()
    // How far the screen has been lifted, as a share of its height.
    val lift = remember { Animatable(0f) }
    var asking by remember { mutableStateOf(false) }
    var tall by remember { mutableFloatStateOf(1f) }
    val settle = spring<Float>(dampingRatio = 0.85f, stiffness = 320f)

    fun ask(then: () -> Unit) {
        if (asking) return
        asking = true
        onUnlock(then) {
            asking = false
            scope.launch { lift.animateTo(0f, settle) }
        }
    }
    LaunchedEffect(wakes) {
        asking = false
        lift.snapTo(0f)
        list.scrollToItem(0)
    }

    Box(
        Modifier
            .fillMaxSize()
            .liftable(
                canLift = { !list.canScrollForward },
                onStart = { },
                onLift = { dy -> scope.launch { lift.snapTo((-dy / tall).coerceIn(0f, 1f)) } },
                onRelease = { speed ->
                    if (lift.value - speed / tall * 0.2f > 0.16f) {
                        ask { }
                    } else {
                        scope.launch { lift.animateTo(0f, settle, -speed / tall) }
                    }
                }
            )
            .onSizeChanged { tall = it.height.toFloat().coerceAtLeast(1f) }
    ) {
        LauncherState.wallpaper?.let {
            Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.14f)))
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                translationY = -lift.value * size.height * 0.7f
                alpha = (1f - 1.6f * lift.value).coerceIn(0f, 1f)
            }
        ) {
            NoticeBoard(
                topInset = topInset, bottomInset = 170.dp, locked = true, active = true, state = list,
                onOpen = { notice -> ask { PhoneFeed.open(context, notice) } }, onAction = { ask(it) }
            )
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 46.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    CornerButton(Icons.Rounded.FlashlightOn, "Flashlight", torch.on) { torch.toggle() }
                    CornerButton(Icons.Rounded.PhotoCamera, "Camera", false, onCamera)
                }
                Text(
                    "Swipe up to open", color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp,
                    modifier = Modifier.padding(top = 14.dp)
                )
            }
        }
        IosStatusBar(topInset, onNotifications = { }, onControls = { }, showTime = false)
        if (LauncherState.prefs.showIsland) {
            DynamicIsland(Modifier.align(Alignment.TopCenter).padding(top = ((topInset - 34.dp) / 2).coerceAtLeast(2.dp)), locked = true)
        }
    }
}

@Composable
private fun CornerButton(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    GlassCard(27, Modifier.size(54.dp), Alignment.Center) {
        Box(
            Modifier.fillMaxSize().background(if (on) Color.White else Color.Black.copy(alpha = 0.18f)).clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) { Icon(icon, label, Modifier.size(25.dp), if (on) Color.Black else Color.White) }
    }
}
