package com.the412banner.odin3tools.core

import android.os.IBinder
import android.os.Parcel

/**
 * AYN's root service (/system/bin/pservice, binder "PServerBinder"), the one behind Settings > Run script as Root.
 * Read from the Odin's pservice: binder code 0 with a string array [command, "false"], the command runs as root via
 * popen and only the FIRST output line comes back. Each argument is copied into a 256-byte slot, so commands must stay
 * under 256 characters. pservice does not check who calls.
 */
object PServer {
    const val MAX_CMD = 250

    private fun binder(): Result<IBinder?> = runCatching {
        val sm = Class.forName("android.os.ServiceManager")
        sm.getMethod("getService", String::class.java).invoke(null, "PServerBinder") as IBinder?
    }

    /** Runs [cmd] as root through pservice; returns the first output line, or an error text starting with "ERROR:". */
    fun run(cmd: String): String {
        if (cmd.length > MAX_CMD) return "ERROR: command longer than $MAX_CMD characters"
        val r = binder()
        val b = r.getOrNull() ?: return "ERROR: PServerBinder not reachable" + (r.exceptionOrNull()?.let { " (${it.javaClass.simpleName}: ${it.message})" } ?: "")
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeStringArray(arrayOf(cmd, "false"))
            if (!b.transact(0, data, reply, 0)) return "ERROR: transact refused"
            String(reply.createByteArray() ?: ByteArray(0)).trimEnd()
        } catch (e: Exception) {
            "ERROR: ${e.javaClass.simpleName}: ${e.message}"
        } finally {
            data.recycle(); reply.recycle()
        }
    }
}
