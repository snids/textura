// SPDX-License-Identifier: GPL-3.0-only
// Engine.kt
// Starts and stops the synth, keeps its state in a file, and runs the slow calls on a thread of their own.
package com.example.textura

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

object Engine {
    private const val TAG = "Textura"
    private const val STATE_FILE = "state.json"

    // One thread for every call that can take a while (starting, the state), in the order they were asked.
    private val control = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "textura-control") }
    private val main = Handler(Looper.getMainLooper())
    private var ticker: ScheduledFuture<*>? = null
    private var saver: ScheduledFuture<*>? = null

    // Who needs the sound: the screen, and the MIDI service while another app is connected to it.
    private var users = 0
    private var loaded = false

    // Runs on the control thread.
    fun post(task: () -> Unit) {
        control.execute {
            try {
                task()
            } catch (e: Throwable) {
                Log.e(TAG, "control task failed", e)
            }
        }
    }

    // Runs on the control thread, then hands its result to the UI thread.
    fun <T> post(task: () -> T, then: (T) -> Unit) {
        post {
            val result = task()
            main.post { then(result) }
        }
    }

    // A user needs the sound: start it (the first time, with the state left last time).
    @Synchronized
    fun acquire(context: Context) {
        users++
        if (users > 1) {
            return
        }
        val dir = context.applicationContext.filesDir
        post {
            val ok = TexturaBridge.start()
            Log.i(TAG, if (ok) "audio started" else "audio did not start")
            if (!loaded) {
                loaded = true
                Params.captureDefaults()       // (a fresh app's values: a double-tap's)
                val f = File(dir, STATE_FILE)
                if (f.exists()) {
                    val good = TexturaBridge.stateSet(f.readText())
                    Log.i(TAG, if (good) "state loaded" else "state file not usable: starting fresh")
                }
            }
        }
        // While audio is stopped, the writes are applied on these ticks; a stream that went quiet is noticed.
        ticker = control.scheduleWithFixedDelay({ TexturaBridge.pump() }, 10, 10, TimeUnit.MILLISECONDS)
        // The state, saved now and then (as well as when the screen and the MIDI service let go).
        saver = control.scheduleWithFixedDelay({ saveNow(dir) }, 60, 60, TimeUnit.SECONDS)
    }

    // A user is done: save, and stop the sound when nobody needs it.
    @Synchronized
    fun release(context: Context) {
        if (users == 0) {
            return
        }
        users--
        save(context)
        if (users == 0) {
            ticker?.cancel(false)
            ticker = null
            saver?.cancel(false)
            saver = null
            post { TexturaBridge.stop() }
        }
    }

    fun save(context: Context) {
        val dir = context.applicationContext.filesDir
        post { saveNow(dir) }
    }

    private var lastSaved: String? = null

    private fun saveNow(dir: File) {
        if (!loaded) return
        val data = TexturaBridge.stateGet() ?: return
        if (data == lastSaved) return
        val tmp = File(dir, "$STATE_FILE.tmp")
        tmp.writeText(data)
        if (tmp.renameTo(File(dir, STATE_FILE))) lastSaved = data
    }
}
