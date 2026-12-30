package io.github.upasnarayan.midnightchess

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.Before
import org.junit.After
import android.provider.Settings
import androidx.test.platform.app.InstrumentationRegistry

class ReducedMotionLoadingTest {
    @get:Rule val compose = createComposeRule()
    private var originalAnimatorScale: String? = null

    @Before fun disableSystemAnimations() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        originalAnimatorScale = Settings.Global.getString(
            instrumentation.targetContext.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE)
        instrumentation.uiAutomation.adoptShellPermissionIdentity("android.permission.WRITE_SECURE_SETTINGS")
        Settings.Global.putFloat(instrumentation.targetContext.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    @After fun restoreSystemAnimations() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        try {
            Settings.Global.putString(instrumentation.targetContext.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE, originalAnimatorScale)
        } finally { instrumentation.uiAutomation.dropShellPermissionIdentity() }
    }

    @Test fun disabledSystemAnimationsShowStatusInsteadOfAFrozenSpinner() {
        compose.setContent { MaterialTheme { LoadingContent() } }
        compose.onNodeWithText("Loading game").assertIsDisplayed()
        compose.onNodeWithText("Restoring saved game").assertIsDisplayed()
        compose.onNodeWithTag("loading-spinner", useUnmergedTree = true).assertDoesNotExist()
    }
}
