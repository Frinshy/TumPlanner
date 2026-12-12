package app.tumplanner.ui.lectures

import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.ptr.PointerByReference
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/**
 * libmpv (client.h + render.h) bound with JNA, so the desktop player draws into Compose like before but mpv does the
 * decoding and the audio. mpv time-stretches audio when the speed changes (`audio-pitch-correction` on by default),
 * so speeding up no longer raises the voice's pitch. Video comes out through the software renderer
 * (MPV_RENDER_API_TYPE_SW) as BGRA frames, copied into a Skia bitmap per display frame.
 *
 * The native library is the self-contained libmpv from kirbylink/mpv-natives (see `fetchLibmpv` in
 * build.gradle.kts), bundled as `native/libmpv.<ext>` in the desktop jar and extracted here at load time.
 */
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

    /** Returns a `char*` that must be released with [mpv_free]. */
    fun mpv_get_property_string(
        ctx: Pointer,
        name: String,
    ): Pointer?

    fun mpv_free(data: Pointer)

    /** A static string for an mpv_error code; do not free. */
    fun mpv_error_string(code: Int): String?

    /** Returns the `mpv_event*`; event_id is the int at offset 0, error the int at offset 4. */
    fun mpv_wait_event(
        ctx: Pointer,
        timeout: Double,
    ): Pointer?

    fun mpv_render_context_create(
        res: PointerByReference,
        ctx: Pointer,
        params: Array<RenderParam?>,
    ): Int

    fun mpv_render_context_render(
        ctx: Pointer,
        params: Array<RenderParam?>,
    ): Int

    fun mpv_render_context_update(ctx: Pointer): Long

    fun mpv_render_context_free(ctx: Pointer)
}

/** `mpv_render_param { int type; void *data; }`; a params array ends with type 0. Public for JNA's reflection. */
class RenderParam : Structure {
    @JvmField
    var type: Int = 0

    @JvmField
    var data: Pointer? = null

    constructor()

    constructor(
        type: Int,
        data: Pointer?,
    ) {
        this.type = type
        this.data = data
    }

    override fun getFieldOrder() = listOf("type", "data")
}

// render.h (mpv 0.41): MPV_RENDER_PARAM_API_TYPE = 1, SW_SIZE = 10, SW_FORMAT = 11, SW_STRIDE = 12, SW_POINTER = 13.
private const val PARAM_API_TYPE = 1
private const val PARAM_SW_SIZE = 10
private const val PARAM_SW_FORMAT = 11
private const val PARAM_SW_STRIDE = 12
private const val PARAM_SW_POINTER = 13
private const val RENDER_UPDATE_FRAME = 1L

// client.h event ids.
private const val EVENT_SHUTDOWN = 1
private const val EVENT_END_FILE = 7
private const val EVENT_FILE_LOADED = 8
private const val EVENT_VIDEO_RECONFIG = 17

// mpv_event_end_file.reason; only ERROR means the load/playback failed (EOF and STOP are normal ends).
private const val END_FILE_REASON_ERROR = 4

/** One decoded frame as BGRA rows. */
internal class Frame(
    val bytes: ByteArray,
    val width: Int,
    val height: Int,
    val stride: Int,
)

/**
 * A libmpv player for [url]: one thread runs the event loop, state polling and frame rendering; the UI thread only
 * reads [snapshot] and takes frames, and calls the [VideoPlayer] commands (all mpv calls are thread-safe).
 */
