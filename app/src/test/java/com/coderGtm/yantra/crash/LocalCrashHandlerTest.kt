package com.coderGtm.yantra.crash

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalCrashHandlerTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        LocalCrashHandler.clearPendingCrash(context)
    }

    @Test
    fun `write read and clear pending_crash_json locally`() {
        assertNull(LocalCrashHandler.readPendingCrash(context))

        val file = LocalCrashHandler.writeCrashReport(
            context = context,
            threadName = "main",
            throwable = IllegalStateException("Boom in Shiro"),
            timestampMs = 123_456L,
        )
        assertTrue(file.exists())

        val report = LocalCrashHandler.readPendingCrash(context)
        assertNotNull(report)
        assertEquals("java.lang.IllegalStateException", report!!.exceptionClass)
        assertEquals("Boom in Shiro", report.message)
        assertTrue(report.stackTrace.contains("IllegalStateException"))

        LocalCrashHandler.clearPendingCrash(context)
        assertNull(LocalCrashHandler.readPendingCrash(context))
    }
}
