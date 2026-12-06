package com.coderGtm.yantra.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.commands.core.AppLockGate
import com.coderGtm.yantra.ui.onboarding.OnboardingActivity
import com.coderGtm.yantra.ui.permissions.PermissionsActivity
import com.coderGtm.yantra.ui.settings.SettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase7UiScreensTest {

    @Test
    fun `onboarding completion sets onboardingCompleted and custom username`() {
        val app = ApplicationProvider.getApplicationContext<Context>() as YantraApplication
        app.prefs.resetToDefaults()
        assertFalse(app.prefs.onboardingCompleted)

        val controller = Robolectric.buildActivity(OnboardingActivity::class.java).setup()
        val activity = controller.get()
        activity.findViewById<android.widget.EditText>(com.coderGtm.yantra.R.id.onboardingUsernameInput)
            .setText("shardul")
        activity.findViewById<android.widget.Button>(com.coderGtm.yantra.R.id.onboardingFinishBtn)
            .performClick()

        assertTrue(app.prefs.onboardingCompleted)
        assertEquals("shardul", app.prefs.username)
        assertTrue(activity.isFinishing)
    }

    @Test
    fun `settings activity persists terminal flags and salted AppLock password`() {
        val app = ApplicationProvider.getApplicationContext<Context>() as YantraApplication
        app.prefs.resetToDefaults()

        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        activity.findViewById<android.widget.EditText>(com.coderGtm.yantra.R.id.settingsUsernameInput)
            .setText("shiro_dev")
        activity.findViewById<android.widget.CompoundButton>(com.coderGtm.yantra.R.id.settingsEinkCheck)
            .isChecked = true
        activity.findViewById<android.widget.CompoundButton>(com.coderGtm.yantra.R.id.settingsShowShiroCornerCheck)
            .isChecked = false
        activity.findViewById<android.widget.EditText>(com.coderGtm.yantra.R.id.settingsAppLockPinInput)
            .setText("8899")
        activity.findViewById<android.widget.Button>(com.coderGtm.yantra.R.id.settingsSaveBtn)
            .performClick()

        assertEquals("shiro_dev", app.prefs.username)
        assertTrue(app.prefs.disableBlinkingCursor)
        assertFalse(app.prefs.showShiroCorner)
        assertTrue(AppLockGate.verifyPassword("8899", app.prefs.appLockPswd))
        assertFalse(AppLockGate.verifyPassword("0000", app.prefs.appLockPswd))
    }

    @Test
    fun `permissions activity renders live status summary`() {
        val controller = Robolectric.buildActivity(PermissionsActivity::class.java).setup()
        val activity = controller.get()
        val summary = activity.findViewById<android.widget.TextView>(com.coderGtm.yantra.R.id.permissionsSummaryText).text.toString()
        assertTrue(summary.contains("Contacts"))
        assertTrue(summary.contains("Accessibility Lock"))
        assertTrue(summary.contains("Usage Stats"))
    }
}
