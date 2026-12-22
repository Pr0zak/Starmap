package com.starmap.app.ai

import com.starmap.app.aircraft.AircraftManager
import com.starmap.app.events.EventText
import com.starmap.app.sky.AircraftRender
import com.starmap.app.sky.IdentifiedObject
import com.starmap.app.sky.RadarMath
import kotlin.math.abs
import kotlin.math.roundToInt

/** One question and its answer. */
data class AskTurn(
    val question: String,
    val answer: String = "",
    val error: String? = null,
    val done: Boolean = false,
)

/**
 * What the user is asking about. [facts] come from the app's own calculations: a model this
 * small gets positions and numbers wrong, so it is handed them instead of being trusted to know.
 */
class AskSubject(
    val title: String,
    val kind: String,
    val facts: List<String>,
    val suggestions: List<String>,
    /** Loads a short encyclopedia text, or null when there is none. */
    val background: suspend () -> String? = { null },
    /** False when it was looked up in search, so it may be nowhere near the view. */
    val inView: Boolean = true,
) {
    val firstQuestion: String
        get() = if (inView) AskPrompt.FIRST_QUESTION else AskPrompt.FIRST_QUESTION_FROM_SEARCH
}

object AskPrompt {
    const val FIRST_QUESTION = "What am I looking at?"
    const val FIRST_QUESTION_FROM_SEARCH = "What is it?"

    // The model's window is about 4,000 tokens, or 3,000 words, shared with the answer.
    private const val MAX_BACKGROUND = 2_000
    private const val MAX_QUESTION = 400
    private const val MAX_OLD_ANSWER = 500
    private const val MAX_OLD_TURNS = 3

    fun build(subject: AskSubject, background: String?, earlier: List<AskTurn>, question: String): String = buildString {
        appendLine("You are the guide in Starmap, a star map and aircraft radar app. " +
            if (subject.inView) "The user is looking at something in the sky." else "The user looked something up in the star map.")
        appendLine("Rules:")
        appendLine("- Answer in 2 to 4 short sentences of plain English. No lists, headings or markdown.")
        appendLine("- The facts below are correct. Never contradict them, and never make up other numbers.")
        appendLine("- If you are not sure of something, say you don't know.")
        if (subject.kind == "Aircraft" || subject.kind == "Helicopter") {
            appendLine("- If you don't know what a code stands for, say so. Don't guess why the aircraft is flying.")
        }
        if (subject.title == "Sun") {
            appendLine("- Never suggest looking at the Sun without certified eclipse glasses.")
        }
        appendLine()
        appendLine("Facts about ${subject.title}:")
        subject.facts.forEach { appendLine("- $it") }
        background?.trim()?.takeIf { it.isNotEmpty() }?.let {
            appendLine()
            appendLine("Background from Wikipedia:")
            appendLine(shorten(it, MAX_BACKGROUND))
        }
        val old = earlier.filter { it.done && it.error == null && it.answer.isNotBlank() }.takeLast(MAX_OLD_TURNS)
        if (old.isNotEmpty()) {
            appendLine()
            appendLine("Conversation so far:")
            for (t in old) {
                appendLine("User: ${shorten(t.question, MAX_QUESTION)}")
                appendLine("Guide: ${shorten(t.answer, MAX_OLD_ANSWER)}")
            }
        }
        appendLine()
        appendLine("User: ${shorten(question.trim(), MAX_QUESTION)}")
        append("Guide:")
    }

    /** Models add markdown even when told not to, and the app shows plain text. */
    fun clean(text: String): String = text
        .replace("**", "")
        .replace(Regex("(?m)^#+\\s*"), "")
        .replace(Regex("(?m)^[*-]\\s+"), "• ")
        .trimStart()

    private fun shorten(s: String, max: Int): String {
        if (s.length <= max) return s
        val cut = s.take(max)
        val sentence = cut.lastIndexOf(". ")
        return if (sentence > max / 2) cut.take(sentence + 1) else "$cut…"
    }

