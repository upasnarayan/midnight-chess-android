package io.github.upasnarayan.midnightchess

import android.content.pm.ApplicationInfo
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import java.io.FileInputStream
import org.junit.Assert.assertFalse
import org.junit.Test

class ReleaseOptimizationTest {
    @Test fun optimizedAppPlaysWithStockfishAndRestoresAfterProcessDeath() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.uiAutomation
        val app = "io.github.upasnarayan.midnightchess"
        @Suppress("DEPRECATION")
        val info = instrumentation.context.packageManager.getApplicationInfo(app, 0)
        assertFalse(info.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)

        fun shell(command: String): String = automation.executeShellCommand(command).use { descriptor ->
            FileInputStream(descriptor.fileDescriptor).bufferedReader().use { it.readText() }
        }
        fun nodes(): List<AccessibilityNodeInfo> {
            val result = mutableListOf<AccessibilityNodeInfo>()
            fun visit(node: AccessibilityNodeInfo) {
                result.add(node)
                for (index in 0 until node.childCount) node.getChild(index)?.let(::visit)
            }
            automation.rootInActiveWindow?.let(::visit)
            return result
        }
        fun waitUntil(label: String, timeout: Long = 20000, condition: () -> Boolean) {
            val deadline = SystemClock.elapsedRealtime() + timeout
            while (!condition()) {
                check(SystemClock.elapsedRealtime() < deadline) {
                    "Timed out waiting for $label: " +
                        nodes().mapNotNull { it.contentDescription?.toString() }.take(12)
                }
                SystemClock.sleep(100)
            }
        }
        fun hasDescription(prefix: String) =
            nodes().any { it.contentDescription?.toString()?.startsWith(prefix) == true }
        fun click(description: String) {
            val bounds = Rect()
            waitUntil(description) {
                val node = nodes().firstOrNull {
                    it.contentDescription?.toString()?.startsWith(description) == true && it.isEnabled
                }
                node?.getBoundsInScreen(bounds)
                node != null && !bounds.isEmpty
            }
            shell("input tap ${bounds.centerX()} ${bounds.centerY()}")
        }
        fun start() {
            check("Error" !in shell("am start -W -n $app/.MainActivity"))
            waitUntil("game startup") { hasDescription("e2, White pawn") || hasDescription("e4, White pawn") }
        }

        check(shell("pm clear $app").trim() == "Success")
        start()
        try {
            click("e2, White pawn")
            click("e4, empty, legal destination")
            val trail = Regex("Black's last move [a-h][1-8] to [a-h][1-8]")
            var reply = ""
            waitUntil("Stockfish reply") {
                reply = nodes().firstNotNullOfOrNull {
                    trail.find(it.contentDescription?.toString().orEmpty())?.value
                }.orEmpty()
                reply.isNotEmpty() && hasDescription("e4, White pawn")
            }
            SystemClock.sleep(1000)
            shell("am force-stop $app")
            start()
            waitUntil("restored game and computer move trail") {
                hasDescription("e4, White pawn") &&
                    nodes().count { reply in it.contentDescription?.toString().orEmpty() } == 2
            }
        } finally {
            shell("am force-stop $app")
        }
    }
}
