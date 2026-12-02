package com.erivobd.tathyastudio

import android.content.Context
import android.net.Uri
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Streams a ZIP into 20 MiB temporary parts without loading the whole archive into memory.
 * The parts are kept in app cache until GitHub Release confirms receipt.
 */
object ZipChunker {
    const val CHUNK_SIZE_BYTES: Int = 20 * 1024 * 1024
    const val MAX_UPLOAD_BYTES: Long = 500L * 1024L * 1024L

    data class Chunk(
        val index: Int,
        val file: File,
        val sizeBytes: Long,
        val sha256: String
    )

    data class Result(
        val sourceName: String,
        val totalBytes: Long,
        val chunks: List<Chunk>
    )

    fun split(
        context: Context,
        uri: Uri,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result {
        val resolver = context.contentResolver
        val total = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        val name = queryDisplayName(context, uri) ?: "project.zip"
        val jobDir = File(context.cacheDir, "render_uploads/${System.currentTimeMillis()}").apply {
            if (!mkdirs()) error("Could not create temporary upload directory")
        }
        val parts = mutableListOf<Chunk>()
        var bytesRead = 0L
        var index = 0
        val buffer = ByteArray(256 * 1024)

        try {
            resolver.openInputStream(uri)?.use { input ->
                while (true) {
                    val partFile = File(jobDir, "part_${index.toString().padStart(4, '0')}.bin")
                    val digest = MessageDigest.getInstance("SHA-256")
                    var partBytes = 0L
                    BufferedOutputStream(FileOutputStream(partFile)).use { output ->
                        while (partBytes < CHUNK_SIZE_BYTES) {
                            val wanted = minOf(buffer.size.toLong(), CHUNK_SIZE_BYTES - partBytes).toInt()
                            val count = input.read(buffer, 0, wanted)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                            partBytes += count
                            bytesRead += count
                            if (bytesRead > MAX_UPLOAD_BYTES) error("ZIP ফাইল সর্বোচ্চ ৫০০ MB হতে পারবে")
                            onProgress(bytesRead, total)
                        }
                    }
                    if (partBytes == 0L) {
                        partFile.delete()
                        break
                    }
                    parts += Chunk(
                        index = index,
                        file = partFile,
                        sizeBytes = partBytes,
                        sha256 = digest.digest().joinToString("") { "%02x".format(it) }
                    )
                    index++
                    if (partBytes < CHUNK_SIZE_BYTES) break
                }
            } ?: error("Unable to open selected ZIP file")

            if (parts.isEmpty()) error("Selected ZIP file is empty")
            return Result(name, bytesRead, parts)
        } catch (error: Exception) {
            jobDir.deleteRecursively()
            throw error
        }
    }

    fun delete(result: Result) {
        result.chunks.firstOrNull()?.file?.parentFile?.deleteRecursively()
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }
}
