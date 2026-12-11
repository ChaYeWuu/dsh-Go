package io.github.ccch1mneyyy.dsh_app.phone

import io.github.ccch1mneyyy.dsh_app.phone.background.PhoneExecResult
import io.github.ccch1mneyyy.dsh_app.phone.background.PhoneRootPort
import org.json.JSONObject

/**
 * `/root`：以 root 身份执行设备上的任意 shell 命令。
 *
 * 唯一的上游约束是设置页里的独立开关（默认关闭）；打开后 agent 可直接执行命令，
 * 不再逐次确认。这是用户显式选择的授权方式。
 */
internal class RootShell(private val port: PhoneRootPort) {
    fun run(a: Args): ToolOutput {
        if (Thread.currentThread().isInterrupted) return failure("cancelled")
        if (!port.enabled()) return failure("rootUnavailable")
        if (!port.switchEnabled()) return failure("disabled")
        val command = a.str("command")?.trim().orEmpty()
        if (command.isEmpty()) return failure("invalidArguments", "reason=missingCommand")
        val timeout = if (a.provided("timeout_ms")) {
            (a.int("timeout_ms") ?: return failure("invalidArguments", "reason=badTimeout"))
                .coerceIn(MIN_TIMEOUT_MS, MAX_TIMEOUT_MS)
        } else {
            DEFAULT_TIMEOUT_MS
        }
        val receipt = port.execute(command, timeout)
        if (receipt.ok) return stdout(receipt)
        return failure(receipt.error.ifEmpty { "execUnavailable" }, receipt.detail)
    }

    private fun stdout(receipt: PhoneExecResult): ToolOutput {
        val fields = JSONObject().apply {
            put("stdout", receipt.stdout)
            put("stderr", receipt.stderr)
            put("uid", receipt.uid)
            receipt.exitCode?.let { put("exitCode", it) }
            put("timedOut", receipt.timedOut)
            put("truncated", receipt.truncated)
        }
        return ToolOutput(fields.toString())
    }

    private fun failure(code: String, detail: String? = null): ToolOutput =
        ToolOutput(failureText(code, detail), isError = true)

    companion object {
        const val MIN_TIMEOUT_MS = 1000
        // 与 background.FramedMuxSession 的 30 秒请求截止对齐：超过它会把通道判死。
        const val DEFAULT_TIMEOUT_MS = 10_000
        const val MAX_TIMEOUT_MS = 15_000

        fun failureText(code: String, detail: String? = null): String {
            val fields = JSONObject().apply {
                put("errorCode", code)
                if (detail != null) put("detail", detail)
            }
            return fields.toString()
        }
    }
}
