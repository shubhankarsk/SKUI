package com.example.glasslauncher

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The pages one goes through to get to [page], with itself at the end. */
internal fun pathTo(page: SettingsPage): List<SettingsPage> = generateSequence(page) { if (it == SettingsPage.Root) null else it.up }.toList().reversed()

/** A page comes and goes as on an iPhone: quickly at first, and with a long soft landing. */
private val glide = Motion.push()

/**
 * The pages of Settings, one over the other. A new one comes in from the right while the one below moves a third as far to the left. Going back is
 * the same the other way round and hangs on the finger: anywhere on the page, or with Android's own gesture from its edge, and it can be thought better of.
 */
@Composable
internal fun Pages(page: SettingsPage, dark: Boolean, onBack: () -> Unit, content: @Composable (SettingsPage) -> Unit) {
    val scope = rememberCoroutineScope()
    var stack by remember { mutableStateOf(pathTo(page)) }
    // How far the page on top is to the right, in widths.
    val away = remember { Animatable(0f) }
    var wide by remember { mutableIntStateOf(1) }
    var speed by remember { mutableFloatStateOf(0f) }
    val back by rememberUpdatedState(onBack)
    LaunchedEffect(page) {
        val goal = pathTo(page)
        val pace = speed
        speed = 0f
        when {
            goal == stack -> away.animateTo(0f, glide)
            goal.size > stack.size -> {
                stack = goal
                away.snapTo(1f)
                away.animateTo(0f, glide)
            }
            goal.size < stack.size -> {
                // Whatever lies between is skipped.
                stack = goal + stack.last()
                away.animateTo(1f, glide, pace)
                stack = goal
                away.snapTo(0f)
            }
            else -> {
                stack = goal
                away.snapTo(0f)
            }
        }
    }
    val settled = stack == pathTo(page)
    PredictiveBackHandler(enabled = page != SettingsPage.Root) { events ->
        try {
            var from = -1f
            events.collect { event ->
                if (from < 0f) from = event.touchX
                val far = if (event.swipeEdge == BackEventCompat.EDGE_LEFT) event.touchX - from else from - event.touchX
                away.snapTo((far / wide).coerceIn(0f, 1f))
            }
            back()
        } catch (stopped: CancellationException) {
            scope.launch { away.animateTo(0f, glide) }
            throw stopped
        }
    }
    Box(
        Modifier.fillMaxSize().onSizeChanged { wide = it.width.coerceAtLeast(1) }.pointerInput(page, settled) {
            if (page == SettingsPage.Root || !settled) return@pointerInput
            val tracker = FingerSpeed()
            detectHorizontalDragGestures(
                onDragStart = { tracker.resetTracking() },
                onDragEnd = {
                    val pace = tracker.calculateVelocity().x / wide
                    if (away.value + pace * 0.2f > 0.5f) {
                        speed = pace
                        back()
                    } else scope.launch { away.animateTo(0f, glide, pace) }
                },
                onDragCancel = { scope.launch { away.animateTo(0f, glide) } }
            ) { change, amount ->
                tracker.addPosition(change.uptimeMillis, change.position)
                change.consume()
                scope.launch { away.snapTo((away.value + amount / wide).coerceIn(0f, 1f)) }
            }
        }
    ) {
        stack.forEachIndexed { at, one ->
            key(one) {
                val top = at == stack.lastIndex
                val under = at == stack.lastIndex - 1
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        val part = away.value
                        translationX = if (top) part * size.width else if (under) -(1f - part) * 0.3f * size.width else 0f
                        // One that cannot be seen is kept, with where it was scrolled to, but not drawn.
                        alpha = if (top || (under && part > 0.001f)) 1f else 0f
                    }.drawWithContent {
                        drawContent()
                        if (!top && !dark) drawRect(Color.Black, alpha = (1f - away.value) * 0.08f)
                    }
                ) { content(one) }
            }
        }
    }
}

/** What Search has found, which its page shows and then forgets. */
internal object Sought {
    var page by mutableStateOf<SettingsPage?>(null)
    var words by mutableStateOf<String?>(null)
    var at by mutableFloatStateOf(-1f)
}

/** A row called [words] lights up for a moment when Search has led to it. */
@Composable
internal fun Modifier.sought(words: String, colors: Palette): Modifier {
    // The name on a page may have a number or a verb before it.
    val aim = Sought.words
    if (aim == null || words != aim && !words.endsWith(" $aim")) return this
    val light = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(520L)
        light.animateTo(1f, tween(180))
        delay(500L)
        light.animateTo(0f, tween(500))
        Sought.words = null
        Sought.page = null
        Sought.at = -1f
    }
    return onGloballyPositioned { Sought.at = it.positionInRoot().y }.drawBehind { drawRect(colors.text, alpha = 0.16f * light.value) }
}

