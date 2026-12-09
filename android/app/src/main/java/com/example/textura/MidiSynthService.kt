// SPDX-License-Identifier: GPL-3.0-only
// MidiSynthService.kt
// The synth as a MIDI device other apps (MidiSeq) can play: "Textura Synth". Lane n listens on channel n at first;
// MIDI clock, Start and Stop reach the app's clock follower.
package com.example.textura

import android.media.midi.MidiDeviceService
import android.media.midi.MidiReceiver

class MidiSynthService : MidiDeviceService() {

    private val receiver = object : MidiReceiver() {
        private val parser = MidiParser { status, data1, data2, time -> MidiMonitor.receive("app", status, data1, data2, time) }

        override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
            parser.feedAll(msg, offset, count, timestamp)
        }
    }

    override fun onCreate() {
        super.onCreate()
        Engine.acquire(this)
    }

    override fun onDestroy() {
        TexturaBridge.allOff()
        Engine.release(this)
        super.onDestroy()
    }

    override fun onGetInputPortReceivers(): Array<MidiReceiver> = arrayOf(receiver)
}
