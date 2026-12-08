package com.bas080.autosleepdroid

import android.content.ClipboardManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowStatFs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FeedbackEmailHelperTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        EventLogger.clear(context)
    }

    @Test
    fun testBuildFeedbackPayloadIncludesAllRequestedSections() {
        EventLogger.log(context, EventLogger.LEVEL_LOW, "hello log")

        val payload = FeedbackEmailHelper.buildFeedbackPayload(
            context, "  please fix  ", "crash boom", true)

        assertTrue(payload.contains("User Feedback / Details:"))
        assertTrue(payload.contains("please fix"))
        assertTrue(payload.contains("Crash Report:"))
        assertTrue(payload.contains("crash boom"))
        assertTrue(payload.contains("Logs:"))
        assertTrue(payload.contains("hello log"))
        assertTrue(payload.contains("Free Memory:"))
        assertTrue(payload.contains("Available Storage:"))
        assertTrue(payload.contains("App Version:"))
    }

    @Test
    fun testBuildFeedbackPayloadOmitsEmptySections() {
        val payload = FeedbackEmailHelper.buildFeedbackPayload(context, "   ", null, false)

        assertFalse(payload.contains("User Feedback"))
        assertFalse(payload.contains("Crash Report"))
        assertFalse(payload.contains("Logs:"))
    }

    @Test
    fun testBuildFeedbackPayloadReportsStorageInMegabytes() {
        ShadowStatFs.registerStats(context.filesDir.absolutePath, 1_000, 500, 250)

        val payload = FeedbackEmailHelper.buildFeedbackPayload(
            context, "check storage", null, false)

        assertTrue("Storage must be reported as megabytes (250 KiB rounds to 0 MB)",
            payload.contains("Available Storage: 0 MB"))
    }

    @Test
    fun testCopyTextToClipboardCopiesText() {
        assertTrue(FeedbackEmailHelper.copyTextToClipboard(context, "copy me"))

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals("copy me", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
    }
}
