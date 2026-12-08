package com.coderGtm.yantra.terminal

import android.content.Context
import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.test.core.app.ApplicationProvider
import com.coderGtm.yantra.MainActivity
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.apps.AppBlock
import com.coderGtm.yantra.apps.AppRepository
import com.coderGtm.yantra.commands.ParsedCommandAST
import com.coderGtm.yantra.commands.ShiroLoadingIndicator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainActivityTerminalTest {

    private fun awaitCommands(activity: MainActivity) {
        val deadline = System.currentTimeMillis() + 5_000L
        while (activity.activeCommandJob?.isActive == true && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `default prompt renders shiro format and cmdInput enforces IME_ACTION_SEND`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        assertEquals("\$shiro> ", activity.binding.promptText.text.toString())
        val imeAction = activity.binding.cmdInput.imeOptions and EditorInfo.IME_MASK_ACTION
        assertEquals(EditorInfo.IME_ACTION_SEND, imeAction)
        val isMultilineType = (activity.binding.cmdInput.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        assertFalse(isMultilineType)
    }

    @Test
    fun `pressing IME_ACTION_SEND executes command and clears input`() {
        val app = ApplicationProvider.getApplicationContext<Context>() as YantraApplication
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        val startCount = app.prefs.numCommandsEntered
        activity.binding.cmdInput.setText("help")
        activity.binding.cmdInput.onEditorAction(EditorInfo.IME_ACTION_SEND)
        awaitCommands(activity)

        assertEquals(startCount + 1L, app.prefs.numCommandsEntered)
        assertEquals("", activity.binding.cmdInput.text.toString())
    }

    @Test
    fun `pressing KEYCODE_ENTER executes command and clears input`() {
        val app = ApplicationProvider.getApplicationContext<Context>() as YantraApplication
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        val startCount = app.prefs.numCommandsEntered
        activity.binding.cmdInput.setText("echo shiro")
        activity.binding.cmdInput.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
        awaitCommands(activity)

        assertEquals(startCount + 1L, app.prefs.numCommandsEntered)
        assertEquals("", activity.binding.cmdInput.text.toString())
    }

    @Test
    fun `inserting newline into cmdInput triggers execution and leaves zero newlines`() {
        val app = ApplicationProvider.getApplicationContext<Context>() as YantraApplication
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        val startCount = app.prefs.numCommandsEntered
        activity.binding.cmdInput.setText("echo test\n")
        awaitCommands(activity)

        assertEquals(startCount + 1L, app.prefs.numCommandsEntered)
        assertEquals("", activity.binding.cmdInput.text.toString())
        assertFalse(activity.binding.cmdInput.text.toString().contains('\n'))
    }

    @Test
    fun `submit clears cmdInput text and active IME composing spans`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        val editable = activity.binding.cmdInput.editableText
        editable.append("launch spot")
        BaseInputConnection.setComposingSpans(editable)
        assertTrue(BaseInputConnection.getComposingSpanEnd(editable) > 0)

        activity.submitCommandFromInput()
        awaitCommands(activity)

        assertEquals("", activity.binding.cmdInput.text.toString())
        assertEquals(-1, BaseInputConnection.getComposingSpanStart(activity.binding.cmdInput.editableText))
        assertEquals(-1, BaseInputConnection.getComposingSpanEnd(activity.binding.cmdInput.editableText))
    }

    @Test
    fun `autoExecuteSecondary replaces partial token without duplication and submits`() {
        val app = ApplicationProvider.getApplicationContext<Context>() as YantraApplication
        app.prefs.autoExecuteSecondary = true
        app.appRepository.setAppsForTest(
            listOf(
                AppBlock(
                    id = 1L,
                    packageName = "com.spotify.music",
                    activityName = "com.spotify.music.MainActivity",
                    appLabel = "Spotify",
                    normalizedLabel = "spotify",
                    categoryLabel = "Audio",
                    profileSerial = 0L,
                    isWorkProfile = false,
                    isPrivateSpace = false,
                    isPinnedShortcut = false,
                    shortcutId = "",
                    launchCount = 0,
                    lastLaunchedAt = 0L,
                    isHidden = false,
                ),
            ),
            AppRepository.SORT_ALPHABETICAL,
        )

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val startCount = app.prefs.numCommandsEntered

        activity.binding.cmdInput.setText("launch spo")
        val chip = SuggestionChip(
            displayLabel = "Spotify",
            insertionToken = "Spotify",
            kind = SuggestionKind.SECONDARY_APP,
            overrideLastWord = true,
        )
        activity.handleSuggestionChipTapped(chip)
        awaitCommands(activity)

        assertEquals(startCount + 1L, app.prefs.numCommandsEntered)
        assertEquals("", activity.binding.cmdInput.text.toString())
    }

    @Test
    fun `history arrow buttons traverse recent commands and down clears at -1`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        activity.binding.cmdInput.setText("echo one")
        activity.submitCommandFromInput()
        awaitCommands(activity)

        activity.binding.cmdInput.setText("echo two")
        activity.submitCommandFromInput()
        awaitCommands(activity)

        activity.binding.upBtn.performClick()
        assertEquals("echo two", activity.binding.cmdInput.text.toString())

        activity.binding.upBtn.performClick()
        assertEquals("echo one", activity.binding.cmdInput.text.toString())

        activity.binding.downBtn.performClick()
        assertEquals("echo two", activity.binding.cmdInput.text.toString())

        activity.binding.downBtn.performClick()
        assertEquals("", activity.binding.cmdInput.text.toString())
    }

    @Test
    fun `console buffer strictly caps at 500 rows`() {
        val buffer = ConsoleBuffer()
        for (i in 1..550) {
            buffer.append("line $i", ConsoleOutputMode.STDOUT)
        }
        val lines = buffer.snapshot()
        assertEquals(500, lines.size)
        assertEquals("line 51", lines.first().text)
        assertEquals("line 550", lines.last().text)
    }

    @Test
    fun `console buffer replaces shiro loading placeholder cleanly in place`() {
        val buffer = ConsoleBuffer()
        buffer.append("\$shiro> weather", ConsoleOutputMode.COMMAND_ECHO)
        val ast = ParsedCommandAST("weather", "weather", "weather", emptyMap(), emptyList(), "")
        val base = ShiroLoadingIndicator.loadingBaseFor(ast)!!
        assertEquals("\uD83D\uDC3E Shiro is sniffing the skies", base)
        assertEquals(
            "\uD83D\uDC3E Shiro is sniffing the skies...",
            ShiroLoadingIndicator.formatFrame(base, 0, staticMode = true),
        )

        val (loadingId, pending) = buffer.appendReturningId(
            text = ShiroLoadingIndicator.formatFrame(base, 1, staticMode = false),
            mode = ConsoleOutputMode.WARNING,
            isItalic = true,
        )
        assertEquals(2, pending.size)

        val replaced = buffer.replaceLine(
            loadingId,
            listOf(
                ConsoleLine(0L, "Tokyo: 18C Clear", ConsoleOutputMode.STDOUT),
                ConsoleLine(0L, "+ Humidity 45%", ConsoleOutputMode.SUCCESS),
            ),
        )
        assertEquals(3, replaced.size)
        assertEquals("\$shiro> weather", replaced[0].text)
        assertEquals("Tokyo: 18C Clear", replaced[1].text)
        assertFalse(replaced.any { it.text.contains("sniffing") })
    }

    @Test
    fun `focusInputAndShowKeyboard focuses cmdInput cleanly`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        activity.binding.cmdInput.clearFocus()
        activity.focusInputAndShowKeyboard()
        assertTrue(activity.binding.cmdInput.isFocused)
    }

    @Test
    fun `typing new query scrolls suggestions bar back to leftmost top match`() {
        val app = ApplicationProvider.getApplicationContext<Context>() as YantraApplication
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val rv = activity.binding.suggestionsRecyclerView
        val lm = rv.layoutManager as LinearLayoutManager
        repeat(40) {
            shadowOf(Looper.getMainLooper()).idle()
            if ((rv.adapter?.itemCount ?: 0) >= 8) return@repeat
            Thread.sleep(25L)
        }
        shadowOf(Looper.getMainLooper()).idle()

        app.appRepository.setAppsForTest(
            listOf(
                "Alpha", "Beta", "Gamma", "Spotify", "Chrome", "Camera", "Notes", "Calendar",
            ).mapIndexed { idx, name ->
                AppBlock(
                    id = idx.toLong() + 1,
                    packageName = "com.example.${name.lowercase()}",
                    activityName = "Main",
                    appLabel = name,
                    normalizedLabel = AppBlock.normalizeLabel(name),
                    categoryLabel = "Tools",
                    profileSerial = 0L,
                    isWorkProfile = false,
                    isPrivateSpace = false,
                    isPinnedShortcut = false,
                    shortcutId = "",
                    launchCount = 0,
                    lastLaunchedAt = 0L,
                    isHidden = false,
                )
            },
            AppRepository.SORT_ALPHABETICAL,
        )
        repeat(15) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(15L)
        }
        shadowOf(Looper.getMainLooper()).idle()

        val wSpec = android.view.View.MeasureSpec.makeMeasureSpec(320, android.view.View.MeasureSpec.EXACTLY)
        val hSpec = android.view.View.MeasureSpec.makeMeasureSpec(120, android.view.View.MeasureSpec.EXACTLY)
        rv.measure(wSpec, hSpec)
        rv.layout(0, 0, 320, 120)
        lm.scrollToPositionWithOffset(6, 0)
        rv.measure(wSpec, hSpec)
        rv.layout(0, 0, 320, 120)
        org.junit.Assert.assertTrue(
            "Expected scrolled offset > 0 before typing (count=${rv.adapter?.itemCount}, first=${lm.findFirstVisibleItemPosition()})",
            lm.findFirstVisibleItemPosition() > 0,
        )

        activity.binding.cmdInput.setText("launch spo")
        shadowOf(Looper.getMainLooper()).idleFor(80L, java.util.concurrent.TimeUnit.MILLISECONDS)
        repeat(40) {
            shadowOf(Looper.getMainLooper()).idle()
            if ((rv.adapter?.itemCount ?: 0) == 1) return@repeat
            Thread.sleep(25L)
        }
        shadowOf(Looper.getMainLooper()).idle()
        rv.measure(wSpec, hSpec)
        rv.layout(0, 0, 320, 120)

        assertEquals(1, rv.adapter?.itemCount)
        assertEquals(0, lm.findFirstVisibleItemPosition())
    }
}
