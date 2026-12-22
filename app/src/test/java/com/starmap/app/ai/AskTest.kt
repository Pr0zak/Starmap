package com.starmap.app.ai

import com.starmap.app.aircraft.AircraftManager
import com.starmap.app.sky.AircraftRender
import com.starmap.app.sky.IdentifiedObject
import com.starmap.app.sky.RadarMath
import com.starmap.app.sky.SearchTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AskTest {
    private class Fake(
        var state: LocalModel.Status = LocalModel.Status.Ready,
        val replies: ArrayDeque<Flow<String>> = ArrayDeque(),
    ) : LocalModel {
        val prompts = ArrayList<String>()
        var statusError: Throwable? = null
        var downloadError: Throwable? = null
        override suspend fun status() = statusError?.let { throw it } ?: state
        override fun download() = flow {
            emit(LocalModel.Download(1, 2))
            downloadError?.let { throw it }
            state = LocalModel.Status.Ready
        }
        override fun answer(prompt: String): Flow<String> {
            prompts += prompt
            return replies.removeFirstOrNull() ?: flowOf("An ", "answer.")
        }
        override fun close() = Unit
    }

    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private fun subject(title: String = "Vega", background: suspend () -> String? = { null }) =
        AskSubject(title, "Star", listOf("Position: 40° above the horizon"), listOf("Why?"), background)

    private fun ready(model: Fake) = AskController(model, scope, log = {}).also { it.checkSupport() }

    private fun settled(c: AskController) = runBlocking {
        withTimeout(10_000) { c.session.first { it != null && it.turns.isNotEmpty() && !it.busy }!! }
    }

    @Test
    fun staysHiddenWhereThePhoneHasNoAi() {
        assertFalse(ready(Fake(LocalModel.Status.Unavailable)).supported.value)
        val broken = Fake().apply { statusError = NoClassDefFoundError("aicore") }
        val c = ready(broken)
        assertFalse(c.supported.value)
        c.open(subject())
        assertNull(c.session.value)
        // A failed check is not final: the system AI may still have been starting up.
        broken.statusError = null
        c.checkSupport()
        assertTrue(c.supported.value)
    }

    @Test
    fun openingAsksTheFirstQuestionAndFollowUpsCarryTheConversation() {
        val model = Fake()
        val c = ready(model)
        c.open(subject { "Vega is a bright star." })
        val first = settled(c)
        assertEquals("An answer.", first.turns.single().answer)
        assertTrue(first.usedBackground)
        c.ask("  How far?  ")
        assertEquals(listOf(AskPrompt.FIRST_QUESTION, "How far?"), settled(c).turns.map { it.question })
        val prompt = model.prompts.last()
        assertTrue(prompt.contains("40° above the horizon"))
        assertTrue(prompt.contains("Vega is a bright star."))
        assertTrue(prompt.contains("Guide: An answer."))
        assertTrue(prompt.endsWith("User: How far?\nGuide:"))
    }

    @Test
    fun aBusyModelIsTriedAgainButOtherFailuresAreShown() {
        val busy = flow<String> { throw LocalModelException("busy", retryable = true) }
        val model = Fake(replies = ArrayDeque(listOf(busy, flowOf("Fine."))))
        val c = ready(model)
        c.open(subject())
        assertEquals("Fine.", settled(c).turns.single().answer)

        model.replies += flow { emit("Half"); throw LocalModelException("Out of space.") }
        c.ask("More?")
        val last = settled(c).turns.last()
        assertEquals("Half", last.answer)
        assertEquals("Out of space.", last.error)
        // The failed exchange is not fed back as if it had been an answer.
        c.ask("Again?")
        settled(c)
        assertFalse(model.prompts.last().contains("More?"))
    }

    @Test
    fun closingStopsTheAnswerAndASecondQuestionWaitsForTheFirst() {
        var cancelled = false
        val model = Fake(replies = ArrayDeque(listOf(flow {
            emit("Slow")
            try { awaitCancellation() } finally { cancelled = true }
        })))
        val c = ready(model)
        c.open(subject())
        c.ask("Too soon?")
        assertEquals(1, c.session.value!!.turns.size)
        c.close()
        assertTrue(cancelled)
        assertNull(c.session.value)
        c.open(subject("Mars"))
        assertEquals("An answer.", settled(c).turns.single().answer)
    }

    @Test
    fun theModelIsDownloadedOnRequestThenAnswers() {
        val model = Fake(LocalModel.Status.NeedsDownload)
        val c = ready(model)
        assertTrue(c.supported.value)
        c.open(subject())
        assertEquals(AskController.Phase.NeedsDownload, c.session.value!!.phase)
        assertTrue(model.prompts.isEmpty())
        model.downloadError = LocalModelException("No space.")
        c.download()
        assertEquals(AskController.Phase.DownloadFailed("No space."), c.session.value!!.phase)
        model.downloadError = null
        c.download()
        assertEquals("An answer.", settled(c).turns.single().answer)
    }

    @Test
    fun aLongConversationStaysInsideTheModelsWindow() {
        val turns = List(20) { AskTurn("q".repeat(900), "Word. ".repeat(900), done = true) }
        val prompt = AskPrompt.build(subject(), "Fact. ".repeat(5_000), turns, "x".repeat(5_000))
        assertTrue("was ${prompt.length}", prompt.length < 8_000)
    }

    @Test
    fun objectFactsSayWhetherItCanBeSeen() {
        fun facts(alt: Float, mag: Float?, sunUp: Boolean, live: Boolean = true) = AskPrompt.objectFacts(
            IdentifiedObject("Neptune", "Planet", "", SearchTarget.PlanetT("Neptune"), altDeg = alt, azDeg = 180f, mag = mag),
            "Sets 9:00 PM", "Tuesday", live, sunUp,
        ).joinToString("\n")
        assertTrue(facts(30f, 7.8f, false).contains("needs binoculars"))
        assertTrue(facts(30f, 7.8f, false).contains("30° above the horizon"))
        assertTrue(facts(-12f, 7.8f, false).contains("12° below the horizon, so it can't be seen"))
        assertTrue(facts(30f, null, true).contains("The Sun is up"))
        assertTrue(facts(30f, null, false, live = false).contains("set to another time"))
    }

    @Test
    fun aircraftFactsStateTheRouteAndNeverInventOne() {
        val ac = AircraftRender(
            enu = floatArrayOf(0f, 0.8f, 0.6f), icaoHex = "a1", callsign = "UAL405", isHelicopter = false,
            typeCode = "B738", altitudeMeters = 10363.0, groundSpeedKts = 450.0, trackDeg = 90.0, rangeKm = 20.0,
            registration = "N1", verticalRateFpm = -900.0, squawk = "", isEmergency = false, emergencyText = "",
            trail = FloatArray(0), updatedAtMillis = 0,
        )
        val route = AircraftManager.Route(
            AircraftManager.Airport("DEN", "Denver International", "Denver, United States"),
            AircraftManager.Airport("BOS", "Logan", "Boston, United States"), "United Airlines",
        )
        val with = AskPrompt.aircraftFacts(ac, route, RadarMath.Unit.Miles).joinToString("\n")
        assertTrue(with, with.contains("from Denver International, Denver, United States to Logan"))
        assertTrue(with, with.contains("Altitude: 34000 feet, descending at 900 feet a minute"))
        assertTrue(with, with.contains("Look 37° above the horizon"))
        val without = AskPrompt.aircraftFacts(ac, null, RadarMath.Unit.Miles).joinToString("\n")
        assertFalse(without.contains("route"))
    }

    @Test
    fun sunAnswersAreToldAboutEyeSafetyAndMarkdownIsRemoved() {
        assertTrue(AskPrompt.build(subject("Sun"), null, emptyList(), "Can I look?").contains("eclipse glasses"))
        assertEquals("Big and hot\n• One", AskPrompt.clean("## Big and **hot**\n* One"))
    }
}
