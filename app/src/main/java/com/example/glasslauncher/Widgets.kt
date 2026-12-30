package com.example.glasslauncher

import android.app.ActivityOptions
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.UserManager
import android.util.DisplayMetrics
import android.util.SizeF
import android.view.ViewGroup
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.ceil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val HOST_ID = 2607

/** A widget that can be added. [info] is null for the card SKUI draws itself. */
class WidgetOffer(
    val key: String,
    val appName: String,
    val title: String,
    val words: String,
    val info: AppWidgetProviderInfo?,
    val sizes: List<Pair<Int, Int>>,
    /** Set for the widgets SKUI makes itself. */
    val own: OwnWidget? = null
) {
    /** What it is listed under: its app, or all of SKUI's own together. */
    val group: String get() = if (own == null) key else OWN_WIDGET
}

/** Android's side of widgets: other apps draw them, and this keeps them alive on the Home Screen. */
object Widgets {
    private lateinit var host: AppWidgetHost
    private lateinit var manager: AppWidgetManager
    private val views = HashMap<Int, AppWidgetHostView>()

    /** Goes up when an app that offers widgets is installed, updated or removed. */
    var changes by mutableIntStateOf(0)
        private set

    fun init(context: Context) {
        if (::host.isInitialized) return
        val app = context.applicationContext
        manager = AppWidgetManager.getInstance(app)
        host = object : AppWidgetHost(app, HOST_ID) {
            override fun onProvidersChanged() {
                changes++
            }
        }
    }

    fun listen(on: Boolean) {
        runCatching { if (on) host.startListening() else host.stopListening() }
    }

    fun info(id: Int): AppWidgetProviderInfo? = runCatching { manager.getAppWidgetInfo(id) }.getOrNull()

    fun allocate(): Int = host.allocateAppWidgetId()

