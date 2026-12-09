// SPDX-License-Identifier: GPL-3.0-only
// MidiMonitor.kt
// What MIDI has arrived, for the screen: the last message, when each channel last played, the clock.
package com.example.textura

import android.os.SystemClock

object MidiMonitor {
    @Volatile
    var last: String = "nothing yet"
        private set

    // Per channel 0-15: when a note or CC last arrived (ms, uptime). Written on the MIDI threads, read by the screen.
    private val noteAt = LongArray(16)

    @Volatile
    private var clockAt = 0L

    @Volatile
    var transport: String = ""
        private set

    // Passes the message on to the synth, and notes it.
    fun receive(source: String, status: Int, data1: Int, data2: Int, timeNs: Long) {
        TexturaBridge.midi(status, data1, data2, timeNs)
        if (status == 0xF8) {
            clockAt = SystemClock.uptimeMillis()
            return
        }
        if (status >= 0xF0) {
            transport = when (status) {
                0xFA -> "Start"
                0xFB -> "Continue"
                0xFC -> "Stop"
                else -> transport
            }
            last = "$transport ($source)"
            return
        }
        val ch = (status and 0x0F) + 1
        last = when (status and 0xF0) {
            0x90 -> if (data2 > 0) "ch $ch note $data1 vel $data2" else "ch $ch note off"
            0x80 -> "ch $ch note off"
            0xB0 -> "ch $ch CC $data1 = $data2"
            0xC0 -> "ch $ch program ${data1 + 1}"
            0xD0 -> "ch $ch pressure"
            0xE0 -> "ch $ch pitch bend"
            else -> "ch $ch"
        } + " ($source)"
        noteAt[status and 0x0F] = SystemClock.uptimeMillis()
    }

    // Something arrived on channel (1-16) in the last 150 ms.
    fun recent(channel: Int): Boolean =
        channel in 1..16 && SystemClock.uptimeMillis() - noteAt[channel - 1] < 150

    // MIDI clock arrived in the last second.
    fun clockLive(): Boolean = SystemClock.uptimeMillis() - clockAt < 1000
}
