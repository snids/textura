// SPDX-License-Identifier: GPL-3.0-only
// MidiParser.kt (after Mutables' MidiParser)
// Turns a stream of raw MIDI bytes into complete messages, each with its time (System.nanoTime units).
// Handles running status, real-time bytes (clock, Start, Continue, Stop: passed on), song position, and SysEx (skipped).
package com.example.textura

class MidiParser(private val onMessage: (status: Int, data1: Int, data2: Int, timeNs: Long) -> Unit) {

    private var runningStatus = 0
    private var dataIndex = 0
    private var firstData = 0
    private var inSysex = false
    private var system = 0        // a system common message waiting for its data (0xF2 song position), 0 none

    fun feedAll(bytes: ByteArray, offset: Int, count: Int, timeNs: Long) {
        for (i in offset until offset + count) {
            feed(bytes[i].toInt() and 0xFF, timeNs)
        }
    }

    private fun feed(b: Int, t: Long) {
        if (b >= 0xF8) {
            // Real-time: clock (F8), Start (FA), Continue (FB), Stop (FC) go to the app; the rest is ignored.
            if (b == 0xF8 || b == 0xFA || b == 0xFB || b == 0xFC) onMessage(b, 0, 0, t)
            return
        }
        if (inSysex) {
            if (b == 0xF7) inSysex = false
            return
        }
        if (b == 0xF0) {
            inSysex = true
            runningStatus = 0
            return
        }
        if (b >= 0xF1) {
            runningStatus = 0
            system = if (b == 0xF2) b else 0
            dataIndex = 0
            return
        }
        if (b >= 0x80) {
            runningStatus = b
            system = 0
            dataIndex = 0
            return
        }
        if (system == 0xF2) {         // song position: two data bytes
            if (dataIndex == 0) {
                firstData = b
                dataIndex = 1
            } else {
                onMessage(0xF2, firstData, b, t)
                system = 0
                dataIndex = 0
            }
            return
        }
        if (runningStatus == 0) {
            return
        }

        val kind = runningStatus and 0xF0
        if (kind == 0xC0 || kind == 0xD0) {
            onMessage(runningStatus, b, -1, t) // one data byte
            return
        }

        if (dataIndex == 0) {
            firstData = b
            dataIndex = 1
        } else {
            onMessage(runningStatus, firstData, b, t)
            dataIndex = 0
        }
    }
}