    fun bind(id: Int, info: AppWidgetProviderInfo): Boolean =
        runCatching { manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null) }.getOrDefault(false)

    fun delete(id: Int) {
        views.remove(id)
        runCatching { host.deleteAppWidgetId(id) }
    }

    /** Frees numbers left over from widgets that were never finished being added. */
    fun keepOnly(ids: Set<Int>) {
        runCatching { host.appWidgetIds.filter { it !in ids }.forEach { delete(it) } }
    }

    /** Opens the widget's own settings. The result comes back to [activity] under [request]. */
    fun configure(activity: android.app.Activity, id: Int, request: Int) {
        val options = ActivityOptions.makeBasic()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        }
        host.startAppWidgetConfigureActivityForResult(activity, id, 0, request, options.toBundle())
    }

    /** One view per widget, kept between page swipes so that coming back to a page costs nothing. */
    fun view(context: Context, id: Int, info: AppWidgetProviderInfo): AppWidgetHostView {
        val view = views.getOrPut(id) {
            host.createView(context, id, info).apply { setPadding(0, 0, 0, 0) }
        }
        (view.parent as? ViewGroup)?.removeView(view)
        return view
    }

    /** The views belong to one activity, so they go when it does. */
    fun forgetViews() = views.clear()

    fun canEdit(id: Int): Boolean {
        val info = info(id) ?: return false
        return info.configure != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0
    }

    /** From Android 12 a widget can say that its settings are optional. */
    fun needsSetup(info: AppWidgetProviderInfo): Boolean {
        if (info.configure == null) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val skippable = AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL or
            AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE
        return info.widgetFeatures and skippable != skippable
    }

    fun sizes(context: Context, info: AppWidgetProviderInfo): List<Pair<Int, Int>> {
        val screen = context.resources.displayMetrics
        val cellWidth = (screen.widthPixels - 28 * screen.density) / GRID_COLUMNS
        val cellHeight = (screen.heightPixels - 290 * screen.density) / GRID_ROWS
        // Each widget sits a little inside its cells, above its name.
        fun across(pixels: Int) = ceil((pixels + 18 * screen.density) / cellWidth).toInt()
        fun down(pixels: Int) = ceil((pixels + 34 * screen.density) / cellHeight).toInt()
        val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val own = if (modern && info.targetCellWidth > 0 && info.targetCellHeight > 0) {
            info.targetCellWidth to info.targetCellHeight
        } else {
            across(info.minWidth) to down(info.minHeight)
        }
        val wide = info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0
        val tall = info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0
        val least = across(if (info.minResizeWidth > 0) info.minResizeWidth else info.minWidth) to
            down(if (info.minResizeHeight > 0) info.minResizeHeight else info.minHeight)
        val most = if (!modern) 0 to 0 else {
            (if (info.maxResizeWidth > 0) maxOf(own.first, across(info.maxResizeWidth)) else 0) to
                (if (info.maxResizeHeight > 0) maxOf(own.second, down(info.maxResizeHeight)) else 0)
        }
        return widgetSizes(own, least, most, wide, tall)
    }

    /** Everything that can be added, in every profile. Slow, so it runs in the background. */
    fun offers(context: Context, apps: List<InstalledApp>): List<WidgetOffer> {
        val cards = apps.map {
            WidgetOffer(
                it.key, it.label, "Latest and Shortcuts", "Its newest notification and quick actions. Made by SKUI.",
                null, listOf(2 to 2, 4 to 2)
            )
        }
        val users = context.getSystemService(UserManager::class.java)
        val profiles = runCatching { context.getSystemService(LauncherApps::class.java).profiles }
            .getOrDefault(listOf(Process.myUserHandle()))
        val real = profiles.flatMap { user ->
            val own = user == Process.myUserHandle()
            val mark = if (own) "" else "#${users.getSerialNumberForUser(user)}"
            runCatching { manager.getInstalledProvidersForProfile(user) }.getOrDefault(emptyList())
                .filter { info ->
                    val hidden = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                        info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER != 0
                    !hidden && info.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0
                }
                .mapNotNull { info ->
                    runCatching {
                        val name = info.provider.packageName
                        val app = apps.firstOrNull { it.packageName == name && ownerOf(it.key) == name + mark }
                        val manager = context.packageManager
                        WidgetOffer(
                            app?.key ?: "$name/$mark",
                            app?.label ?: manager.getApplicationLabel(manager.getApplicationInfo(name, 0)).toString(),
                            info.loadLabel(manager).orEmpty(),
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) info.loadDescription(context)?.toString().orEmpty() else "",
                            info, sizes(context, info)
                        )
                    }.getOrNull()
                }
        }
        val own = OwnWidget.entries.map { WidgetOffer(it.key, "SKUI Widgets", it.title, it.words, null, it.sizes, it) }
        return own + real + cards
    }

    fun preview(context: Context, info: AppWidgetProviderInfo): ImageBitmap? = runCatching {
        val picture = info.loadPreviewImage(context, DisplayMetrics.DENSITY_XHIGH)
            ?: info.loadIcon(context, DisplayMetrics.DENSITY_XHIGH)
        picture?.shrunk()?.asImageBitmap()
    }.getOrNull()

    private fun Drawable.shrunk(): Bitmap {
        val wide = intrinsicWidth.coerceAtLeast(1)
        val tall = intrinsicHeight.coerceAtLeast(1)
        val scale = minOf(1f, 640f / maxOf(wide, tall))
        val out = Bitmap.createBitmap(
            (wide * scale).toInt().coerceAtLeast(1), (tall * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888
        )
        setBounds(0, 0, out.width, out.height)
        draw(Canvas(out))
        return out
    }
}

