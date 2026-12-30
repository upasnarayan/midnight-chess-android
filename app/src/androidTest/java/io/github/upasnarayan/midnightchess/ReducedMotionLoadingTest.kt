package io.github.upasnarayan.midnightchess

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class ReducedMotionLoadingTest {
    @get:Rule val compose = createComposeRule(effectContext = object : MotionDurationScale {
        override val scaleFactor = 0f
    })

    @Test fun disabledSystemAnimationsShowStatusInsteadOfAFrozenSpinner() {
        compose.setContent { MaterialTheme { LoadingContent() } }
        compose.onNodeWithText("Loading game").assertIsDisplayed()
        compose.onNodeWithText("Restoring saved game").assertIsDisplayed()
        compose.onNodeWithTag("loading-spinner", useUnmergedTree = true).assertDoesNotExist()
    }
}
