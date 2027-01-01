package com.example.glasslauncher

import android.app.Notification
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import java.time.Instant
import java.time.ZoneId

/** How far an order or a ride has come, by what its app says about it. */
enum class Leg(val words: String) { Placed("Order Placed"), Making("Being Prepared"), Moving("On the Way"), Near("Almost There") }

/** An order or a ride on its way. [due] is when it should be there by its app's own word, in the clock's time, or 0 where the app does not say. */
internal class Errand(val stage: Leg?, val due: Long)

/**
 * Food, parcels and rides. Such apps tell of them in words alone, in a notification like any other, and none in Android's own fields for it. So their words are read:
 * how far it is, and in how many minutes it should be there. Nothing is made up: without either there is no activity, and an advertisement is none.
 */
internal object Deliveries {
    private val carriers = Regex(
        "swiggy|toing|zomato|blinkit|grofers|zepto|instamart|bigbasket|domino|pizzahut|mcd|kfc|burgerking|eatsure|eatclub|magicpin|dunzo|porter|uber|olacabs|ola\\b|rapido|namma|" +
            "indrive|blusmart|deliver|courier|doordash|foodpanda|grab|gojek|lyft|bolt|amazon|flipkart|shiprocket|bluedart|delhivery|licious|freshtohome|bbnow|dmart|jiomart",
        RegexOption.IGNORE_CASE
    )
    private val over = Regex(
        "(?<!be )(?<!being )\\bdelivered\\b|\\bcancel(?:l?ed|lation)\\b|\\brefund|\\brate your\\b|\\bhow was\\b|\\benjoy your\\b|\\b(?:trip|ride|order) (?:has )?(?:been )?(?:ended|completed)|\\byou(?:'|’)?ve arrived\\b|\\bthank you for\\b",
        RegexOption.IGNORE_CASE
    )
    private val advert = Regex("\\border now\\b|\\d ?% ?off|\\buse code\\b|\\bcoupon|\\bflat (?:₹|rs)|\\boffer|\\bdeals?\\b|\\bfree delivery on\\b|\\bsale\\b|\\bbook now\\b", RegexOption.IGNORE_CASE)
    private val stages = listOf(
        Leg.Near to "\\bnearby\\b|\\balmost (?:there|here)\\b|\\bat your (?:door|doorstep|gate|location|address|pick ?up)|\\bhas (?:arrived|reached)\\b|\\bis (?:here|outside)\\b|\\barriving now\\b|\\breached your\\b",
        Leg.Moving to "\\bout for delivery\\b|\\bon (?:the|its|his|her|their) way\\b|\\bpicked ?up\\b|\\bhas picked\\b|\\ben ?route\\b|\\bheading (?:to|your)\\b|\\bon the move\\b|\\barriving\\b|\\bdispatched\\b",
        Leg.Making to "\\bprepar|\\bbeing (?:made|cooked|packed)\\b|\\bcooking\\b|\\bpacking\\b|\\bpacked\\b|\\bin the kitchen\\b|\\bgetting ready\\b|\\bready for pick",
        Leg.Placed to "\\border (?:is |has been |was )?(?:placed|confirmed|received|accepted)\\b|\\baccepted your order\\b|\\bconfirmed your order\\b|\\bfinding (?:you )?a\\b|\\bassigned\\b"
    ).map { (stage, words) -> stage to Regex(words, RegexOption.IGNORE_CASE) }
    private val span = Regex("(?:(\\d{1,3})\\s*(?:-|–|to)\\s*)?(\\d{1,3})\\s*(?:mins?|minutes?)\\b", RegexOption.IGNORE_CASE)
    private val hour = Regex("\\b(?:by|at|around|before|eta:?)\\s*(\\d{1,2})[:.](\\d{2})\\s*([ap])\\.?m", RegexOption.IGNORE_CASE)

    /** What an app shows after the last word on an order is not worth the island any more, and older ones have been forgotten by their app. */
    const val LASTS = 100L * 60_000L

