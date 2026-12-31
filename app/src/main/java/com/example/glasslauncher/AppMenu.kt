package com.example.glasslauncher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Redo
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What a menu was opened for: the entry held, where it is, and whether that was in the App Library. */
internal data class MenuAsk(val entry: Entry, val anchor: Rect, val inLibrary: Boolean)

/** Where an icon held at [at] is, for lists that do not keep track of their icons' places. */
internal fun touched(at: Offset, side: Float) = Rect(at.x - side / 2f, at.y - side / 2f, at.x + side / 2f, at.y + side / 2f)

private val Danger = Color(0xFFFF3B30)

/** Android asks before it deletes anything. Work apps can only be removed by the company that manages them. */
internal fun Context.deleteApp(app: InstalledApp) {
    if (app.user != null) return openAppPage(app)
    Guard.pass(this, Area.Deletes, "Delete “${app.label}”") { open(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}"))) }
}

private fun Context.openAppPage(app: InstalledApp) {
    if (app.user == null) {
        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}")))
    } else {
        runCatching {
            getSystemService(LauncherApps::class.java)
                .startAppDetailsActivity(ComponentName(app.packageName, app.activityName), app.user, null, null)
        }
    }
}

/** Sends the app's page in the Play Store. */
private fun Context.shareApp(app: InstalledApp) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, "https://play.google.com/store/apps/details?id=${app.packageName}")
    open(Intent.createChooser(send, app.label))
}

@Composable
internal fun rememberShortcutArt(shortcut: ShortcutInfo): ImageBitmap? {
    val context = LocalContext.current
    return produceState<ImageBitmap?>(null, shortcut.id) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val art: Drawable? = context.getSystemService(LauncherApps::class.java)
                    .getShortcutIconDrawable(shortcut, context.resources.displayMetrics.densityDpi)
                art?.toIcon(true)?.asImageBitmap()
            }.getOrNull()
        }
    }.value
}

/**
 * The menu of a held icon or widget. As on iOS 26 the Home Screen stays as it is behind it: a sheet of light
 * glass, or dark glass in dark mode, that grows out of the icon's corner.
 */
