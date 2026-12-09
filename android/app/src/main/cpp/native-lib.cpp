// SPDX-License-Identifier: GPL-3.0-only
// The bridge between Kotlin (TexturaBridge.kt) and Textura's core (android/core/tx_android.h), and the audio stream
// (Oboe) that plays it. The stream runs at the tablet's own rate: the core computes at 44.1 kHz in 256-frame blocks,
// as the FM-1 does, and its own resampler (the desktop plugin's) converts.
#include <jni.h>
#include <android/log.h>
#include <oboe/Oboe.h>

#include <atomic>
#include <cstring>
#include <ctime>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

extern "C" {
#include "tx_android.h"
}

#define LOG_TAG "Textura"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

namespace {

class Callback : public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
public:
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream *, void *audioData, int32_t numFrames) override {
        txa_render(static_cast<float *>(audioData), static_cast<uint32_t>(numFrames));
        return oboe::DataCallbackResult::Continue;
    }

    // The stream was lost (headphones unplugged, another output chosen): open a new one.
    void onErrorAfterClose(oboe::AudioStream *, oboe::Result error) override;
};

std::shared_ptr<Callback> gCallback = std::make_shared<Callback>();
std::shared_ptr<oboe::AudioStream> gStream;
std::mutex gStreamLock;               // opening and closing the stream
std::atomic<bool> gWanted{false};     // the app wants sound
std::atomic<int32_t> gRate{0};        // the stream's rate, for the screen
std::atomic<int32_t> gBurst{0};

bool openStream() {
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
            ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
            ->setFormat(oboe::AudioFormat::Float)
            ->setChannelCount(oboe::ChannelCount::Stereo)
            ->setUsage(oboe::Usage::Media)
            ->setContentType(oboe::ContentType::Music)
            ->setDataCallback(gCallback)
            ->setErrorCallback(gCallback);
    std::shared_ptr<oboe::AudioStream> stream;
    oboe::Result r = builder.openStream(stream);
    if (r != oboe::Result::OK) {
        LOGW("could not open the audio stream: %s", oboe::convertToText(r));
        return false;
    }
    gStream = stream;
    gRate.store(gStream->getSampleRate());
    gBurst.store(gStream->getFramesPerBurst());
    if (txa_audio_start(static_cast<double>(gStream->getSampleRate())) != 0) {
        LOGW("the core cannot play at %d Hz", gStream->getSampleRate());
        gStream->close();
        gStream.reset();
        return false;
    }
    // Asks Android to keep the CPU fast enough for the audio callback (where the tablet supports it), rather than
    // running it slowly on a small core to save power.
    gStream->setPerformanceHintEnabled(true);
    r = gStream->requestStart();
    if (r != oboe::Result::OK) {
        LOGW("could not start the audio stream: %s", oboe::convertToText(r));
        gStream->close();
        gStream.reset();
        txa_audio_stop();
        return false;
    }
    LOGI("audio: %d Hz, burst %d frames, core latency %u frames", gRate.load(), gBurst.load(), txa_latency());
    return true;
}

void closeStream() {
    if (gStream) {
        gStream->requestStop();
        gStream->close();
        gStream.reset();
    }
    txa_audio_stop();
}

void Callback::onErrorAfterClose(oboe::AudioStream *, oboe::Result error) {
    LOGW("audio stream lost: %s", oboe::convertToText(error));
    // Reopened on a thread of its own: Oboe's own thread must return first.
    std::thread([] {
        std::lock_guard<std::mutex> lock(gStreamLock);
        gStream.reset();
        txa_audio_stop();
        if (gWanted.load()) {
            openStream();
        }
    }).detach();
}

jstring str(JNIEnv *env, const char *s) { return env->NewStringUTF(s ? s : ""); }

// What the screen reads: one copy of the core's latest snapshot, taken by snap() (the UI thread).
std::mutex gSnapLock;
txp_snap_t gSnap;
bool gSnapOk = false;

void putInts(JNIEnv *env, jintArray out, const std::vector<jint> &v) {
    jsize n = env->GetArrayLength(out);
    env->SetIntArrayRegion(out, 0, n < static_cast<jsize>(v.size()) ? n : static_cast<jsize>(v.size()), v.data());
}

}  // namespace

