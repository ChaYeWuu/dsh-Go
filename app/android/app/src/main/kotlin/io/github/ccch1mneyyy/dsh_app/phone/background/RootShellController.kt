package io.github.ccch1mneyyy.dsh_app.phone.background

import android.content.Context
import android.os.Bundle

/**
 * root_shell 的独立开关（默认关）与通道适配。通道只取 BackgroundControl 已连接的 root，
 * 绝不在工具调用里拉起 su：拉起仍由不打扰模式的 root 入口负责。
 */
class RootShellController(
    context: Context,
    private val channel: () -> PrivilegedChannel?,
    private val rootStatus: () -> RootStatus,
) : PhoneRootPort {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Volatile private var enabled = prefs.getBoolean(K_ENABLED, false)

    override fun enabled(): Boolean = enabled

    override fun switchEnabled(): Boolean = enabled

    override fun execute(command: String, timeoutMs: Int): PhoneExecResult {
        val link = channel() ?: return PhoneExecReceipt.failure("rootDisconnected", "root")
        return try {
            PhoneExecReceipt.fromBundle(
                link.execute(Bundle().apply {
                    putString(Proto.OP, Proto.OP_EXEC)
                    putInt(Proto.EXEC_VERSION, Proto.EXEC_PROTOCOL_VERSION)
                    putString(Proto.EXEC_COMMAND, command)
                    putInt(Proto.EXEC_TIMEOUT_MS, timeoutMs)
                }),
            )
        } catch (_: Exception) {
            PhoneExecReceipt.failure("rootDisconnected", "root")
        }
    }

    override fun status(): Map<String, Any?> = linkedMapOf(
        "v" to 1,
        "enabled" to enabled,
        "root" to rootStatus().map(),
    )

    fun configure(enabled: Boolean): Map<String, Any?> {
        this.enabled = enabled
        prefs.edit().putBoolean(K_ENABLED, enabled).apply()
        return status()
    }

    companion object {
        const val PREFS = "root-shell-v1"
        const val K_ENABLED = "enabled"
    }
}
