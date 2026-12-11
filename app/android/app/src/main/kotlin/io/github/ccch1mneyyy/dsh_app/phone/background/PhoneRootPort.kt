package io.github.ccch1mneyyy.dsh_app.phone.background

import android.os.Bundle

/**
 * `/root` 子通道的端口契约：由 `RootShell` 依赖（工具层），`RootShellController`
 * 实现（background 层）。分开是为了让后台连接状态与工具语义解耦，测试两端都能替身。
 */
interface PhoneRootPort {
    /** 后台通道是否已就绪（root 连接活着）。 */
    fun enabled(): Boolean

    /** 是否允许 /root 工具执行命令；关闭时调用被拒，且不发通道请求。 */
    fun switchEnabled(): Boolean

    /** 执行一条命令；返回目标端回执。 */
    fun execute(command: String, timeoutMs: Int): PhoneExecResult

    /** 设置页的状态快照。 */
    fun status(): Map<String, Any?>
}

/**
 * 一次 root 执行的回执。纯数据：Bundle 只出现在 [PhoneExecReceipt.fromBundle] 一处，
 * 本地 JVM 单测里 Bundle 是桩，不能拿来做断言。
 */
data class PhoneExecResult(
    val ok: Boolean,
    val error: String = "",
    val detail: String? = null,
    val uid: Int = 0,
    val exitCode: Int? = null,
    val stdout: String = "",
    val stderr: String = "",
    val timedOut: Boolean = false,
    val truncated: Boolean = false,
)

/** 回执构造与 Bundle 解码；成功失败都从这里走。 */
object PhoneExecReceipt {
    fun reply(
        uid: Int,
        exitCode: Int?,
        stdout: String,
        stderr: String,
        timedOut: Boolean,
        truncated: Boolean,
    ): PhoneExecResult = PhoneExecResult(
        ok = true,
        uid = uid,
        exitCode = exitCode,
        stdout = stdout,
        stderr = stderr,
        timedOut = timedOut,
        truncated = truncated,
    )

    fun failure(code: String, backend: String? = null): PhoneExecResult =
        PhoneExecResult(ok = false, error = code, detail = backend)

    fun fromBundle(receipt: Bundle): PhoneExecResult {
        if (!receipt.getBoolean(Proto.OK)) {
            return failure(
                receipt.getString(Proto.ERROR).orEmpty().ifEmpty { "execUnavailable" },
                receipt.getString(Proto.DETAIL),
            )
        }
        return PhoneExecResult(
            ok = true,
            uid = receipt.getInt(Proto.EXEC_UID),
            exitCode = if (receipt.containsKey(Proto.EXEC_EXIT)) receipt.getInt(Proto.EXEC_EXIT) else null,
            stdout = receipt.getString(Proto.EXEC_STDOUT).orEmpty(),
            stderr = receipt.getString(Proto.EXEC_STDERR).orEmpty(),
            timedOut = receipt.getBoolean(Proto.EXEC_TIMED_OUT),
            truncated = receipt.getBoolean(Proto.EXEC_TRUNCATED),
        )
    }
}
