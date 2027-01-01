package io.github.upasnarayan.midnightchess

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ControlLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun measuredFitBoundariesPreserveNormalGridsAndRejectInsufficientHeight() {
        lateinit var profiles: List<List<ControlCandidate>>
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                MaterialTheme {
                    profiles = listOf(344.dp, 584.dp, 784.dp).map { controlCandidates(it, landscape = false) } +
                        listOf(controlCandidates(284.dp, landscape = true))
                }
            }
        }
        compose.runOnIdle {
            for (candidates in profiles) {
                assertFalse("Normal profiles must never introduce two columns", candidates.any { it.layout.twoColumns })
                for (candidate in candidates) {
                    if (!candidate.labelsFit) continue
                    assertEquals(ControlLayout(true, false, false),
                        chooseControlLayout(listOf(candidate), candidate.requiredHeight - 1))
                    for (budget in candidate.requiredHeight..candidate.requiredHeight + 1)
                        assertEquals(candidate.layout, chooseControlLayout(listOf(candidate), budget))
                }
            }
            val tablet = profiles[1]
            // Reproduce the 600dp tablet's 298dp budget against a 304dp control envelope.
            val envelope = listOf(tablet[0].copy(requiredHeight = 304), tablet[1])
            for (budget in listOf(298, 303))
                assertEquals(ControlLayout(false, true, false), chooseControlLayout(envelope, budget))
            for (budget in listOf(304, 305))
                assertEquals(ControlLayout(false, true, true), chooseControlLayout(envelope, budget))
        }
    }

    @Test fun exceptionallyNarrowGridNeedsBothLabelWidthAndHeightToFit() {
        lateinit var narrow: List<ControlCandidate>
        lateinit var tooNarrow: List<ControlCandidate>
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                MaterialTheme {
                    narrow = controlCandidates(180.dp, landscape = false)
                    tooNarrow = controlCandidates(100.dp, landscape = false)
                }
            }
        }
        compose.runOnIdle {
            val candidate = narrow.single { it.layout.twoColumns }
            assertTrue(candidate.labelsFit)
            assertFalse(chooseControlLayout(narrow, candidate.requiredHeight - 1).allActions)
            for (budget in candidate.requiredHeight..candidate.requiredHeight + 1)
                assertEquals(candidate.layout, chooseControlLayout(narrow, budget))
            assertFalse(chooseControlLayout(tooNarrow, 2000).allActions)
        }
    }
}