/**
 * One page: what is on it scrolls under a title that stands in the middle at the top, and under a round glass button that leads back. Only the first page has its title
 * in large letters, too, which go up with everything else and hand over to the small ones. [over] is what floats above it all.
 */
@Composable
internal fun SettingsFrame(
    colors: Palette, title: String, large: Boolean, onBack: (() -> Unit)?, foot: Dp = 40.dp, over: @Composable BoxScope.(GraphicsLayer) -> Unit = { },
    scroll: ScrollState = rememberScrollState(), seeks: Boolean = false, content: @Composable ColumnScope.() -> Unit
) {
    val inset = rememberTopInset()
    val live = rememberGraphicsLayer()
    var tall by remember { mutableIntStateOf(0) }
    if (seeks && Sought.at >= 0f && Sought.words != null) LaunchedEffect(Unit) {
        // What was looked for comes to a third of the way down.
        scroll.scrollTo((scroll.value + Sought.at - tall * 0.34f).toInt().coerceAtLeast(0))
    }
    Box(Modifier.fillMaxSize().background(colors.page).onSizeChanged { tall = it.height }) {
        Box(
            Modifier.fillMaxSize().drawWithContent {
                live.record { this@drawWithContent.drawContent() }
                drawLayer(live)
            }
        ) {
            Box(Modifier.fillMaxSize().background(colors.page))
            Bouncy(Modifier.fillMaxSize()) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(scroll, flingBehavior = iosFling()).navigationBarsPadding().padding(horizontal = 16.dp)
                ) {
                    Spacer(Modifier.height(inset + BAR + if (large) 0.dp else 14.dp))
                    if (large) Text(title, color = colors.text, fontSize = 34.sp, lineHeight = 41.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, bottom = 12.dp))
                    content()
                    Spacer(Modifier.height(foot))
                }
            }
            // What goes up dissolves behind the title, rather than being cut off by it.
            val high = inset + BAR + 6.dp
            Box(
                Modifier.fillMaxWidth().height(high).drawBehind {
                    drawRect(
                        Brush.verticalGradient(
                            0f to colors.page, 0.55f to colors.page.copy(alpha = 0.9f), 0.78f to colors.page.copy(alpha = 0.55f), 1f to colors.page.copy(alpha = 0f)
                        )
                    )
                }
            )
        }
        Box(Modifier.fillMaxWidth().padding(top = inset).height(BAR), contentAlignment = Alignment.Center) {
            Text(
                title, color = colors.text, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 68.dp).graphicsLayer { alpha = if (large) ((scroll.value.toDp().value - 26f) / 16f).coerceIn(0f, 1f) else 1f }
            )
            if (onBack != null) CompositionLocalProvider(LocalGlassSource provides live) {
                GlassKnob(colors, "Back", Modifier.align(Alignment.CenterStart).padding(start = 16.dp), onBack) {
                    drawBehind {
                        val w = 3f * density
                        val x = size.width * 0.5f + 3.5f * density
                        listOf(-1f, 1f).forEach { drawLine(colors.text, Offset(x, size.height * 0.5f + it * 7.6f * density), Offset(x - 7.6f * density, size.height * 0.5f), w * 0.86f, StrokeCap.Round) }
                    }
                }
            }
        }
        over(live)
    }
}

/** How tall the place of the title is, below the status bar. */
private val BAR = 54.dp

/** A round button of glass, 44 wide. What stands on it is drawn by [sign]. */
@Composable
internal fun GlassKnob(colors: Palette, says: String, modifier: Modifier, onClick: () -> Unit, sign: Modifier.() -> Modifier) {
    Box(
        modifier.size(44.dp).glass(22.dp, haze = 10.dp).background(colors.veil).clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .semantics { contentDescription = says }.sign()
    )
}

// ---- Search ----

/** Something one may look for in Settings: what it is called, where it is, and other words for it. */
internal class Setting(val words: String, val page: SettingsPage, val also: String = "", /** It is one of the phone's pages, which opens at once. */ val phone: PhonePage? = null)

