package io.github.ccch1mneyyy.dsh_app.phone

import io.github.ccch1mneyyy.dsh_app.phone.background.PhoneExecReceipt
import io.github.ccch1mneyyy.dsh_app.phone.background.PhoneExecResult
import io.github.ccch1mneyyy.dsh_app.phone.background.PhoneRootPort
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

/** 真实 Core 与开关层；只有 root 通道是假件。 */
class RootShellTest {
    private class Fixture : AutoCloseable {
        val tasks = PhoneTasks()
        val log = ActionLog()
        var enabled = true
        var locked = false
        var channelLive = true
        var switchOn = true
        var executeError: String? = null
        val executes = mutableListOf<Pair<String, Int>>()
        val port = object : PhoneRootPort {
            override fun enabled(): Boolean = channelLive
            override fun switchEnabled(): Boolean = switchOn
            override fun execute(command: String, timeoutMs: Int): PhoneExecResult {
                executes += command to timeoutMs
                executeError?.let { return PhoneExecReceipt.failure(it, "root") }
                return PhoneExecReceipt.reply(
                    uid = 0, exitCode = 0, stdout = "ok", stderr = "",
                    timedOut = false, truncated = false,
                )
            }
            override fun status(): Map<String, Any?> = linkedMapOf("v" to 1, "enabled" to switchOn)
        }
        val env = object : PhoneEnv {
            override fun enabled() = this@Fixture.enabled
            override fun policies() = PhonePolicies()
            override fun isLocked() = locked
            override fun androidShell() = error("root_shell must not use android_shell")
            override fun rootShell() = port
            override fun gate() = error("root_shell must not ask")
            override fun driver(screen: PhoneScreen): PhoneDriver? = error("root_shell must not read a screen")
            override fun a11yState(): A11yState = error("root_shell must not require accessibility")
            override fun backgroundUnavailable(): String = error("root_shell must not use a display backend")
            override fun system(): SystemApi = error("root_shell must not resolve an application")
            override fun zone() = ZoneId.of("UTC")
            override fun notifyFix(kind: String) = error("root_shell must not request accessibility")
        }
        val core = PhoneCore(env, tasks, log)

        fun call(command: String = "id", extra: Map<String, Any?> = emptyMap()) =
            core.call(PhoneToolCatalog.ROOT_SHELL, mapOf("command" to command) + extra)

        override fun close() { core.worker.shutdown() }
    }

    private fun code(out: ToolOutput) = (Json.parse(out.text) as Map<*, *>)["errorCode"]

    @Test fun disabledUntilTheSwitchIsOn() {
        Fixture().use { f ->
            f.switchOn = false
            val out = f.call()
            assertTrue(out.isError)
            assertEquals("disabled", code(out))
            assertTrue(f.executes.isEmpty())
        }
    }

    @Test fun channelUnavailableWhenRootIsNotConnected() {
        Fixture().use { f ->
            f.channelLive = false
            val out = f.call()
            assertTrue(out.isError)
            assertEquals("rootUnavailable", code(out))
            assertTrue(f.executes.isEmpty())
        }
    }

    @Test fun commandsRunDirectlyWithoutPrompts() {
        Fixture().use { f ->
            val out = f.call("getprop ro.product.model")
            assertFalse(out.isError)
            val json = Json.parse(out.text) as Map<*, *>
            assertEquals("ok", json["stdout"])
            // Json 把整数解析成 Long。
            assertEquals(0L, json["exitCode"])
            assertEquals(0L, json["uid"])
            assertEquals("getprop ro.product.model", f.executes.single().first)
            // 未指定超时用默认值。
            assertEquals(RootShell.DEFAULT_TIMEOUT_MS, f.executes.single().second)
        }
    }

    @Test fun timeoutIsClampedIntoTheChannelSafeRange() {
        Fixture().use { f ->
            f.call(extra = mapOf("timeout_ms" to 500))
            f.call(extra = mapOf("timeout_ms" to 60_000))
            assertEquals(RootShell.MIN_TIMEOUT_MS, f.executes[0].second)
            assertEquals(RootShell.MAX_TIMEOUT_MS, f.executes[1].second)
        }
    }

    @Test fun channelFailureIsReportedVerbatim() {
        Fixture().use { f ->
            f.executeError = "execNotRoot"
            val out = f.call()
            assertTrue(out.isError)
            assertEquals("execNotRoot", code(out))
        }
    }

    @Test fun lockedStopsBeforeExecution() {
        Fixture().use { f ->
            f.locked = true
            val out = f.call()
            assertTrue(out.isError)
            assertEquals("locked", code(out))
            assertTrue(f.executes.isEmpty())
        }
    }

    @Test fun emptyCommandIsRejectedBeforeTheChannel() {
        Fixture().use { f ->
            val out = f.call("  ")
            assertTrue(out.isError)
            assertEquals("invalidArguments", code(out))
            assertTrue(f.executes.isEmpty())
        }
    }
}
