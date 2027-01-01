package com.example.glasslauncher

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** One hour or one day of a forecast. */
class SkyStep(val name: String, val code: Int, val high: Int, val low: Int, val rain: Int, val day: Boolean)

/** The weather in one place. [today] is the day asked about, from 0. */
class Sky(
    val place: String, val now: Int, val feels: Int, val code: Int, val daylight: Boolean, val humidity: Int,
    val hours: List<SkyStep>, val days: List<SkyStep>,
    /** When the sun rises and sets today and tomorrow, in the place's own time, and how strong it gets today. */
    val sun: List<LocalDateTime> = emptyList(), val uv: Int = 0
)

/** The opening of an encyclopedia article. */
class Article(val title: String, val about: String, val words: String, val link: String, val picture: String?)

/** What a weather code of the World Meteorological Organization means. */
fun skyWords(code: Int): String = when (code) {
    0 -> "Clear"
    1 -> "Mostly Clear"
    2 -> "Partly Cloudy"
    3 -> "Cloudy"
    45, 48 -> "Foggy"
    in 51..57 -> "Drizzle"
    61, 63, 66 -> "Rain"
    65, 67 -> "Heavy Rain"
    in 71..77 -> "Snow"
    80, 81 -> "Showers"
    82 -> "Heavy Showers"
    85, 86 -> "Snow Showers"
    in 95..99 -> "Thunderstorms"
    else -> "Cloudy"
}

/**
 * The few things Siri looks up. Each question goes straight to a public service that needs no account:
 * Open-Meteo for weather, Wikipedia for knowledge, and ExchangeRate-API for currencies. Only what the
 * question is about is sent. All of these wait for the network, so none may run on the main thread.
 */
object SiriWeb {
    private const val AGENT = "SKUI/0.24 (https://github.com/shubhankarsk/SKUI)"

    /** The only places SKUI ever talks to. */
    private val places = listOf("open-meteo.com", "wikipedia.org", "wikimedia.org", "er-api.com")
    private const val MOST = 6 * 1024 * 1024

    /** Whether [address] is one of those, by an encrypted connection. Answers from there may name other addresses. */
    internal fun allowed(address: URL): Boolean = address.protocol == "https" && (address.port == -1 || address.port == 443) && address.userInfo == null &&
        places.any { address.host == it || address.host.endsWith(".$it") }

    /** No answer is ever so long that it could fill the phone's memory. */
    private class Short(from: java.io.InputStream) : java.io.FilterInputStream(from) {
        private var left = MOST

        override fun read(): Int = if (left <= 0) throw java.io.IOException("too long") else super.read().also { if (it >= 0) left-- }

        override fun read(into: ByteArray, at: Int, most: Int): Int {
            if (left <= 0) throw java.io.IOException("too long")
            return super.read(into, at, minOf(most, left)).also { if (it > 0) left -= it }
        }
    }

    private fun <T> reach(address: String, read: (java.io.InputStream) -> T): T? = runCatching {
        val place = URL(address)
        if (!allowed(place)) return null
        Trace.note(Trace.Kind.Internet, places.first { place.host.endsWith(it) })
        val line = place.openConnection() as HttpURLConnection
        // A place that sends SKUI on somewhere else is not followed.
        line.instanceFollowRedirects = false
        try {
            line.connectTimeout = 6000
            line.readTimeout = 8000
            line.setRequestProperty("User-Agent", AGENT)
            line.setRequestProperty("Accept", "*/*")
            if (line.responseCode in 200..299) Short(line.inputStream).use(read) else null
        } finally {
            line.disconnect()
        }
    }.getOrNull()

    private fun json(address: String): JSONObject? = reach(address) { stream -> stream.bufferedReader().readText() }?.let { runCatching { JSONObject(it) }.getOrNull() }

    private fun safe(words: String) = URLEncoder.encode(words, "UTF-8")

    fun picture(address: String): Bitmap? = reach(address) { BitmapFactory.decodeStream(it) }

    private fun JSONArray.whole(at: Int): Int = optDouble(at, 0.0).let { if (it.isNaN()) 0 else Math.round(it).toInt() }
    private fun JSONObject.whole(name: String): Int = optDouble(name, 0.0).let { if (it.isNaN()) 0 else Math.round(it).toInt() }

