package app.tumplanner.ui.lectures

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.concurrent.thread

/**
 * Pitch-corrected audio for the desktop player, via libmpv in audio-only mode (`vid=no`, no render context — the
 * render API's software video path is not used). JavaFX Media plays the video muted; libmpv plays the same stream
 * with `speed` set to the playback rate, and mpv's `audio-pitch-correction` (on by default) time-stretches the
 * audio, so the voice keeps its pitch at any speed. The stream URL goes through [HttpsProxy] because the bundled
 * libmpv is built without TLS and cannot open https itself.
 *
 * [positionSec] tracks mpv's audio position so the caller can re-sync the two players when they drift apart.
 */
internal class MpvAudio(
    url: String,
    private val startSec: Double,
    rate: Float,
) : VideoPlayer {
    private val playUrl = HttpsProxy.wrap(url)

    @Volatile
    var positionSec = 0.0
        private set

    @Volatile
    var error: String? = null
        private set

    @Volatile
    private var handle: Pointer? = null

    @Volatile
    private var running = true

    private val thread =
        thread(start = true, isDaemon = true, name = "mpv-audio") {
            runCatching { run(rate) }.onFailure { error = it.message ?: "mpv failed to start" }
        }

    private fun run(initialRate: Float) {
        val lib = sharedLib
        libRef = lib
        val h = lib.mpv_create() ?: error("mpv_create failed")
        val options =
            listOf(
                "terminal" to "no",
                "msg-level" to "all=no",
                "osc" to "no",
                "input-default-bindings" to "no",
                "ytdl" to "no",
                "vid" to "no",
                "audio-pitch-correction" to "yes",
            )
        for ((k, v) in options) {
            lib.mpv_set_option_string(h, k, v)
        }
        check(lib.mpv_initialize(h) >= 0) { "mpv_initialize failed" }
        handle = h
        lib.mpv_command(h, arrayOf("loadfile", playUrl, "replace"))
        lib.mpv_set_property_string(h, "speed", initialRate.toString())
        var lastPoll = 0L
        while (running) {
            val ev = lib.mpv_wait_event(h, 0.05)
            when (ev?.getInt(0)) {
                EVENT_SHUTDOWN -> running = false
                EVENT_END_FILE -> {
                    // reason and error live in the event's data (mpv_event_end_file), not in the event header.
                    val data = ev.getPointer(16)
                    val err = data?.getInt(4) ?: 0
                    if (err < 0) error = lib.mpv_error_string(err) ?: "audio playback failed"
                }
                EVENT_FILE_LOADED -> {
                    error = null
                    if (startSec > 0) lib.mpv_command(h, arrayOf("seek", startSec.toString(), "absolute"))
                }
            }
            val now = System.nanoTime()
            if (now - lastPoll >= POLL_NS) {
                lastPoll = now
                val p = lib.mpv_get_property_string(h, "time-pos")
                if (p != null) {
                    try {
                        positionSec = p.getString(0).toDoubleOrNull() ?: 0.0
                    } finally {
                        lib.mpv_free(p)
                    }
                }
            }
        }
        lib.mpv_terminate_destroy(h)
        handle = null
    }

    // Commands only touch mpv while it runs; dispose flips running under this lock, so no command can hit a
    // destroyed handle (a use-after-free crash). libRef is set by the mpv thread, so the UI thread never loads
    // the library itself — before the first command there is nothing to command anyway (the initial rate is
    // applied in run()).
    private val cmdLock = Any()

    @Volatile
    private var libRef: MpvLib? = null

    private fun cmd(block: (MpvLib, Pointer) -> Unit) {
        synchronized(cmdLock) {
            val h = handle
            val l = libRef
            if (running && h != null && l != null) block(l, h)
        }
    }

    override fun play() = cmd { l, h -> l.mpv_set_property_string(h, "pause", "no") }

    override fun pause() = cmd { l, h -> l.mpv_set_property_string(h, "pause", "yes") }

    override fun seek(sec: Double) = cmd { l, h -> l.mpv_command(h, arrayOf("seek", sec.toString(), "absolute")) }

    /** mpv's `speed`: time-stretches the audio (pitch stays) and plays it faster. */
    fun rate(r: Float) = cmd { l, h -> l.mpv_set_property_string(h, "speed", r.toString()) }

    fun dispose() {
        synchronized(cmdLock) { running = false }
        thread.join(2_000)
    }

    /** The library is loaded once and shared by all players; loading it twice would duplicate its global state. */
    private object LibHolder {
        val lib: MpvLib by lazy { loadLibmpv() }
    }

    private val sharedLib: MpvLib get() = LibHolder.lib

    private companion object {
        private const val POLL_NS = 250_000_000L
    }
}

// client.h event ids.
private const val EVENT_SHUTDOWN = 1
private const val EVENT_END_FILE = 7
private const val EVENT_FILE_LOADED = 8

@Suppress("ktlint:standard:function-naming") // the names are the native symbols JNA binds to
private interface MpvLib : Library {
    fun mpv_create(): Pointer?

    fun mpv_initialize(ctx: Pointer): Int

    fun mpv_terminate_destroy(ctx: Pointer)

    fun mpv_set_option_string(
        ctx: Pointer,
        name: String,
        data: String,
    ): Int

    fun mpv_command(
        ctx: Pointer,
        args: Array<String>,
    ): Int

    fun mpv_set_property_string(
        ctx: Pointer,
        name: String,
        data: String,
    ): Int

    fun mpv_get_property_string(
        ctx: Pointer,
        name: String,
    ): Pointer?

    fun mpv_free(data: Pointer)

    fun mpv_error_string(code: Int): String?

    fun mpv_wait_event(
        ctx: Pointer,
        timeout: Double,
    ): Pointer?
}

/** The C runtime, to set the locale libmpv requires. */
@Suppress("ktlint:standard:function-naming")
private interface CLibrary : Library {
    fun setlocale(
        category: Int,
        locale: String,
    ): Int
}

private const val LC_NUMERIC = 1

// dlopen flags for Linux: RTLD_LAZY | RTLD_LOCAL.
private const val OPEN_FLAGS_LOCAL = 1

/** Extracts the bundled libmpv to a temp file and loads it. */
private fun loadLibmpv(): MpvLib {
    // libmpv parses numbers with the C locale and fails to start under e.g. a German JVM locale.
    Native.load("c", CLibrary::class.java).setlocale(LC_NUMERIC, "C")
    val os = System.getProperty("os.name").lowercase()
    val ext =
        when {
            "win" in os -> "dll"
            "mac" in os -> "dylib"
            else -> "so"
        }
    val res = "/native/libmpv.$ext"
    val tmp = Files.createTempFile("libmpv-", ".$ext").toFile()
    tmp.deleteOnExit()
    MpvAudio::class.java.getResourceAsStream(res).use { input ->
        checkNotNull(input) { "libmpv native library not bundled at $res" }
        Files.copy(input, tmp.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
    // Load with RTLD_LOCAL: libmpv statically links ffmpeg and exports its symbols (avcodec_*, sws_*, …); loaded
    // with the default RTLD_GLOBAL they would interpose JavaFX Media's own ffmpeg (libavplugin-ffmpeg-58) in the
    // same process and crash it with an ABI mismatch on playback.
    return Native.load(
        tmp.absolutePath,
        MpvLib::class.java,
        mapOf(Library.OPTION_OPEN_FLAGS to OPEN_FLAGS_LOCAL),
    )
}