#define JNI(ret, name) extern "C" JNIEXPORT ret JNICALL Java_com_example_textura_TexturaBridge_##name

// ---- life ----

JNI(jboolean, start)(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lock(gStreamLock);
    if (txa_init() != 0) {
        LOGW("the core did not start");
        return false;
    }
    gWanted.store(true);
    if (!gStream) {
        openStream();
    }
    return gStream != nullptr;
}

JNI(void, stop)(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lock(gStreamLock);
    gWanted.store(false);
    closeStream();
}

JNI(jboolean, isRunning)(JNIEnv *, jobject) { return txa_audio_running() != 0; }
JNI(jint, deviceRate)(JNIEnv *, jobject) { return gRate.load(); }
JNI(jint, burst)(JNIEnv *, jobject) { return gBurst.load(); }
JNI(jint, latency)(JNIEnv *, jobject) { return static_cast<jint>(txa_latency()); }
JNI(void, pump)(JNIEnv *, jobject) { txa_pump(); }
JNI(jint, load)(JNIEnv *, jobject) { return txa_load(); }
JNI(jint, loadPeak)(JNIEnv *, jobject) { return txa_load_peak(); }
JNI(jint, dropped)(JNIEnv *, jobject) { return static_cast<jint>(txa_dropped()); }

// ---- writes ----

JNI(void, midi)(JNIEnv *, jobject, jint status, jint data1, jint data2, jlong timeNs) {
    txa_midi(static_cast<uint8_t>(status), static_cast<uint8_t>(data1 & 0x7F),
             static_cast<uint8_t>(data2 < 0 ? 0 : data2 & 0x7F), static_cast<int64_t>(timeNs));
}

JNI(void, param)(JNIEnv *, jobject, jint id, jint value) {
    txa_param(static_cast<uint32_t>(id), value);
}

JNI(void, event)(JNIEnv *, jobject, jint kind, jint a, jint v) {
    txa_event(kind, static_cast<uint32_t>(a), v);
}

JNI(void, saveUser)(JNIEnv *env, jobject, jint slot, jstring name) {
    const char *n = name ? env->GetStringUTFChars(name, nullptr) : nullptr;
    txa_save_user(slot, n ? n : "");
    if (n) env->ReleaseStringUTFChars(name, n);
}

JNI(void, allOff)(JNIEnv *, jobject) { txa_all_off(); }

// ---- the parameters (constant) ----

JNI(jint, paramCount)(JNIEnv *, jobject) { return static_cast<jint>(txa_nparams()); }

// id, hi, flags (1 scaled: a card, 2 a choice)
JNI(jintArray, paramInfo)(JNIEnv *env, jobject, jint i) {
    const txp_param_t *p = txa_param_at(static_cast<uint32_t>(i));
    jint v[3] = {p ? static_cast<jint>(p->id) : -1, p ? p->hi : 0, p ? (p->scaled ? 1 : 0) | (p->is_enum ? 2 : 0) : 0};
    jintArray a = env->NewIntArray(3);
    env->SetIntArrayRegion(a, 0, 3, v);
    return a;
}

JNI(jstring, paramName)(JNIEnv *env, jobject, jint i) {
    const txp_param_t *p = txa_param_at(static_cast<uint32_t>(i));
    return str(env, p ? p->name : "");
}

JNI(jstring, paramModule)(JNIEnv *env, jobject, jint i) {
    const txp_param_t *p = txa_param_at(static_cast<uint32_t>(i));
    return str(env, p ? p->module : "");
}

JNI(jstring, valueText)(JNIEnv *env, jobject, jint i, jint v) {
    char t[64];
    if (txa_value_text(static_cast<uint32_t>(i), v, t, sizeof t) != 0) {
        snprintf(t, sizeof t, "%d", static_cast<int>(v));
    }
    return str(env, t);
}

// ---- the catalogue (constant) ----