    private val cabs = Regex("uber|olacabs|\\bola\\b|rapido|namma|indrive|blusmart|lyft|\\bbolt\\b|\\bcab|taxi|auto ?rickshaw", RegexOption.IGNORE_CASE)
    private val food = Regex("eats|eatsure|food|deliver|instamart", RegexOption.IGNORE_CASE)
    private val twoWheels = Regex("\\bbike|\\bmoto|\\bscooter|two[- ]wheeler", RegexOption.IGNORE_CASE)

    /** A car for those who are driven, unless their app says it is a bike, and a scooter for everything that is brought. */
    fun rideOf(packageName: String, appName: String, words: String): Ride {
        val from = "$packageName $appName"
        return if (cabs.containsMatchIn(from) && !food.containsMatchIn(from) && !twoWheels.containsMatchIn(words)) Ride.Car else Ride.Bike
    }

    fun carries(packageName: String, appName: String): Boolean = carriers.containsMatchIn(packageName) || carriers.containsMatchIn(appName)

    /**
     * Reads [words], posted at [at]. An app that is not [known] to bring anything has to say both how far it is and when it comes. One that lets its notification be
     * swiped away ([lasting] is false) has to say how far it is.
     */
    fun read(words: String, at: Long, now: Long, known: Boolean, lasting: Boolean, zone: ZoneId = ZoneId.systemDefault()): Errand? {
        if (words.isBlank() || now - at > LASTS || over.containsMatchIn(words)) return null
        val stage = stages.firstOrNull { it.second.containsMatchIn(words) }?.first
        val due = dueIn(words, at, zone)
        if (stage == null && due == 0L) return null
        if (advert.containsMatchIn(words) && !lasting) return null
        if (!known && (!lasting || stage == null || due == 0L)) return null
        if (!lasting && stage == null) return null
        return Errand(stage, due)
    }

    private fun dueIn(words: String, at: Long, zone: ZoneId): Long {
        span.find(words)?.let { found ->
            val minutes = found.groupValues[2].toLong()
            if (minutes in 1L..180L) return at + minutes * 60_000L
        }
        val clock = hour.find(words) ?: return 0L
        val (h, m, half) = clock.destructured
        val hours = h.toInt() % 12 + if (half.equals("p", true)) 12 else 0
        if (m.toInt() > 59) return 0L
        val day = Instant.ofEpochMilli(at).atZone(zone)
        val then = day.withHour(hours).withMinute(m.toInt()).withSecond(0).toInstant().toEpochMilli().let { if (it < at - 60_000L) it + 86_400_000L else it }
        return if (then - at in 0L..180L * 60_000L) then else 0L
    }

    /** Whole minutes left, as its app would say them, and never less than one: whether it is there is for the app to say. */
    fun minutes(due: Long, now: Long): Int = if (due <= 0L) 0 else (((due - now) + 59_000L) / 60_000L).toInt().coerceAtLeast(1)

    /** Everything a notification says. Many of these apps leave Android's own fields empty and draw it themselves, so their drawing is looked at as well. */
    @Suppress("DEPRECATION")
    fun wordsOf(context: Context, note: Notification): String {
        val extras = note.extras
        val told = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_BIG_TEXT, Notification.EXTRA_TEXT, Notification.EXTRA_SUB_TEXT, Notification.EXTRA_INFO_TEXT)
            .mapNotNull { extras.getCharSequence(it)?.toString()?.takeIf { words -> words.isNotBlank() } }
        val drawn = listOfNotNull(note.bigContentView, note.contentView).firstNotNullOfOrNull { views ->
            runCatching { ArrayList<String>().also { gather(views.apply(context, FrameLayout(context)), it) } }.getOrNull()?.takeIf { it.isNotEmpty() }
        }.orEmpty()
        // A number and its "mins" often stand in two pieces next to each other.
        return (told + drawn.joinToString(" ")).filter { it.isNotBlank() }.distinct().joinToString(". ")
    }

    private fun gather(view: View, into: MutableList<String>) {
        if (view.visibility != View.VISIBLE || into.size > 40) return
        if (view is TextView) view.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { into.add(it) }
        if (view is ViewGroup) for (at in 0 until view.childCount) gather(view.getChildAt(at), into)
    }
}