    /** The weather in [city], or null when there is no such place or no connection. */
    fun sky(city: String): Sky? = runCatching {
        val here = Whereabouts.at(city)
        val found = if (here != null) JSONObject().put("name", here.name).put("latitude", here.lat).put("longitude", here.lon)
        else json("https://geocoding-api.open-meteo.com/v1/search?name=${safe(city)}&count=1&language=en&format=json")?.optJSONArray("results")?.optJSONObject(0) ?: return null
        val told = json(
            "https://api.open-meteo.com/v1/forecast?latitude=${found.getDouble("latitude")}&longitude=${found.getDouble("longitude")}" +
                "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,is_day" +
                "&hourly=temperature_2m,weather_code,precipitation_probability,is_day" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset,uv_index_max&timezone=auto&forecast_days=7"
        ) ?: return null
        val now = told.getJSONObject("current")
        val hourly = told.getJSONObject("hourly")
        val daily = told.getJSONObject("daily")
        val times = hourly.getJSONArray("time")
        // Local times without a zone, so they compare as text: from the present hour on.
        val from = now.getString("time").take(13)
        val first = (0 until times.length()).firstOrNull { times.getString(it).take(13) >= from } ?: 0
        val hours = (first until minOf(first + 24, times.length())).map { at ->
            val hour = LocalDateTime.parse(times.getString(at)).hour
            val name = if (at == first) "Now" else if (hour == 0) "12AM" else if (hour < 12) "${hour}AM" else if (hour == 12) "12PM" else "${hour - 12}PM"
            val warm = hourly.getJSONArray("temperature_2m").whole(at)
            SkyStep(
                name, hourly.getJSONArray("weather_code").whole(at), warm, warm,
                hourly.getJSONArray("precipitation_probability").whole(at), hourly.getJSONArray("is_day").whole(at) == 1
            )
        }
        val dates = daily.getJSONArray("time")
        val days = (0 until dates.length()).map { at ->
            val date = LocalDate.parse(dates.getString(at))
            SkyStep(
                if (at == 0) "Today" else date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                daily.getJSONArray("weather_code").whole(at), daily.getJSONArray("temperature_2m_max").whole(at),
                daily.getJSONArray("temperature_2m_min").whole(at), daily.getJSONArray("precipitation_probability_max").whole(at), true
            )
        }
        Sky(
            found.getString("name"), now.whole("temperature_2m"), now.whole("apparent_temperature"), now.whole("weather_code"),
            now.whole("is_day") == 1, now.whole("relative_humidity_2m"), hours, days,
            listOf(0, 1).flatMap { day ->
                listOf("sunrise", "sunset").mapNotNull { name -> runCatching { LocalDateTime.parse(daily.getJSONArray(name).getString(day)) }.getOrNull() }
            },
            daily.optJSONArray("uv_index_max")?.whole(0) ?: 0
        )
    }.getOrNull()

    private fun article(title: String): Article? {
        val page = json("https://en.wikipedia.org/api/rest_v1/page/summary/${safe(title.replace(' ', '_')).replace("+", "%20")}") ?: return null
        // A page that only lists meanings answers nothing.
        if (page.optString("type") != "standard" || page.optString("extract").isBlank()) return null
        return Article(
            page.optString("title"), page.optString("description"), page.optString("extract"),
            page.optJSONObject("content_urls")?.optJSONObject("mobile")?.optString("page").orEmpty(),
            page.optJSONObject("thumbnail")?.optString("source")?.takeIf { it.isNotEmpty() }
        )
    }

    /** What Wikipedia says about [topic]: the article of that name, or else the first that a search finds. */
    fun look(topic: String): Article? = runCatching {
        article(topic.replaceFirstChar { it.uppercase() }) ?: json(
            "https://en.wikipedia.org/w/api.php?action=query&list=search&srlimit=1&format=json&srsearch=${safe(topic)}"
        )?.optJSONObject("query")?.optJSONArray("search")?.optJSONObject(0)?.optString("title")?.takeIf { it.isNotEmpty() }?.let { article(it) }
    }.getOrNull()

    /** How much one of [from] is worth in [to], by the day's rate. */
    fun rate(from: String, to: String): Double? = runCatching {
        json("https://open.er-api.com/v6/latest/$from")?.optJSONObject("rates")?.optDouble(to)?.takeIf { !it.isNaN() && it > 0 }
    }.getOrNull()
}
