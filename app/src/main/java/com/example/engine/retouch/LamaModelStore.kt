package com.example.engine.retouch

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Downloads the LaMa model once and keeps it in app-private storage. */
object LamaModelStore {
    private const val URL_STRING =
        "https://huggingface.co/Carve/LaMa-ONNX/resolve/main/lama_fp32.onnx"
    private const val SHA256 = "1faef5301d78db7dda502fe59966957ec4b79dd64e16f03ed96913c7a4eb68d6"
    private const val FILE_NAME = "lama_fp32.onnx"
    private const val MIN_FREE_BYTES = 260L * 1024 * 1024

    sealed interface State {
        data object Missing : State
        /** [percent] is -1 when the server does not report a size. */
        data class Downloading(val percent: Int) : State
        data object Installed : State
        data class Failed(val message: String) : State
    }

    private val mutableState = MutableStateFlow<State>(State.Missing)
    val state: StateFlow<State> = mutableState

    private var directory: File? = null

    /** The verified model file, or null until it has been downloaded. */
    val model: File?
        get() = directory?.let { File(it, FILE_NAME) }?.takeIf { it.isFile }

    fun init(context: Context) {
        directory = context.noBackupFilesDir
        if (mutableState.value !is State.Downloading) {
            mutableState.value = if (model != null) State.Installed else State.Missing
        }
    }

    /** Starts the download in the background. An interrupted download resumes next time. */
    @Synchronized
    fun download() {
        val dir = directory ?: return
        if (mutableState.value is State.Downloading || model != null) return
        mutableState.value = State.Downloading(0)
        thread(name = "lama-download") {
            mutableState.value = try {
                val partial = File(dir, "$FILE_NAME.part")
                if (dir.usableSpace < MIN_FREE_BYTES - partial.length()) {
                    throw IOException("Ruang penyimpanan kurang")
                }
                downloadVerified(URL_STRING, File(dir, FILE_NAME), SHA256) {
                    mutableState.value = State.Downloading(it)
                }
                State.Installed
            } catch (e: Exception) {
                State.Failed(e.message ?: "Unduhan gagal")
            }
        }
    }

    fun delete() {
        if (mutableState.value is State.Downloading) return
        model?.delete()
        mutableState.value = State.Missing
    }

    /**
     * Downloads [url] into [target] through a `.part` file, resuming it when the server
     * allows, and only keeps the result if its SHA-256 equals [sha256].
     */
    internal fun downloadVerified(
        url: String,
        target: File,
        sha256: String,
        onProgress: (Int) -> Unit
    ) {
        val partial = File(target.path + ".part")
        var have = partial.length()
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 30_000
            connection.readTimeout = 60_000
            if (have > 0) connection.setRequestProperty("Range", "bytes=$have-")
            val code = connection.responseCode
            // 416 means there is nothing left to fetch; the hash check below decides.
            if (code != 416) {
                if (code != 200 && code != 206) throw IOException("Server menjawab $code")
                val resume = code == 206
                if (!resume) have = 0
                val length = connection.contentLengthLong
                val total = if (length > 0) have + length else -1
                connection.inputStream.use { input ->
                    FileOutputStream(partial, resume).use { output ->
                        val buffer = ByteArray(1 shl 16)
                        var last = -2
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            have += count
                            val percent = if (total > 0) (have * 100 / total).toInt() else -1
                            if (percent != last) {
                                last = percent
                                onProgress(percent)
                            }
                        }
                    }
                }
                if (total > 0 && have < total) throw IOException("Unduhan terputus, coba lagi")
            }
        } finally {
            connection.disconnect()
        }

        val digest = MessageDigest.getInstance("SHA-256")
        partial.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        if (digest.digest().joinToString("") { "%02x".format(it) } != sha256) {
            partial.delete()
            throw IOException("File model rusak, unduh ulang")
        }
        if (!partial.renameTo(target)) throw IOException("Gagal menyimpan model")
    }
}