internal val everySetting: List<Setting> by lazy {
    fun on(page: SettingsPage, vararg words: String) = words.map { Setting(it.substringBefore('|'), page, it.substringAfter('|', "")) }
    val general = setOf(
        PhonePage.About, PhonePage.Update, PhonePage.Storage, PhonePage.DateTime, PhonePage.Keyboards, PhonePage.Language, PhonePage.Vpn, PhonePage.Defaults, PhonePage.Everything
    )
    SettingsPage.entries.filter { it != SettingsPage.Root && it != SettingsPage.FocusOne }.map { Setting(it.title, it, it.also) } +
        PhonePage.entries.map { Setting(it.title, if (it in general) SettingsPage.General else if (it == PhonePage.TextSize || it == PhonePage.Zoom) SettingsPage.Appearance else SettingsPage.Root, it.also, it) } +
        on(SettingsPage.Appearance, "Light|bright white day theme", "Dark|night black theme mode") +
        on(SettingsPage.Glass, "Fine Tuning|tint frost refraction blur dark glass tilt highlights") +
        on(SettingsPage.Wallpaper, "Customize|photo background lock screen", "Add New Wallpaper|photo background picture", "Dim|dark wallpaper", "Blur Behind Icons|wallpaper") +
        on(SettingsPage.Icons, "Default|look", "Tinted|colour color", "Clear|glass", "Original|icon pack samsung", "Find Icon Packs|store theme", "Size|large small", "iOS Icon Shape|round squircle", "App Labels|names text") +
        on(
            SettingsPage.Home, "Place Icons Anywhere|free layout grid", "Lock Home Screen|layout", "Dock Background|glass", "Search Button", "Siri Button", "Pull Down|gesture swipe spotlight",
            "Double-Tap|gesture lock", "Today View|widgets", "Add to Home Screen|new apps", "Badges on Home Screen|red number notifications", "Badges in App Library",
            "App Library in Dock|drawer", "Weather and Clock on Top|widgets iphone layout", "Reset Home Screen Layout|erase order"
        ) +
        on(SettingsPage.Controls, "Access Within Apps|in every app quick panel edge", "SKUI Quick Panel Buttons|samsung wifi bluetooth accessibility", "Record the Microphone|screen recording", "Full Resolution|screen recording", "Reset Control Center") +
        on(SettingsPage.Island, "Apps Close Into the Island|animation", "Folds After|seconds", "Music|live activity", "Timers|live activity", "Card When They Connect|earbuds buds airpods", "Earbuds Picture|buds photo", "Show Earbud Battery|buds charge") +
        on(SettingsPage.StatusBar, "iOS Status Bar|clock", "Battery Percentage|charge", "In Other Apps|samsung bar black") +
        on(
            SettingsPage.Notices, "Notification Access|permission", "SKUI Lock Screen|cover", "Compact Clock|small", "Customize Lock Screens|font color", "Show Previews When Locked|privacy hide",
            "Keep Samsung’s Panel Closed", "SKUI Banners|pop-up", "Display As|stack list count"
        ) +
        on(SettingsPage.Focus, "Add Focus|new custom driving gaming reading", "Do Not Disturb|quiet silence", "Personal|focus", "Work|focus", "Sleep|focus bedtime") +
        on(SettingsPage.Siri, "Try Siri|assistant", "Choose Digital Assistant|side button", "Speak Answers|voice quiet", "Answers from the Web|internet", "Weather City|place", "Use My Location|weather gps where") +
        on(SettingsPage.Jarvis, "Battery Won’t Last|warning charge", "No Alarm for Tomorrow|wake clock", "At Most|how often", "Battery Warnings|early careful") +
        on(SettingsPage.Voice, "Speed|slow fast talk", "Online Voices", "Download More Voices") +
        on(SettingsPage.HeySiri, "Open Bixby Settings|samsung wake", "Listen for “Hey Siri”|microphone wake") +
        on(SettingsPage.Motion, "Unlock Animation|motion", "Haptics|vibration", "Home Behind Apps|wallpaper flash") +
        on(SettingsPage.Sounds, "SKUI Sounds|lock charging noise", "Add SKUI's Tones to This Phone|ringtone alarm", "Volume Buttons in Every App|samsung bar slider loud") +
        on(SettingsPage.Access, "Appear on Top|overlay", "SKUI Panels|accessibility", "Change System Settings|brightness", "Do Not Disturb Access|focus") +
        on(SettingsPage.Backup, "Save a Backup|export encrypt", "Restore a Backup|import")
}

/** What fits [text]: names that begin with it, then names with a word that does, then the rest. */
internal fun settingsFor(text: String, all: List<Setting> = everySetting): List<Setting> {
    val wanted = text.trim()
    if (wanted.isEmpty()) return emptyList()
    fun rank(one: Setting): Int = when {
        one.words.startsWith(wanted, true) -> 0
        one.words.split(' ', '-').any { it.startsWith(wanted, true) } -> 1
        one.also.split(' ').any { it.startsWith(wanted, true) } -> 2
        wanted.length > 2 && (one.words.contains(wanted, true) || one.page.title.contains(wanted, true)) -> 3
        else -> 4
    }
    return all.map { it to rank(it) }.filter { it.second < 4 }.sortedBy { it.second }.map { it.first }.take(40)
}

/**
 * The search field at the foot of the first page: a pill of glass over what scrolls behind it. Tapped, it goes up to the keyboard, and what fits the words takes the place
 * of the page.
 */