    /**
     * [whenLine] is the card's rise and set line; [skyTime] is the time the map shows, with
     * [live] false when the user has moved the clock.
     */
    fun objectFacts(
        obj: IdentifiedObject,
        whenLine: String?,
        skyTime: String,
        live: Boolean,
        sunUp: Boolean,
    ): List<String> = buildList {
        add("Type: ${obj.kind}")
        add(if (live) "Local time: $skyTime" else "The map is set to another time: $skyTime. Positions are for that time.")
        val alt = obj.altDeg
        val az = obj.azDeg
        if (alt != null && az != null) {
            val where = EventText.compass(az.toDouble())
            add(
                if (alt >= 0) "Position: ${alt.roundToInt()}° above the horizon, in the $where"
                else "Position: ${-alt.roundToInt()}° below the horizon, so it can't be seen at this time",
            )
        }
        if (alt == null || az == null) add("Position: Starmap doesn't know where it is right now")
        whenLine?.let { add("Today: $it") }
        val mag = obj.mag
        if (mag != null && obj.kind in listOf("Star", "Planet", "Comet", "Asteroid") && obj.name != "Sun") {
            val seen = when {
                mag <= 3.5f -> "easy to see with the naked eye at night"
                mag <= 6f -> "visible to the naked eye only under a dark sky"
                mag <= 9.5f -> "needs binoculars"
                else -> "needs a telescope"
            }
            add("Brightness: magnitude ${"%.1f".format(java.util.Locale.US, mag)}, $seen")
        }
        obj.note?.let { add("Also: $it") }
        if (sunUp && obj.name != "Sun" && obj.name != "Moon") {
            add("The Sun is up, so the sky is too bright to see stars and most planets")
        }
    }

    fun aircraftFacts(ac: AircraftRender, route: AircraftManager.Route?, unit: RadarMath.Unit): List<String> = buildList {
        add("Type: ${if (ac.isHelicopter) "helicopter" else "aircraft"}")
        if (ac.typeCode.isNotBlank()) add("Aircraft type code (ICAO): ${ac.typeCode}")
        if (ac.callsign.isNotBlank()) add("Callsign: ${ac.callsign}")
        if (ac.registration.isNotBlank()) add("Registration: ${ac.registration}")
        route?.airline?.takeIf { it.isNotBlank() }?.let { add("Airline: $it") }
        if (route != null && route.origin.code != "?" && route.destination.code != "?") {
            fun place(a: AircraftManager.Airport) =
                listOf(a.name, a.location).filter { it.isNotBlank() }.joinToString(", ").ifBlank { a.code }
            add("Usual route for this callsign: from ${place(route.origin)} to ${place(route.destination)}")
        }
        val feet = (ac.altitudeMeters / 0.3048 / 100).roundToInt() * 100
        val climb = ac.verticalRateFpm
        val trend = when {
            abs(climb) <= 100 -> "level"
            climb > 0 -> "climbing at ${climb.roundToInt()} feet a minute"
            else -> "descending at ${-climb.roundToInt()} feet a minute"
        }
        add("Altitude: $feet feet, $trend")
        add("Speed over the ground: ${ac.groundSpeedKts.roundToInt()} knots (${(ac.groundSpeedKts * 1.15078).roundToInt()} mph)")
        add("Flying towards the ${EventText.compass(ac.trackDeg)}")
        val (up, az) = RadarMath.lookAngles(ac.enu)
        add("Distance from the user: ${unit.format(ac.rangeKm)}, in the ${EventText.compass(az.toDouble())}")
        add(if (up >= 0) "Look ${up.roundToInt()}° above the horizon to find it" else "It is below the user's horizon")
        if (ac.isEmergency) add("It is signalling an emergency. The cause is not known")
    }

    fun suggestions(kind: String, name: String): List<String> = when {
        name == "Sun" -> listOf("How big is it?", "What are sunspots?")
        kind == "Moon" -> listOf("Why does it look like this tonight?", "What are the dark patches?")
        kind == "Planet" -> listOf("What is it like there?", "Can I see it without a telescope?")
        kind == "Constellation" -> listOf("What's the story behind it?", "How do I find it?")
        kind == "Star" -> listOf("What makes it special?", "How does it compare to the Sun?")
        kind == "Meteor shower" -> listOf("What causes it?", "How do I watch it?")
        kind == "Satellite" -> listOf("What is it for?", "Why can I see it?")
        kind == "Aircraft" || kind == "Helicopter" -> listOf("Where is it going?", "What kind of aircraft is it?")
        else -> listOf("Why is it interesting?", "Can I see it without a telescope?")
    }
}
