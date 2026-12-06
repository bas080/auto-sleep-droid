package com.bas080.autosleepdroid

import android.content.Context
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EventLoggerTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        EventLogger.clear(context)
    }

    @Test
    fun testLogLevelFormatting() {
        EventLogger.log(context, EventLogger.LEVEL_LOW, "Low importance message")
        EventLogger.log(context, EventLogger.LEVEL_NORMAL, "Normal importance message")
        EventLogger.log(context, EventLogger.LEVEL_HIGH, "High importance message")

        val events = EventLogger.getEvents(context)
        assertEquals(3, events.size)

        val formattedLow = EventLogger.formatColoredEvent(context, events[0])
        assertTrue(formattedLow is Spanned)
        assertFalse(formattedLow.toString().contains("[L]"))
        assertTrue(formattedLow.toString().contains("Low importance message"))
        val lowSpans = (formattedLow as Spanned).getSpans(0, formattedLow.length, ForegroundColorSpan::class.java)
        assertTrue(lowSpans.size >= 2)
        assertEquals(-0x666667, lowSpans[0].foregroundColor)
        assertEquals(-0x777778, lowSpans[1].foregroundColor)

        val formattedNormal = EventLogger.formatColoredEvent(context, events[1])
        assertTrue(formattedNormal is Spanned)
        assertFalse(formattedNormal.toString().contains("[N]"))
        assertTrue(formattedNormal.toString().contains("Normal importance message"))
        val normalSpans = (formattedNormal as Spanned).getSpans(0, formattedNormal.length, ForegroundColorSpan::class.java)
        assertTrue(normalSpans.size >= 2)
        assertEquals(-0x666667, normalSpans[0].foregroundColor)
        assertEquals(-0xbbbbbc, normalSpans[1].foregroundColor)

        val formattedHigh = EventLogger.formatColoredEvent(context, events[2])
        assertTrue(formattedHigh is Spanned)
        assertFalse(formattedHigh.toString().contains("[H]"))
        assertTrue(formattedHigh.toString().contains("High importance message"))
        val highSpans = (formattedHigh as Spanned).getSpans(0, formattedHigh.length, ForegroundColorSpan::class.java)
        assertTrue(highSpans.size >= 2)
        assertEquals(-0x666667, highSpans[0].foregroundColor)
        assertEquals(-0x1000000, highSpans[1].foregroundColor)
    }

    @Test
    @Config(qualifiers = "night")
    fun testLogLevelFormattingDarkMode() {
        EventLogger.log(context, EventLogger.LEVEL_LOW, "Low importance night message")
        EventLogger.log(context, EventLogger.LEVEL_NORMAL, "Normal importance night message")
        EventLogger.log(context, EventLogger.LEVEL_HIGH, "High importance night message")

        val events = EventLogger.getEvents(context)
        assertEquals(3, events.size)

        val formattedLow = EventLogger.formatColoredEvent(context, events[0])
        val lowSpans = (formattedLow as Spanned).getSpans(0, formattedLow.length, ForegroundColorSpan::class.java)
        assertEquals(-0x777778, lowSpans[0].foregroundColor)
        assertEquals(-0x555556, lowSpans[1].foregroundColor)

        val formattedNormal = EventLogger.formatColoredEvent(context, events[1])
        val normalSpans = (formattedNormal as Spanned).getSpans(0, formattedNormal.length, ForegroundColorSpan::class.java)
        assertEquals(-0x777778, normalSpans[0].foregroundColor)
        assertEquals(-0x222223, normalSpans[1].foregroundColor)

        val formattedHigh = EventLogger.formatColoredEvent(context, events[2])
        val highSpans = (formattedHigh as Spanned).getSpans(0, formattedHigh.length, ForegroundColorSpan::class.java)
        assertEquals(-0x777778, highSpans[0].foregroundColor)
        assertEquals(-0x1, highSpans[1].foregroundColor)
    }

    @Test
    fun testFilePersistenceAndAppend() {
        EventLogger.log(context, "First log message")
        EventLogger.log(context, "Second log message")

        val logFile = File(context.filesDir, "event_logs.txt")
        assertTrue(logFile.exists())

        val linesInFile = logFile.readLines().filter { it.trim().isNotEmpty() }
        assertEquals(2, linesInFile.size)

        val eventsFromApi = EventLogger.getEvents(context)
        assertEquals(2, eventsFromApi.size)
        assertEquals(linesInFile, eventsFromApi)
    }

    @Test
    fun testClearLogs() {
        EventLogger.log(context, "Message to clear")
        val logFile = File(context.filesDir, "event_logs.txt")
        assertTrue(logFile.exists())

        EventLogger.clear(context)

        assertTrue(EventLogger.getEvents(context).isEmpty())
        assertFalse(logFile.exists())
    }

    @Test
    fun testContextlessLoggingAndAppCtxFallback() {
        EventLogger.clear(context)

        // Calling getEvents/clear with null context when appContext is null
        EventLogger.clear(null)
        assertTrue(EventLogger.getEvents(null).isEmpty())
        assertFalse(EventLogger.isDarkMode(null))

        // Log with context sets appContext internally
        EventLogger.log(context, "Set appContext message")
        assertEquals(1, EventLogger.getEvents(null).size)

        // Now call contextless log overloads
        EventLogger.log(EventLogger.LEVEL_HIGH, "Contextless high level log")
        EventLogger.log("Contextless normal log")

        val events = EventLogger.getEvents(null)
        assertEquals(3, events.size)
        assertTrue(events[1].contains("Contextless high level log"))
        assertTrue(events[2].contains("Contextless normal log"))

        // Single argument formatColoredEvent
        val formatted = EventLogger.formatColoredEvent(events[1])
        assertTrue(formatted.toString().contains("Contextless high level log"))

        // Format null/empty line
        assertEquals("", EventLogger.formatColoredEvent(null).toString())
        assertEquals("", EventLogger.formatColoredEvent("").toString())

        // Clear with null context when appContext was set
        EventLogger.clear(null)
        assertTrue(EventLogger.getEvents(context).isEmpty())
    }

    @Test
    fun testListenerCallbackDispatch() {
        val loggedEvents = mutableListOf<String>()
        EventLogger.setListener { event -> loggedEvents.add(event) }

        EventLogger.log(context, "Test listener message")
        org.robolectric.shadows.ShadowLooper.runUiThreadTasks()

        assertEquals(1, loggedEvents.size)
        assertTrue(loggedEvents[0].contains("Test listener message"))

        EventLogger.setListener(null)
    }

    @Test
    fun testTrimKeepsOnlyMaxLogLines() {
        EventLogger.clear(context)

        for (i in 1..250) {
            EventLogger.log(context, "Line $i")
        }

        val lines = EventLogger.getEvents(context)
        assertEquals(200, lines.size)
        assertTrue(lines.first().contains("Line 51"))
        assertTrue(lines.last().contains("Line 250"))
    }

    @Test
    fun testTrimsLegacyOversizedFileOnNextWrite() {
        EventLogger.clear(context)
        val logFile = File(context.filesDir, "event_logs.txt")

        val largeContent = StringBuilder()
        for (i in 1..300) {
            largeContent.append("Legacy line $i \u0001").append("a".repeat(10000)).append("\n")
        }
        logFile.writeText(largeContent.toString())
        assertTrue(logFile.length() > 1_000_000L)

        EventLogger.log(context, "New line after trim")

        val lines = logFile.readLines().filter { it.trim().isNotEmpty() }
        assertEquals(200, lines.size)
        assertTrue(lines.last().contains("New line after trim"))
    }

    @Test
    fun testUncoveredFormattingAndListenerEdgeCases() {
        // Line without timestamp space or markers
        val rawLine = "RawUnformattedMessage"
        val formattedRaw = EventLogger.formatColoredEvent(context, rawLine)
        assertEquals("RawUnformattedMessage", formattedRaw.toString())

        // Line with single word and space
        val singleWordLine = "12:00:00 "
        val formattedSingle = EventLogger.formatColoredEvent(context, singleWordLine)
        assertTrue(formattedSingle.toString().contains("12:00:00"))

        // Listener dispatch from non-main thread
        val loggedEvents = mutableListOf<String>()
        EventLogger.setListener { event -> loggedEvents.add(event) }

        val thread = Thread {
            EventLogger.log(context, "Background thread log")
        }
        thread.start()
        thread.join()

        org.robolectric.shadows.ShadowLooper.runUiThreadTasks()
        assertEquals(1, loggedEvents.size)
        assertTrue(loggedEvents[0].contains("Background thread log"))

        EventLogger.setListener(null)
    }

    @Test
    fun testFormatColoredEventStripsLevelMarkersAndBoldsHighImportance() {
        EventLogger.log(context, EventLogger.LEVEL_NORMAL, "Marker strip message")
        EventLogger.log(context, EventLogger.LEVEL_HIGH, "Bold high message")

        val events = EventLogger.getEvents(context)
        assertEquals(2, events.size)

        val formattedNormal = EventLogger.formatColoredEvent(context, events[0]) as Spanned
        assertFalse("The normal level marker must be stripped from the display text",
            formattedNormal.toString().contains('\u0001'))
        assertTrue(formattedNormal.toString().contains("Marker strip message"))

        val formattedHigh = EventLogger.formatColoredEvent(context, events[1]) as Spanned
        val boldSpans = formattedHigh.getSpans(
            0, formattedHigh.length, android.text.style.StyleSpan::class.java)
        assertEquals("High importance messages must carry exactly one bold span", 1, boldSpans.size)
        assertEquals(android.graphics.Typeface.BOLD, boldSpans[0].getStyle())
        val highColors = formattedHigh.getSpans(
            0, formattedHigh.length, ForegroundColorSpan::class.java)
        assertEquals("Timestamp and message must each carry a color span", 2, highColors.size)
    }
}