/** Another app's live widget. */
@Composable
fun HostedWidget(id: Int, width: Dp, height: Dp, modifier: Modifier) {
    val info = remember(id, Widgets.changes) { Widgets.info(id) }
    if (info == null) {
        Box(modifier.background(Color.Black.copy(alpha = 0.4f)), contentAlignment = Alignment.Center) {
            Text(
                "This widget is no longer available. Hold it to remove it.", color = Color.White, fontSize = 13.sp,
                textAlign = TextAlign.Center, modifier = Modifier.padding(12.dp)
            )
        }
        return
    }
    key(id) {
        AndroidView(
            factory = { Widgets.view(it, id, info) },
            modifier = modifier,
            update = { view ->
                val size = width.value to height.value
                // Telling the app its size makes it redraw, so only do that when the size is new.
                if (view.tag != size) {
                    view.tag = size
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        view.updateAppWidgetSize(Bundle(), listOf(SizeF(size.first, size.second)))
                    } else {
                        val w = size.first.toInt()
                        val h = size.second.toInt()
                        @Suppress("DEPRECATION")
                        view.updateAppWidgetSize(null, w, h, w, h)
                    }
                }
            }
        )
    }
}

/** SKUI's own widget, which any app can have: its newest notification, and its quick actions when wide. */
@Composable
fun AppCard(app: InstalledApp, wide: Boolean, enabled: Boolean, onOpen: () -> Unit) {
    val context = LocalContext.current
    val notices = PhoneFeed.notices.filter { it.owner == ownerOf(app.key) }
    val latest = notices.firstOrNull()
    val shortcuts = remember(app.key, wide) { if (wide) shortcutsFor(context, app) else emptyList() }
    GlassCard(26, Modifier.fillMaxSize(), frost = true) {
        // Keeps white text readable over a bright photo.
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.22f)))
        Row(Modifier.fillMaxSize().clickable(enabled = enabled, onClick = onOpen).padding(14.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    AppArt(app, 44.dp)
                    if (notices.isNotEmpty()) {
                        Text("${notices.size}", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Column {
                    Text(
                        latest?.title?.ifBlank { null } ?: app.label, color = Color.White, fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    val words = latest?.text ?: if (PhoneFeed.connected) "No new notifications" else "Tap to open"
                    Text(
                        words, color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp, lineHeight = 16.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (shortcuts.isNotEmpty()) {
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    shortcuts.take(3).forEach { shortcut ->
                        Box(
                            Modifier
                                .weight(1f).fillMaxWidth().clip(RoundedCornerShape(13.dp))
                                .background(Color.White.copy(alpha = 0.18f))
                                .clickable(enabled = enabled) {
                                    runCatching {
                                        context.getSystemService(LauncherApps::class.java).startShortcut(shortcut, null, null)
                                    }
                                }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                shortcut.shortLabel?.toString().orEmpty(), color = Color.White, fontSize = 13.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The sheet for adding widgets. [only] shows one app; without it, every app is listed. */
@Composable
fun WidgetGallery(
    apps: List<InstalledApp>, only: String?, onAdd: (WidgetOffer, Pair<Int, Int>) -> Unit, onClose: () -> Unit
) {
    val context = LocalContext.current
    var chosen by remember(only) { mutableStateOf(only) }
    val offers by produceState<List<WidgetOffer>?>(null, apps) {
        value = withContext(Dispatchers.IO) { Widgets.offers(context, apps) }
    }
    val byKey = remember(apps) { apps.associateBy { it.key } }
    val groups = remember(offers) { offers.orEmpty().groupBy { it.group } }
    val shown = groups[chosen]

    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
            .pointerInput(Unit) { detectTapGestures { onClose() } },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            Modifier
                .fillMaxWidth().fillMaxHeight(0.86f)
                .clip(RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp))
                .background(Color(0xFF1C1C1E))
                // A touch on the sheet itself must not close it.
                .pointerInput(Unit) { detectTapGestures { } }
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    shown?.first()?.appName ?: "Add Widget", color = Color.White, fontSize = 22.sp,
                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                Text(
                    if (chosen != null && only == null) "Back" else "Done", color = Color(0xFF0A84FF), fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { if (chosen != null && only == null) chosen = null else onClose() }.padding(6.dp)
                )
            }
            when {
                offers == null -> Text(
                    "Looking for widgets…", color = Color.White.copy(alpha = 0.6f), fontSize = 16.sp,
                    modifier = Modifier.padding(20.dp)
                )
                shown != null -> Bouncy(Modifier.fillMaxSize()) { LazyColumn(
                    flingBehavior = iosFling(),
                    modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(shown) { offer -> OfferCard(offer, byKey[offer.key], onAdd) }
                } }
                else -> {
                    // Apps that make widgets of their own come first.
                    val order = remember(groups) {
                        groups.values.sortedWith(
                            compareBy({ group -> group.first().own == null }, { group -> group.none { it.info != null } }, { it.first().appName.lowercase() })
                        )
                    }
                    Bouncy(Modifier.fillMaxSize()) { LazyColumn(
                        flingBehavior = iosFling(),
                        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(order) { group ->
                            Row(
                                Modifier.fillMaxWidth().clickable { chosen = group.first().group }
                                    .padding(horizontal = 20.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val app = byKey[group.first().key]
                                when {
                                    app != null -> AppArt(app, 40.dp)
                                    group.first().own != null -> Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { SiriOrb(34.dp) }
                                    else -> Spacer(Modifier.size(40.dp))
                                }
                                Text(
                                    group.first().appName, color = Color.White, fontSize = 17.sp, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 14.dp)
                                )
                                Text("${group.size}", color = Color.White.copy(alpha = 0.5f), fontSize = 16.sp)
                            }
                        }
                    } }
                }
            }
        }
    }
}

@Composable
private fun OfferCard(offer: WidgetOffer, app: InstalledApp?, onAdd: (WidgetOffer, Pair<Int, Int>) -> Unit) {
    val context = LocalContext.current
    var preview by remember(offer) { mutableStateOf<ImageBitmap?>(null) }
    var pick by remember(offer) { mutableStateOf(offer.sizes.firstOrNull { it == 4 to 2 } ?: offer.sizes.firstOrNull() ?: (2 to 2)) }
    LaunchedEffect(offer) {
        preview = offer.info?.let { withContext(Dispatchers.IO) { Widgets.preview(context, it) } }
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Color(0xFF2C2C2E)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (offer.own != null) {
            // The widget itself, with what it knows right now, in the size that is chosen below.
            val sample = remember(offer, pick) { offer.own.entry(pick) }
            val tall = if (pick.second > 4) 540.dp else if (pick.second > 2) 354.dp else 158.dp
            // The largest ones are shown smaller, so that the button stays in view.
            val scale = if (pick.second > 4) 0.62f else if (pick.second > 2) 0.8f else 0.94f
            Box(Modifier.fillMaxWidth().height(tall * scale), contentAlignment = Alignment.Center) {
                Box(Modifier.requiredSize(if (pick.first > 2) 338.dp else 158.dp, tall).graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }) { OwnCard(sample, enabled = false) }
            }
        } else Box(Modifier.fillMaxWidth().height(132.dp), contentAlignment = Alignment.Center) {
            val picture = preview
            if (picture != null) {
                Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            } else if (app != null) {
                AppArt(app, 72.dp)
            }
        }
        Text(offer.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        if (offer.words.isNotBlank()) {
            Text(offer.words, color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (offer.own != null) {
            Row(Modifier.fillMaxWidth().clip(CircleShape).background(Color.White.copy(alpha = 0.1f)).padding(3.dp)) {
                offer.sizes.forEach { size ->
                    Text(
                        sizeName(size), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f).clip(CircleShape).background(if (size == pick) Color.White.copy(alpha = 0.24f) else Color.Transparent).clickable { pick = size }.padding(vertical = 8.dp)
                    )
                }
            }
            Text(
                "Add Widget", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(CircleShape).background(Color(0xFF0A84FF)).clickable { onAdd(offer, pick) }.padding(vertical = 12.dp)
            )
        } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            offer.sizes.forEach { size ->
                Text(
                    "+ " + sizeName(size), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    modifier = Modifier.clip(CircleShape).background(Color(0xFF0A84FF))
                        .clickable { onAdd(offer, size) }.padding(horizontal = 14.dp, vertical = 9.dp)
                )
            }
        }
    }
}