internal class MpvVideo(
    private val url: String,
    private val startSec: Double,
    @Volatile private var rate: Float,
) : VideoPlayer {
    @Volatile
    var snapshot = Playback()
        private set

    private val latest = AtomicReference<Frame?>(null)

    @Volatile
    private var running = true

    @Volatile
    private var handle: Pointer? = null

    private val thread =
        thread(start = true, isDaemon = true, name = "mpv") {
            runCatching { run() }.onFailure { snapshot = snapshot.copy(error = it.message ?: "mpv failed to start", buffering = false) }
        }

    private fun run() {
        val lib = loadLibmpv()
        val h = lib.mpv_create() ?: error("mpv_create failed")
        // No terminal, no OSD, no default key bindings; audio pitch correction stays on (the default) so the
        // `speed` property time-stretches instead of resampling.
        val options =
            listOf(
                "terminal" to "no",
                "msg-level" to "all=no",
                "osc" to "no",
                "input-default-bindings" to "no",
                "ytdl" to "no",
                "hwdec" to "no",
                "vo" to "libmpv",
                "audio-pitch-correction" to "yes",
            )
        for ((k, v) in options) {
            lib.mpv_set_option_string(h, k, v)
        }
        check(lib.mpv_initialize(h) >= 0) { "mpv_initialize failed" }
        val createParams = renderParams(PARAM_API_TYPE to cstr("sw"))
        val res = PointerByReference()
        check(lib.mpv_render_context_create(res, h, createParams) >= 0) { "mpv_render_context_create failed" }
        val rctx = res.value
        handle = h
        lib.mpv_command(h, arrayOf("loadfile", url, "replace"))
        var lastPoll = 0L
        var videoW = 0
        var videoH = 0
        var frameBuf: Memory? = null
        while (running) {
            val ev = lib.mpv_wait_event(h, 0.01)
            when (ev?.getInt(0)) {
                EVENT_SHUTDOWN -> running = false
                EVENT_END_FILE -> {
                    // reason and error live in the event's data (mpv_event_end_file), not in the event header.
                    val data = ev.getPointer(16)
                    val reason = data?.getInt(0) ?: -1
                    val err = data?.getInt(4) ?: ev.getInt(4)
                    if (err < 0 || reason == END_FILE_REASON_ERROR) {
                        snapshot =
                            snapshot.copy(error = lib.mpv_error_string(err) ?: "playback stopped (mpv error $err)", buffering = false)
                    }
                }
                EVENT_FILE_LOADED -> {
                    snapshot = snapshot.copy(error = null)
                    if (startSec > 0) lib.mpv_command(h, arrayOf("seek", startSec.toString(), "absolute"))
                }
                EVENT_VIDEO_RECONFIG -> {
                    videoW = lib.prop(h, "video-params/w")?.toIntOrNull() ?: 0
                    videoH = lib.prop(h, "video-params/h")?.toIntOrNull() ?: 0
                }
            }
            val now = System.nanoTime()
            if (now - lastPoll >= POLL_NS) {
                lastPoll = now
                poll(lib, h)
            }
            if (videoW > 0 && videoH > 0 && lib.mpv_render_context_update(rctx).toInt() and RENDER_UPDATE_FRAME.toInt() != 0) {
                val stride = videoW * 4
                val size = stride * videoH
                if (frameBuf == null || frameBuf.size() < size) frameBuf = Memory(size.toLong())
                val buf = frameBuf
                val sizeMem =
                    Memory(8).apply {
                        setInt(0, videoW)
                        setInt(4, videoH)
                    }
                val strideMem = Memory(8).apply { setLong(0, stride.toLong()) }
                val ptrMem = Memory(8).apply { setPointer(0, buf) }
                val params =
                    renderParams(
                        PARAM_SW_FORMAT to cstr("bgra"),
                        PARAM_SW_SIZE to sizeMem,
                        PARAM_SW_STRIDE to strideMem,
                        PARAM_SW_POINTER to ptrMem,
                    )
                if (lib.mpv_render_context_render(rctx, params) >= 0) {
                    val bytes = spare.poll()?.takeIf { it.size == size } ?: ByteArray(size)
                    buf.read(0, bytes, 0, size)
                    latest.getAndSet(Frame(bytes, videoW, videoH, stride))?.let { recycle(it) }
                }
            }
        }
        lib.mpv_render_context_free(rctx)
        lib.mpv_terminate_destroy(h)
        handle = null
    }

    private fun poll(
        lib: MpvLib,
        h: Pointer,
    ) {
        val pos = lib.prop(h, "time-pos")?.toDoubleOrNull() ?: 0.0
        val dur = lib.prop(h, "duration")?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 } ?: 0.0
        val paused = lib.prop(h, "pause") == "yes"
        val idle = lib.prop(h, "idle-active") == "yes"
        val eof = lib.prop(h, "eof-reached") == "yes"
        val cache = lib.prop(h, "paused-for-cache") == "yes"
        snapshot =
            Playback(
                positionSec = pos,
                durationSec = dur,
                playing = !paused && !idle && !eof,
                buffering = (cache || idle) && !eof,
                error = snapshot.error,
            )
    }

    private fun MpvLib.prop(
        h: Pointer,
        name: String,
    ): String? =
        mpv_get_property_string(h, name)?.let { p ->
            try {
                p.getString(0)
            } finally {
                mpv_free(p)
            }
        }

    /** The newest rendered frame, or null. */
    fun takeFrame(): Frame? = latest.getAndSet(null)

    /** Spent frame buffers, so a playing video does not allocate a new one per frame. */
    private val spare = ArrayBlockingQueue<ByteArray>(3)

    fun recycle(f: Frame) {
        spare.offer(f.bytes)
    }

    override fun play() {
        handle?.let { lib.mpv_set_property_string(it, "pause", "no") }
    }

    override fun pause() {
        handle?.let { lib.mpv_set_property_string(it, "pause", "yes") }
    }

    override fun seek(sec: Double) {
        handle?.let { lib.mpv_command(it, arrayOf("seek", sec.toString(), "absolute")) }
    }

    /** mpv's `speed`: time-stretches the audio (pitch stays) and plays the video faster. */
    fun rate(r: Float) {
        rate = r
        handle?.let { lib.mpv_set_property_string(it, "speed", r.toString()) }
    }

    fun dispose() {
        running = false
        thread.join(2_000)
    }

    private val lib by lazy { loadLibmpv() }

    private companion object {
        private const val POLL_NS = 250_000_000L
    }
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
    MpvVideo::class.java.getResourceAsStream(res).use { input ->
        checkNotNull(input) { "libmpv native library not bundled at $res" }
        Files.copy(input, tmp.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
    return Native.load(tmp.absolutePath, MpvLib::class.java)
}

/** A NUL-terminated native string that stays alive as long as the returned Memory. */
private fun cstr(s: String): Memory = Memory(s.length.toLong() + 1).apply { setString(0, s, "UTF-8") }

/**
 * A `mpv_render_param` array terminated by type 0. JNA needs one contiguous block, so the array is created with
 * [Structure.toArray] and then only mutated field by field.
 */
private fun renderParams(vararg entries: Pair<Int, Pointer?>): Array<RenderParam?> {
    @Suppress("UNCHECKED_CAST")
    val arr = RenderParam(0, null).toArray(arrayOfNulls<RenderParam>(entries.size + 1)) as Array<RenderParam?>
    entries.forEachIndexed { i, (type, data) ->
        arr[i]!!.type = type
        arr[i]!!.data = data
    }
    return arr
}