JNI(jint, familyCount)(JNIEnv *, jobject) { return txa_catalog()->nfam; }
JNI(jstring, familyName)(JNIEnv *env, jobject, jint f) {
    const txp_catalog_t *c = txa_catalog();
    return str(env, f >= 0 && f < c->nfam ? c->fam[f].name : "");
}
JNI(jint, familySize)(JNIEnv *, jobject, jint f) {
    const txp_catalog_t *c = txa_catalog();
    return f >= 0 && f < c->nfam ? c->fam[f].n : 0;
}
JNI(jstring, soundName)(JNIEnv *env, jobject, jint f, jint s) {
    const txp_catalog_t *c = txa_catalog();
    return str(env, f >= 0 && f < c->nfam && s >= 0 && s < c->fam[f].n ? c->fam[f].s[s].name : "");
}
JNI(jint, presetCount)(JNIEnv *, jobject) { return txa_catalog()->npr; }
JNI(jstring, presetName)(JNIEnv *env, jobject, jint i) {
    const txp_catalog_t *c = txa_catalog();
    return str(env, i >= 0 && i < c->npr ? c->pr[i] : "");
}
JNI(jint, categoryCount)(JNIEnv *, jobject) { return txa_catalog()->ncat; }
JNI(jstring, categoryName)(JNIEnv *env, jobject, jint i) {
    const txp_catalog_t *c = txa_catalog();
    return str(env, i >= 0 && i < c->ncat ? c->cat[i] : "");
}
JNI(jint, categoryStart)(JNIEnv *, jobject, jint i) {
    const txp_catalog_t *c = txa_catalog();
    return i >= 0 && i <= c->ncat ? c->cat_at[i] : 0;
}

// ---- what the app shows ----

// A fresh copy of the core's snapshot; its revision (moves on every change), -1 none yet.
JNI(jint, snap)(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lock(gSnapLock);
    gSnapOk = txa_snap(&gSnap) == 0;
    return gSnapOk ? static_cast<jint>(gSnap.rev & 0x7FFFFFFF) : -1;
}

// Every parameter's value now (the table's order).
JNI(void, values)(JNIEnv *env, jobject, jintArray out) {
    std::lock_guard<std::mutex> lock(gSnapLock);
    jsize n = env->GetArrayLength(out);
    std::vector<jint> v(static_cast<size_t>(n));
    for (jsize i = 0; i < n && i < static_cast<jsize>(TXP_NPARAM_MAX); i++) v[i] = gSnapOk ? gSnap.pv[i] : 0;
    putInts(env, out, v);
}

// A parameter's value as the app shows it now ("4.2 kHz"); "" none.
JNI(jstring, shownText)(JNIEnv *env, jobject, jint i) {
    std::lock_guard<std::mutex> lock(gSnapLock);
    char t[17];
    t[0] = 0;
    if (gSnapOk && i >= 0 && i < static_cast<jint>(TXP_NPARAM_MAX)) {
        memcpy(t, gSnap.ptx[i], 16);
        t[16] = 0;
    }
    return str(env, t);
}

// A lane: used, mute, ch, family, sound, engine, run, count, mod mask, pan now, dist now, stopped count, stopped active,
// cards, cards moved (mask), then each card's live value (8) and default (8).
JNI(void, lane)(JNIEnv *env, jobject, jint k, jintArray out) {
    std::lock_guard<std::mutex> lock(gSnapLock);
    std::vector<jint> v(31, 0);
    if (gSnapOk && k >= 0 && k < static_cast<jint>(TXP_LANES)) {
        const txp_ui_lane_t &l = gSnap.ui.lane[k];
        const txp_ui_cards_t &c = gSnap.ui.card[k];
        jint h[15] = {l.used, l.mute, l.ch, l.fi == 0xFF ? -1 : l.fi, l.si == 0xFF ? -1 : l.si,
                      l.eng == 0xFF ? -1 : l.eng, l.run, l.cnt, l.modm, l.lpan, l.ldist, l.mcnt, l.mact, c.n, c.mod};
        for (int i = 0; i < 15; i++) v[i] = h[i];
        for (int j = 0; j < 8; j++) {
            v[15 + j] = c.live[j];
            v[23 + j] = c.def[j];
        }
    }
    putInts(env, out, v);
}

