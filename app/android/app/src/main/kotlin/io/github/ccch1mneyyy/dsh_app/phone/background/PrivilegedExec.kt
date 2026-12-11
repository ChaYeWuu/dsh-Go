package io.github.ccch1mneyyy.dsh_app.phone.background

import android.os.Bundle
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 以 root 身份跑一条 `sh -c` 命令，回执由 [reply] / [failure] 封成 Bundle。
 *
 * [handle] 保证不抛异常、永远返回带 `ok` 的 Bundle：宿主的 mux 读线程拿到异常就是
 * 通道死亡，而一次命令失败只该让这一次调用失败。
 */
internal class PrivilegedExec {
    /** 写满就丢弃、总数封顶：命令卡住时不能拖住 mux 读线程。 */
    private class Sink(private val limit: Int) : java.io.OutputStream() {
        private val out = ByteArrayOutputStream()
        var truncated = false
            private set

        override fun write(b: Int) {
            if (out.size() < limit) out.write(b) else truncated = true
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            val room = (limit - out.size()).coerceAtLeast(0)
            if (room > 0) out.write(b, off, minOf(room, len))
            if (len > room) truncated = true
        }

        fun text(): String = out.toString(Charsets.UTF_8.name())
    }

    fun handle(request: Bundle): Bundle {
        val uid = android.os.Process.myUid()
        if (uid != 0) return failure("execNotRoot", "uid $uid")
        val command = (request.get(Proto.EXEC_COMMAND) as? String)?.trim().orEmpty()
        if (command.isEmpty()) return failure("invalidArguments", "reason=empty")
        if (request.getInt(Proto.EXEC_VERSION, 0) != Proto.EXEC_PROTOCOL_VERSION) {
            return failure("execUnsupported", "version ${Proto.EXEC_PROTOCOL_VERSION}")
        }
        if (command.length > MAX_COMMAND_CHARS) {
            return failure("invalidArguments", "reason=tooLong")
        }
        val timeout = request.getInt(Proto.EXEC_TIMEOUT_MS, 0).coerceIn(MIN_TIMEOUT_MS, MAX_TIMEOUT_MS)
        return synchronized(this) { run(command, timeout) }
    }

    private fun run(command: String, timeoutMs: Int): Bundle {
        // 直接 exec：不经过本进程的 sh，避免 shell 二次解析。
        val process = try {
            ProcessBuilder("/system/bin/sh", "-c", command)
                .redirectErrorStream(false)
                // 子进程不能继承 host 的 stdin，否则会和 mux 抢字节。
                .redirectInput(ProcessBuilder.Redirect.from(File("/dev/null")))
                .start()
        } catch (e: Exception) {
            return failure("execUnavailable", e.message)
        }
        val out = Sink(STREAM_LIMIT)
        val err = Sink(STREAM_LIMIT)
        val drains = listOf(
            Thread { pump(process.inputStream, out) },
            Thread { pump(process.errorStream, err) },
        )
        drains.forEach { it.start() }
        val finished = try {
            process.waitFor(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
        if (!finished) {
            process.destroyForcibly()
            process.waitFor(JOIN_MS, TimeUnit.MILLISECONDS)
        }
        drains.forEach {
            try {
                it.join(JOIN_MS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        val exit = if (finished) {
            try {
                process.exitValue()
            } catch (_: IllegalThreadStateException) {
                null
            }
        } else {
            null
        }
        return reply(
            uid = android.os.Process.myUid(),
            exitCode = exit,
            stdout = out.text(),
            stderr = err.text(),
            timedOut = !finished,
            truncated = out.truncated || err.truncated,
        )
    }

    private fun reply(
        uid: Int,
        exitCode: Int?,
        stdout: String,
        stderr: String,
        timedOut: Boolean,
        truncated: Boolean,
    ): Bundle = Bundle().apply {
        putBoolean(Proto.OK, true)
        putInt(Proto.EXEC_UID, uid)
        if (exitCode != null) putInt(Proto.EXEC_EXIT, exitCode)
        putString(Proto.EXEC_STDOUT, stdout)
        putString(Proto.EXEC_STDERR, stderr)
        putBoolean(Proto.EXEC_TIMED_OUT, timedOut)
        putBoolean(Proto.EXEC_TRUNCATED, truncated)
    }

    private fun failure(code: String, detail: String? = null): Bundle = Bundle().apply {
        putBoolean(Proto.OK, false)
        putString(Proto.ERROR, code)
        if (detail != null) putString(Proto.DETAIL, detail)
    }

    private fun pump(source: java.io.InputStream, sink: Sink) {
        try {
            val buf = ByteArray(8192)
            while (true) {
                val n = source.read(buf)
                if (n <= 0) break
                sink.write(buf, 0, n)
            }
        } catch (_: java.io.IOException) {
        }
    }

    companion object {
        const val STREAM_LIMIT = 16 * 1024
        const val MIN_TIMEOUT_MS = 100
        const val MAX_TIMEOUT_MS = 60_000
        const val MAX_COMMAND_CHARS = 4000
        private const val JOIN_MS = 2000L
    }
}