@Composable
internal fun BoxScope.SettingsSearch(colors: Palette, live: GraphicsLayer, open: Boolean, onOpen: (Boolean) -> Unit, onPick: (Setting) -> Unit) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val shown = remember { Animatable(0f) }
    LaunchedEffect(open) {
        if (open) runCatching { focus.requestFocus() } else text = ""
        shown.animateTo(if (open) 1f else 0f, iosFloat(0.32f, 1f))
    }
    val list = rememberGraphicsLayer()
    if (open || shown.value > 0.01f) {
        val found = remember(text) { settingsFor(text) }
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = shown.value }.drawWithContent {
                list.record { this@drawWithContent.drawContent() }
                drawLayer(list)
            }.background(colors.page).pointerInput(Unit) { detectHorizontalDragGestures { _, _ -> } }
        ) {
            if (text.isNotBlank() && found.isEmpty()) {
                Column(Modifier.fillMaxSize().imePadding().padding(bottom = 80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.weight(1f))
                    Nothing(colors, Signs.Search, "No Results for “${text.trim()}”", "Check the spelling or try a new search.")
                    Spacer(Modifier.weight(1f))
                }
            } else Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState(), flingBehavior = iosFling())) {
                Spacer(Modifier.height(rememberTopInset() + 12.dp))
                found.forEach { one ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(one) }.padding(horizontal = 20.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        one.phone?.let { Tile(it.sign, it.tint) } ?: PageTile(one.page)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(one.words, color = colors.text, fontSize = 17.sp, lineHeight = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val way = pathTo(one.page).drop(1).map { it.title }.let { if (one.words == one.page.title) it.dropLast(1) else it }
                            if (way.isNotEmpty()) Text(way.joinToString(" → "), color = colors.secondary, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1)
                        }
                    }
                    Box(Modifier.padding(start = 64.dp).fillMaxWidth().height(0.5.dp).background(colors.line))
                }
                Spacer(Modifier.height(90.dp).navigationBarsPadding())
            }
        }
    }
    CompositionLocalProvider(LocalGlassSource provides if (open) list else live) {
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding().navigationBarsPadding().padding(start = 22.dp, end = 22.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier.weight(1f).height(44.dp).glass(22.dp, haze = 12.dp).background(colors.veil)
                    .clickable(remember { MutableInteractionSource() }, indication = null, enabled = !open) { onOpen(true) }.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Signs.Search, null, Modifier.size(22.dp), colors.text)
                Spacer(Modifier.width(8.dp))
                if (open) BasicTextField(
                    text, { text = it }, Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "Search Settings" },
                    singleLine = true, textStyle = TextStyle(fontFamily = Inter, color = colors.text, fontSize = 17.sp), cursorBrush = SolidColor(colors.link),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { settingsFor(text).firstOrNull()?.let(onPick) }),
                    decorationBox = { field ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (text.isEmpty()) Text("Search", color = colors.secondary, fontSize = 17.sp, maxLines = 1)
                            field()
                        }
                    }
                ) else Text("Search", color = colors.text.copy(alpha = 0.72f), fontSize = 17.sp, maxLines = 1)
            }
            if (open) {
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.size(44.dp).glass(22.dp, haze = 12.dp).background(colors.veil).clickable(remember { MutableInteractionSource() }, indication = null) { onOpen(false) },
                    contentAlignment = Alignment.Center
                ) { Icon(Signs.Close, "Close Search", Modifier.size(22.dp), colors.text) }
            }
        }
    }
}

/** What stands where there is nothing: a sign, what is not there, and what to do about it. */
@Composable
internal fun Nothing(colors: Palette, sign: ImageVector, title: String, words: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(sign, null, Modifier.size(52.dp), colors.secondary)
        Spacer(Modifier.height(12.dp))
        Text(title, color = colors.text, fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(words, color = colors.secondary, fontSize = 15.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
    }
}

/** The small coloured square before the name of a page. */
@Composable
internal fun PageTile(page: SettingsPage) {
    if (page != SettingsPage.Siri) return Tile(page.sign, page.tint)
    // Siri has its orb here, in colour, as its app has.
    Box(Modifier.size(30.dp).background(page.tint, cut(30.dp * Ios.ICON_CORNER)), contentAlignment = Alignment.Center) { SiriOrb(21.dp) }
}

@Composable
internal fun Tile(sign: ImageVector, tint: Color) {
    val shape = cut(30.dp * Ios.ICON_CORNER)
    Box(
        Modifier.size(30.dp).background(tint, shape).background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.18f), Color.Transparent, Color.Black.copy(alpha = 0.06f))), shape),
        contentAlignment = Alignment.Center
    ) { Icon(sign, null, Modifier.size(20.dp), Color.White) }
}
