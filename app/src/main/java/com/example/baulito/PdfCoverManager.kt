package com.example.baulito

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object PdfCoverManager {

    fun getCoverFile(context: Context, itemId: String): File {
        val dir = File(context.filesDir, "book_covers").apply { if (!exists()) mkdirs() }
        return File(dir, "$itemId.jpg")
    }

    fun hasCoverFile(context: Context, itemId: String): Boolean {
        return getCoverFile(context, itemId).exists()
    }

    suspend fun getOrCreateCover(
        context: Context,
        itemId: String,
        uriString: String = "",
        version: Long = 0L
    ): Bitmap? = withContext(Dispatchers.IO) {
        val file = getCoverFile(context, itemId)
        if (file.exists()) {
            return@withContext BitmapFactory.decodeFile(file.absolutePath)
        }

        if (uriString.isBlank()) return@withContext null

        try {
            val uri = Uri.parse(uriString)
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount > 0) {
                        renderer.openPage(0).use { page ->
                            val targetWidth = 480
                            val scale = targetWidth.toFloat() / page.width.toFloat()
                            val targetHeight = (page.height * scale).toInt().coerceAtLeast(1)

                            val bitmap = Bitmap.createBitmap(
                                targetWidth,
                                targetHeight,
                                Bitmap.Config.ARGB_8888
                            )
                            bitmap.eraseColor(android.graphics.Color.WHITE)
                            page.render(
                                bitmap,
                                null,
                                null,
                                PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                            )

                            FileOutputStream(file).use { out ->
                                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                            }
                            return@withContext bitmap
                        }
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        null
    }

    suspend fun saveCustomCover(context: Context, itemId: String, croppedBitmap: Bitmap): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val file = getCoverFile(context, itemId)
                FileOutputStream(file).use { out ->
                    croppedBitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                true
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }

    fun deleteCover(context: Context, itemId: String) {
        val file = getCoverFile(context, itemId)
        if (file.exists()) file.delete()
    }
}