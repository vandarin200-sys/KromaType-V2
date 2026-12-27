package com.example.engine.retouch

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.app.ActivityManager
import android.content.Context
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.util.Log
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Offline generative fill with the LaMa model (Apache-2.0, ONNX export by Carve, fixed 512x512).
 *
 * The model is not part of the APK; [LamaModelStore] downloads it on request. Without it
 * (or without enough free memory) [fill] returns false and the Rust engine is used. The
 * initialized ONNX session is reused between strokes to avoid model-load latency; Android
 * memory-pressure callbacks release it when the app is hidden or memory is low.
 */
object LamaInpainter {
    private const val TAG = "LamaInpainter"
    private const val SIZE = 512

    /** Conservative estimate of the free RAM needed to run the fp32 model. */
    private const val MIN_FREE_BYTES = 1_200L * 1024 * 1024

    @Volatile
    private var appContext: Context? = null
    private var session: OrtSession? = null
    @Volatile
    private var memoryCallbacksRegistered = false

    /** Why the last [fill] did not use the model, for the status message. */
    @Volatile
    var lastSkipReason: String? = null
        private set

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        LamaModelStore.init(app)
        if (!memoryCallbacksRegistered) {
            synchronized(this) {
                if (!memoryCallbacksRegistered) {
                    app.registerComponentCallbacks(object : ComponentCallbacks2 {
                        override fun onTrimMemory(level: Int) {
                            if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) release()
                        }
                        override fun onLowMemory() = release()
                        override fun onConfigurationChanged(newConfig: Configuration) = Unit
                    })
                    memoryCallbacksRegistered = true
                }
            }
        }
    }

    val isAvailable: Boolean
        get() = LamaModelStore.model != null

    @Synchronized
    fun release() {
        session?.close()
        session = null
    }

    private fun openSession(): OrtSession {
        session?.let { return it }
        val model = checkNotNull(LamaModelStore.model) { "Model is not installed" }
        val options = OrtSession.SessionOptions().apply {
            // Use a small CPU pool on mobile; full graph optimization reduces inference overhead.
            setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
            setInterOpNumThreads(1)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        return OrtEnvironment.getEnvironment().createSession(model.path, options).also { session = it }
    }

    /** Replaces the [hole] pixels of the color planes (`w x h`) with model output. */
    @Synchronized
    fun fill(w: Int, h: Int, hole: BooleanArray, colR: IntArray, colG: IntArray, colB: IntArray): Boolean {
        lastSkipReason = null
        val context = appContext
        if (context == null) return false
        if (!isAvailable) {
            lastSkipReason = "model AI belum diunduh, lihat Pengaturan"
            return false
        }

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (i in hole.indices) {
            if (!hole[i]) continue
            minX = min(minX, i % w)
            maxX = max(maxX, i % w)
            minY = min(minY, i / w)
            maxY = max(maxY, i / w)
        }
        if (maxX < 0) return false

        val memory = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
        if (memory.availMem < MIN_FREE_BYTES) {
            lastSkipReason = "memori kurang untuk AI"
            return false
        }

        return try {
            // Square window around the hole with surrounding context; edges are repeated.
            val side = max(256, max(maxX - minX, maxY - minY) * 2)
            val left = ((minX + maxX - side) / 2).coerceIn(min(0, w - side), max(0, w - side))
            val top = ((minY + maxY - side) / 2).coerceIn(min(0, h - side), max(0, h - side))
            val scale = side.toFloat() / SIZE

            val image = FloatArray(3 * SIZE * SIZE)
            val mask = FloatArray(SIZE * SIZE)
            for (v in 0 until SIZE) {
                val sy = (top + (v + 0.5f) * scale - 0.5f).coerceIn(0f, h - 1f)
                for (u in 0 until SIZE) {
                    val sx = (left + (u + 0.5f) * scale - 0.5f).coerceIn(0f, w - 1f)
                    val o = v * SIZE + u
                    image[o] = sample(colR, w, h, sx, sy) / 255f
                    image[SIZE * SIZE + o] = sample(colG, w, h, sx, sy) / 255f
                    image[2 * SIZE * SIZE + o] = sample(colB, w, h, sx, sy) / 255f
                }
            }
            // Mark every model pixel that any hole pixel influences, plus a small margin.
            for (y in minY..maxY) {
                for (x in minX..maxX) {
                    if (!hole[y * w + x]) continue
                    val u0 = floor((x - left) / scale).toInt() - 2
                    val u1 = ceil((x + 1 - left) / scale).toInt() + 2
                    val v0 = floor((y - top) / scale).toInt() - 2
                    val v1 = ceil((y + 1 - top) / scale).toInt() + 2
                    for (v in max(0, v0)..min(SIZE - 1, v1)) {
                        for (u in max(0, u0)..min(SIZE - 1, u1)) mask[v * SIZE + u] = 1f
                    }
                }
            }
            for (o in mask.indices) {
                if (mask[o] == 0f) continue
                image[o] = 0f
                image[SIZE * SIZE + o] = 0f
                image[2 * SIZE * SIZE + o] = 0f
            }

            val output = run(openSession(), image, mask)
            val planes = arrayOf(colR, colG, colB)
            for (y in minY..maxY) {
                val v = ((y - top + 0.5f) / scale - 0.5f).coerceIn(0f, SIZE - 1f)
                for (x in minX..maxX) {
                    val i = y * w + x
                    if (!hole[i]) continue
                    val u = ((x - left + 0.5f) / scale - 0.5f).coerceIn(0f, SIZE - 1f)
                    for (c in 0..2) {
                        planes[c][i] = sampleOutput(output, c, u, v).toInt().coerceIn(0, 255)
                    }
                }
            }
            true
        } catch (e: Exception) {
            fail(e)
        } catch (e: OutOfMemoryError) {
            fail(e)
        } catch (e: UnsatisfiedLinkError) {
            fail(e)
        }
    }

    private fun fail(e: Throwable): Boolean {
        Log.w(TAG, "LaMa inference failed", e)
        lastSkipReason = "AI gagal dijalankan"
        return false
    }

    /** Returns the model's `[3, 512, 512]` output, in the 0..255 range. */
    private fun run(session: OrtSession, image: FloatArray, mask: FloatArray): FloatArray {
        val env = OrtEnvironment.getEnvironment()
        val size = SIZE.toLong()
        OnnxTensor.createTensor(env, FloatBuffer.wrap(image), longArrayOf(1, 3, size, size)).use { img ->
            OnnxTensor.createTensor(env, FloatBuffer.wrap(mask), longArrayOf(1, 1, size, size)).use { msk ->
                session.run(mapOf("image" to img, "mask" to msk)).use { result ->
                    val buffer = (result[0] as OnnxTensor).floatBuffer
                    return FloatArray(3 * SIZE * SIZE).also { buffer.get(it) }
                }
            }
        }
    }

    private fun sample(plane: IntArray, w: Int, h: Int, x: Float, y: Float): Float {
        val x0 = x.toInt()
        val y0 = y.toInt()
        val x1 = min(x0 + 1, w - 1)
        val y1 = min(y0 + 1, h - 1)
        val tx = x - x0
        val ty = y - y0
        val top = plane[y0 * w + x0] * (1 - tx) + plane[y0 * w + x1] * tx
        val bottom = plane[y1 * w + x0] * (1 - tx) + plane[y1 * w + x1] * tx
        return top * (1 - ty) + bottom * ty
    }

    private fun sampleOutput(data: FloatArray, channel: Int, x: Float, y: Float): Float {
        val x0 = x.toInt()
        val y0 = y.toInt()
        val x1 = min(x0 + 1, SIZE - 1)
        val y1 = min(y0 + 1, SIZE - 1)
        val tx = x - x0
        val ty = y - y0
        val base = channel * SIZE * SIZE
        val top = data[base + y0 * SIZE + x0] * (1 - tx) + data[base + y0 * SIZE + x1] * tx
        val bottom = data[base + y1 * SIZE + x0] * (1 - tx) + data[base + y1 * SIZE + x1] * tx
        return top * (1 - ty) + bottom * ty
    }
}
