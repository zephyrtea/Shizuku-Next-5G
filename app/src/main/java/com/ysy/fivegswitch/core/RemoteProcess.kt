package com.ysy.fivegswitch.core

import android.os.ParcelFileDescriptor
import moe.shizuku.server.IRemoteProcess
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit

internal class RemoteProcess(private val p: IRemoteProcess) : Process() {
    private val input: InputStream = ParcelFileDescriptor.AutoCloseInputStream(p.inputStream)
    private val error: InputStream = ParcelFileDescriptor.AutoCloseInputStream(p.errorStream)
    private val output: OutputStream = ParcelFileDescriptor.AutoCloseOutputStream(p.outputStream)

    override fun getOutputStream(): OutputStream = output
    override fun getInputStream(): InputStream = input
    override fun getErrorStream(): InputStream = error

    override fun waitFor(): Int {
        return try {
            while (p.alive()) {
                try {
                    Thread.sleep(30L)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return -1
                }
            }
            exitValue()
        } catch (_: Throwable) {
            -1
        }
    }

    override fun waitFor(timeout: Long, unit: TimeUnit): Boolean {
        val deadline = System.currentTimeMillis() + unit.toMillis(timeout)
        while (System.currentTimeMillis() < deadline) {
            try {
                if (!p.alive()) return true
                Thread.sleep(30L)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return !p.alive()
            } catch (_: Throwable) {
            }
        }
        return false
    }

    override fun exitValue(): Int = try { p.exitValue() } catch (_: Throwable) { -1 }
    override fun destroy() { try { p.destroy() } catch (_: Throwable) {} }
}