JNI(jstring, laneSound)(JNIEnv *env, jobject, jint k) {
    std::lock_guard<std::mutex> lock(gSnapLock);
    return str(env, gSnapOk && k >= 0 && k < static_cast<jint>(TXP_LANES) ? gSnap.ui.lane[k].snd : "");
}

JNI(jstring, laneFamily)(JNIEnv *env, jobject, jint k) {
    std::lock_guard<std::mutex> lock(gSnapLock);
    return str(env, gSnapOk && k >= 0 && k < static_cast<jint>(TXP_LANES) ? gSnap.ui.lane[k].fam : "");
}

JNI(jstring, cardLabel)(JNIEnv *env, jobject, jint k, jint j) {
    std::lock_guard<std::mutex> lock(gSnapLock);
    if (!gSnapOk || k < 0 || k >= static_cast<jint>(TXP_LANES) || j < 0 || j >= static_cast<jint>(TXP_CARD_N)) {
        return str(env, "");
    }
    char t[10];
    memcpy(t, gSnap.ui.card[k].lab[j], 9);
    t[9] = 0;
    return str(env, t);
}

// The whole: lanes in use, edited, solo mask, scene (-1 none), landscape, user scenes saved (mask), selected lane,
// a lane plays, mute all, saving, undo, tempo x 10, output peak dB x 10, compressor reduction dB x 10, LFOs routed,
// effects changed since the load.
JNI(void, global)(JNIEnv *env, jobject, jintArray out) {
    std::lock_guard<std::mutex> lock(gSnapLock);
    std::vector<jint> v(16, 0);
    if (gSnapOk) {
        const txp_ui_snap_t &u = gSnap.ui;
        jint h[16] = {u.nlane, u.edited, u.solo, u.scene == 0xFF ? -1 : u.scene, u.land, u.user, u.sel, u.any_run,
                      u.mute_all, u.saving, u.undo, gSnap.tempo10, u.out_db10, u.comp_gr10, u.lfo_on, u.fx_yours};
        for (int i = 0; i < 16; i++) v[i] = h[i];
    }
    putInts(env, out, v);
}

JNI(jstring, presetLoaded)(JNIEnv *env, jobject) {
    std::lock_guard<std::mutex> lock(gSnapLock);
    return str(env, gSnapOk ? gSnap.ui.preset : "");
}

JNI(jstring, userName)(JNIEnv *env, jobject, jint n) {
    std::lock_guard<std::mutex> lock(gSnapLock);
    if (!gSnapOk || n < 0 || n >= static_cast<jint>(TXP_USER_N)) return str(env, "");
    char t[14];
    memcpy(t, gSnap.ui.uname[n], 13);
    t[13] = 0;
    return str(env, t);
}

// Each lane's engine events and peak (0 .. 255) since the last call.
JNI(void, activity)(JNIEnv *env, jobject, jintArray events, jintArray peaks) {
    uint32_t ev[TXA_LANES], pk[TXA_LANES];
    txa_activity(ev, pk);
    std::vector<jint> e(TXA_LANES), p(TXA_LANES);
    for (uint32_t k = 0; k < TXA_LANES; k++) {
        e[k] = static_cast<jint>(ev[k]);
        p[k] = static_cast<jint>(pk[k]);
    }
    putInts(env, events, e);
    putInts(env, peaks, p);
}

// ---- the state (JSON text) ----

JNI(jstring, stateGet)(JNIEnv *env, jobject) {
    std::unique_ptr<char[]> buf(new char[TXP_STATE_MAX]);
    if (txa_state_get(buf.get(), TXP_STATE_MAX) <= 0) {
        return nullptr;
    }
    return env->NewStringUTF(buf.get());
}

JNI(jboolean, stateSet)(JNIEnv *env, jobject, jstring json) {
    if (!json) {
        return false;
    }
    const char *j = env->GetStringUTFChars(json, nullptr);
    if (!j) {
        return false;
    }
    std::string copy(j);
    env->ReleaseStringUTFChars(json, j);
    return txa_state_set(copy.c_str()) == 0;
}
