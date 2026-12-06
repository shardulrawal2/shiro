package com.coderGtm.yantra.prefs

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.coderGtm.yantra.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class YantraPrefsTest {

    private lateinit var context: Context
    private lateinit var prefs: YantraPrefs

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(YantraPrefs.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        prefs = YantraPrefs(context)
    }

    @Test
    fun `all 26 yantraSP defaults match v11_1_0 specification`() {
        assertEquals(0, prefs.theme)
        assertEquals("Source Code Pro", prefs.font)
        assertEquals(16, prefs.fontSize)
        assertEquals("shiro", prefs.username)
        assertEquals("", prefs.userNamePrefix)
        assertFalse(prefs.fullScreen)
        assertTrue(prefs.defaultWallpaper)
        assertFalse(prefs.useSystemWallpaper)
        assertFalse(prefs.initCmdLog)
        assertEquals(0, prefs.appSortMode)
        assertFalse(prefs.hideKeyboardOnEnter)
        assertFalse(prefs.autoExecuteSecondary)
        assertFalse(prefs.showCwdInPrompt)
        assertTrue(prefs.showArrowKeys)
        assertEquals(42, prefs.arrowKeysSize)
        assertEquals("", prefs.swipeLeftCmd)
        assertEquals("", prefs.swipeRightCmd)
        assertEquals("https://news.google.com/", prefs.newsWebsite)
        assertEquals("/data/data/com.termux/files/usr/bin/", prefs.termuxCmdPath)
        assertEquals("/data/data/com.termux/files/home/", prefs.termuxCmdWorkDir)
        assertFalse(prefs.termuxCmdBackground)
        assertEquals(0, prefs.termuxCmdSessionAction)
        assertEquals("", prefs.appLockPswd)
        assertEquals("system", prefs.locale)
        assertFalse(prefs.disableBlinkingCursor)
        assertEquals(0L, prefs.numCommandsEntered)
        assertTrue(prefs.autoScrollOnOutput)
        assertEquals(0, prefs.shiroPetCount)
        assertEquals(0, prefs.snakeHighScore)
    }

    @Test
    fun `writes persist synchronously in yantraSP and increment counter works`() {
        prefs.theme = 7
        prefs.font = "JetBrains Mono"
        prefs.fontSize = 20
        prefs.username = "shardul"
        prefs.userNamePrefix = "[dev] "
        prefs.fullScreen = true
        prefs.defaultWallpaper = false
        prefs.useSystemWallpaper = true
        prefs.initCmdLog = true
        prefs.appSortMode = 1
        prefs.hideKeyboardOnEnter = true
        prefs.autoExecuteSecondary = true
        prefs.showCwdInPrompt = true
        prefs.showArrowKeys = false
        prefs.arrowKeysSize = 48
        prefs.swipeLeftCmd = "settings"
        prefs.swipeRightCmd = "list apps"
        prefs.newsWebsite = "https://news.ycombinator.com/"
        prefs.termuxCmdPath = "/data/data/com.termux/files/usr/bin/bash"
        prefs.termuxCmdWorkDir = "/sdcard"
        prefs.termuxCmdBackground = true
        prefs.termuxCmdSessionAction = 2
        prefs.appLockPswd = "hashed_value"
        prefs.locale = "en-US"
        prefs.disableBlinkingCursor = true

        assertEquals(1L, prefs.incrementNumOfCommandsEntered())
        assertEquals(2L, prefs.incrementNumOfCommandsEntered())

        val reloaded = YantraPrefs(context)
        assertEquals(7, reloaded.theme)
        assertEquals("JetBrains Mono", reloaded.font)
        assertEquals(20, reloaded.fontSize)
        assertEquals("shardul", reloaded.username)
        assertEquals("[dev] ", reloaded.userNamePrefix)
        assertTrue(reloaded.fullScreen)
        assertFalse(reloaded.defaultWallpaper)
        assertTrue(reloaded.useSystemWallpaper)
        assertTrue(reloaded.initCmdLog)
        assertEquals(1, reloaded.appSortMode)
        assertTrue(reloaded.hideKeyboardOnEnter)
        assertTrue(reloaded.autoExecuteSecondary)
        assertTrue(reloaded.showCwdInPrompt)
        assertFalse(reloaded.showArrowKeys)
        assertEquals(48, reloaded.arrowKeysSize)
        assertEquals("settings", reloaded.swipeLeftCmd)
        assertEquals("list apps", reloaded.swipeRightCmd)
        assertEquals("https://news.ycombinator.com/", reloaded.newsWebsite)
        assertEquals("/data/data/com.termux/files/usr/bin/bash", reloaded.termuxCmdPath)
        assertEquals("/sdcard", reloaded.termuxCmdWorkDir)
        assertTrue(reloaded.termuxCmdBackground)
        assertEquals(2, reloaded.termuxCmdSessionAction)
        assertEquals("hashed_value", reloaded.appLockPswd)
        assertEquals("en-US", reloaded.locale)
        assertTrue(reloaded.disableBlinkingCursor)
        assertEquals(2L, reloaded.numCommandsEntered)
    }

    @Test
    fun `omitted local properties default safely to empty strings`() {
        assertEquals("", BuildConfig.WEATHER_API_KEY)
        assertEquals("", BuildConfig.BACKUP_PASSWORD)
    }
}