@Composable
internal fun QuickActions(
    ask: MenuAsk,
    app: InstalledApp?,
    leaving: Boolean,
    rootSize: IntSize,
    onHome: Boolean,
    onBringBack: (InstalledApp) -> Unit,
    onEdit: () -> Unit,
    onSize: (Pair<Int, Int>) -> Unit,
    onWidgets: (String) -> Unit,
    onConfigure: (Entry.Widget) -> Unit,
    onHide: (InstalledApp) -> Unit,
    locked: Boolean,
    onRemoveApp: (InstalledApp) -> Unit,
    onRemoveWidget: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val widget = ask.entry as? Entry.Widget
    val shortcuts = remember(ask) { app?.let { shortcutsFor(context, it) }.orEmpty() }
    val shown = remember(ask) { Animatable(0f) }
    LaunchedEffect(ask) { shown.animateTo(1f, iosFloat(0.27f, 0.8f)) }
    val anchor = ask.anchor
    val below = anchor.center.y < rootSize.height * 0.5f
    val onLeft = anchor.center.x < rootSize.width * 0.5f
    val dark = isSystemInDarkTheme()
    val ink = if (dark) Color.White else Color(0xFF1C1C1E)
    val radius = pt(Ios.MENU_CORNER)
    val iconSide = iconSide()

    Box(Modifier.fillMaxSize().pointerInput(leaving) { if (!leaving) detectTapGestures { onClose() } }) {
        Box(
            Modifier
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                    val margin = 12.dp.roundToPx()
                    val gap = 9.dp.toPx()
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        // Its side lines up with the side of the icon that faces the edge of the screen.
                        val half = (if (widget != null) anchor.width else iconSide.toPx()) / 2f
                        val x = if (onLeft) anchor.center.x - half else anchor.center.x + half - placeable.width
                        val foot = if (widget != null) anchor.bottom else anchor.top + iconSide.toPx()
                        val y = if (below) foot + gap else anchor.top - gap - placeable.height
                        placeable.place(
                            x.roundToInt().coerceIn(margin, (constraints.maxWidth - placeable.width - margin).coerceAtLeast(margin)),
                            y.roundToInt().coerceIn(margin * 3, (constraints.maxHeight - placeable.height - margin * 2).coerceAtLeast(margin * 3))
                        )
                    }
                }
                .graphicsLayer {
                    val p = shown.value
                    alpha = (p * 2.2f).coerceIn(0f, 1f)
                    scaleX = 0.22f + 0.78f * p
                    scaleY = 0.22f + 0.78f * p
                    transformOrigin = TransformOrigin(if (onLeft) 0.12f else 0.88f, if (below) 0f else 1f)
                }
                .width(pt(Ios.MENU_WIDTH))
                .glass(radius, gel = false, haze = 24.dp)
        ) {
            Column(
                Modifier.background(menuFilm(dark))
                    .padding(top = pt(11f), bottom = pt(9f))
            ) {
                if (ask.inLibrary) {
                    if (app != null && !onHome) MenuRow("Add to Home Screen", Icons.Rounded.Add, ink) { onBringBack(app) }
                    if (app != null) MenuRow("Delete App", Icons.Rounded.RemoveCircleOutline, Danger) { onRemoveApp(app) }
                } else if (app != null) {
                    MenuRow("Remove App", Icons.Rounded.RemoveCircleOutline, Danger) { onRemoveApp(app) }
                }
                if (widget != null) MenuRow("Remove Widget", Icons.Rounded.RemoveCircleOutline, Danger) { onRemoveWidget(widget.id) }
                if (app != null && app.user == null) {
                    MenuRow("Share App", Icons.Rounded.IosShare, ink) {
                        onClose()
                        context.shareApp(app)
                    }
                }
                if (app != null) {
                    val gone = app.key in LauncherState.prefs.hiddenApps
                    MenuRow(if (gone) "Don’t Hide App" else "Hide App", if (gone) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, ink) { onHide(app) }
                }
                if (!ask.inLibrary && !locked) MenuRow("Edit Home Screen", Icons.Rounded.Smartphone, ink, onEdit)
                if (app != null) {
                    MenuRow("App Info", Icons.Rounded.Info, ink) {
                        onClose()
                        context.openAppPage(app)
                    }
                }
                if (widget != null && (OwnWidget.of(widget.key)?.editable == true || (widget.widgetId != 0 && Widgets.canEdit(widget.widgetId)))) {
                    MenuRow("Edit Widget", Icons.Rounded.Tune, ink) { onConfigure(widget) }
                }
                shortcuts.forEach { shortcut ->
                    val art = rememberShortcutArt(shortcut)
                    MenuRow(shortcut.shortLabel?.toString().orEmpty(), null, ink, onClick = {
                        onClose()
                        val start = { runCatching { context.getSystemService(LauncherApps::class.java).startShortcut(shortcut, null, null) } }
                        if (app == null) start() else Arrivals.open(context, app) { start() }
                    }, art = art)
                }
                if (!ask.inLibrary) {
                    // The last row turns an app into a widget and back, as pictures of the sizes.
                    val sizes = remember(ask) { if (widget == null) listOf(2 to 2, 4 to 2) else sizesOf(context, widget) }
                    if (ask.entry !is Entry.Folder) {
                        Row(
                            Modifier.fillMaxWidth().height(pt(44f)).padding(horizontal = pt(14f)),
                            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (widget == null || OwnWidget.of(widget.key) == null) SizeMark(0 to 0, ink, chosen = widget == null) { if (widget != null) onRemoveWidget(widget.id) else onClose() }
                            sizes.forEach { size ->
                                SizeMark(size, ink, chosen = widget != null && size == widget.w to widget.h) { onSize(size) }
                            }
                            if (app != null) {
                                Icon(
                                    Icons.Rounded.Add, "More widgets of this app",
                                    Modifier.size(pt(36f)).clip(CircleShape).clickable { onWidgets(app.key) }.padding(pt(7f)), ink
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** What the Edit button opens: the same glass and rows as an icon's menu, growing out of the button. */
@Composable
internal fun EditMenu(
    shown: Boolean, onWidgets: () -> Unit, onCustomize: () -> Unit, onWallpaper: () -> Unit, onPages: () -> Unit, onUndo: (() -> Unit)?, onRedo: (() -> Unit)?,
    onClose: () -> Unit, modifier: Modifier
) {
    val dark = isSystemInDarkTheme()
    val ink = if (dark) Color.White else Color(0xFF1C1C1E)
    val origin = TransformOrigin(0.16f, 0f)
    AnimatedVisibility(
        visible = shown, enter = fadeIn(tween(90)) + scaleIn(iosFloat(0.27f, 0.8f), 0.22f, origin),
        exit = fadeOut(tween(100)) + scaleOut(tween(110), 0.6f, origin)
    ) {
        // A touch anywhere else puts it away.
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onClose() } }) {
            Box(modifier.width(pt(Ios.MENU_WIDTH)).glass(pt(Ios.MENU_CORNER), gel = false, frost = true)) {
                Column(
                    Modifier.background(menuFilm(dark))
                        .padding(vertical = pt(9f))
                ) {
                    // As on iOS 27, the last changes can be taken back, and made again.
                    Row(Modifier.fillMaxWidth().padding(horizontal = pt(14f), vertical = pt(3f)), horizontalArrangement = Arrangement.spacedBy(pt(8f))) {
                        listOf(Triple("Undo", Icons.Rounded.Undo, onUndo), Triple("Redo", Icons.Rounded.Redo, onRedo)).forEach { (name, sign, go) ->
                            Box(
                                Modifier.weight(1f).height(pt(38f)).clip(CircleShape).background(ink.copy(alpha = if (go == null) 0.04f else 0.1f))
                                    .clickable(enabled = go != null) { go?.invoke() }.semantics { contentDescription = name },
                                contentAlignment = Alignment.Center
                            ) { Icon(sign, null, Modifier.size(pt(20f)), ink.copy(alpha = if (go == null) 0.3f else 1f)) }
                        }
                    }
                    MenuRow("Add Widget", Icons.Rounded.Widgets, ink, onWidgets)
                    MenuRow("Customize", Icons.Rounded.Tune, ink, onCustomize)
                    MenuRow("Edit Wallpaper", Icons.Rounded.Wallpaper, ink, onWallpaper)
                    MenuRow("Edit Pages", Icons.Rounded.ViewCarousel, ink, onPages)
                }
            }
        }
    }
}

/** What lies between the glass of a menu and its words. */
internal fun menuFilm(dark: Boolean): Color = if (dark) Color(0xFF1E1E22).copy(alpha = GlassMix.under(0.66f)) else Color.White.copy(alpha = GlassMix.under(0.76f))

@Composable
internal fun MenuRow(label: String, icon: ImageVector?, color: Color = Color.White, onClick: () -> Unit) =
    MenuRow(label, icon, color, onClick, art = null)

@Composable
private fun MenuRow(label: String, icon: ImageVector?, color: Color, onClick: () -> Unit, art: ImageBitmap?) {
    Row(
        Modifier.fillMaxWidth().height(pt(Ios.MENU_ROW)).clickable(onClick = onClick).padding(start = pt(24f), end = pt(16f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(pt(24f)), contentAlignment = Alignment.Center) {
            if (art != null) Image(art, null, Modifier.size(pt(24f))) else if (icon != null) Icon(icon, null, Modifier.size(pt(21f)), color)
        }
        Spacer(Modifier.width(pt(11f)))
        Text(label, color = color, fontSize = ptText(17f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A drawing of one size: four small squares for the app itself, or the outline of a widget with its lines. */
@Composable
private fun SizeMark(size: Pair<Int, Int>, ink: Color, chosen: Boolean, onClick: () -> Unit) {
    val name = if (size.first == 0) "App icon" else sizeName(size) + " widget"
    Box(
        Modifier.size(pt(36f)).clip(CircleShape).background(if (chosen) ink.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick).semantics { contentDescription = if (chosen) "$name, current" else name },
        contentAlignment = Alignment.Center
    ) {
        val wide = if (size.first > 2) 23f else 15f
        val tall = if (size.second > 2) 18f else 14f
        Canvas(Modifier.width(pt(if (size.first == 0) 16f else wide)).height(pt(if (size.first == 0) 16f else tall))) {
            val line = 1.5.dp.toPx()
            if (size.first == 0) {
                val cell = this.size.width * 0.44f
                for (row in 0..1) for (column in 0..1) {
                    val at = Offset(column * (this.size.width - cell), row * (this.size.height - cell))
                    if (row + column == 0) {
                        drawRoundRect(ink, at, Size(cell, cell), CornerRadius(cell * 0.3f))
                    } else {
                        drawRoundRect(
                            ink, at + Offset(line / 2f, line / 2f), Size(cell - line, cell - line), CornerRadius(cell * 0.25f), style = Stroke(line)
                        )
                    }
                }
            } else {
                drawRoundRect(
                    ink, Offset(line / 2f, line / 2f), Size(this.size.width - line, this.size.height - line),
                    CornerRadius(3.dp.toPx()), style = Stroke(line)
                )
                drawLine(ink, Offset(this.size.width * 0.24f, this.size.height * 0.34f), Offset(this.size.width * 0.5f, this.size.height * 0.34f), line)
                if (size.second > 2) {
                    drawLine(ink, Offset(this.size.width * 0.24f, this.size.height * 0.6f), Offset(this.size.width * 0.76f, this.size.height * 0.6f), line)
                }
            }
        }
    }
}

/** What iOS asks before an app goes: delete it, or only take it off the Home Screen. */
@Composable
internal fun RemoveAlert(app: InstalledApp, onHome: Boolean, onDelete: () -> Unit, onTakeAway: () -> Unit, onCancel: () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ink = if (dark) Color.White else Color(0xFF1C1C1E)
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)).clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onCancel
        ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.width(pt(300f)).clip(ContinuousShape(pt(34f))).background(if (dark) Color(0xF52A2A2E) else Color(0xF5F4F4F8))
                .pointerInput(Unit) { detectTapGestures { } }.padding(pt(16f)),
            verticalArrangement = Arrangement.spacedBy(pt(9f))
        ) {
            Text(
                if (onHome) "Remove “${app.label}”?" else "Delete “${app.label}”?", color = ink, fontSize = ptText(17f),
                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = pt(8f), end = pt(8f), top = pt(6f))
            )
            Text(
                if (onHome) "Removing it from the Home Screen keeps the app in your App Library." else "Deleting this app also deletes its data.",
                color = ink.copy(alpha = 0.75f), fontSize = ptText(15f), lineHeight = ptText(19f),
                modifier = Modifier.padding(start = pt(8f), end = pt(8f), bottom = pt(7f))
            )
            AlertButton("Delete App", Danger, ink, onDelete)
            if (onHome) AlertButton("Remove from Home Screen", ink, ink, onTakeAway)
            AlertButton("Cancel", ink, ink, onCancel)
        }
    }
}

@Composable
private fun AlertButton(label: String, color: Color, ink: Color, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(pt(48f)).clip(CircleShape).background(ink.copy(alpha = 0.09f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(label, color = color, fontSize = ptText(17f), fontWeight = FontWeight.Medium, maxLines = 1) }
}
