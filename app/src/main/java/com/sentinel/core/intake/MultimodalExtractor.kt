package com.sentinel.core.intake

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.sentinel.core.common.AppDispatchers
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class ExtractedMediaPayload(
    val extractedText: String,
    val metadataMap: Map<String, String>,
)

class MultimodalExtractor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: AppDispatchers,
) {
    private val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun extractFromImage(uri: Uri): ExtractedMediaPayload = withContext(dispatchers.io) {
        val meta = mutableMapOf<String, String>()
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val exif = ExifInterface(stream)
            exif.getAttribute(ExifInterface.TAG_MAKE)?.let { meta["Camera Make"] = it }
            exif.getAttribute(ExifInterface.TAG_MODEL)?.let { meta["Device Model"] = it }
            exif.getAttribute(ExifInterface.TAG_SOFTWARE)?.let { meta["Software"] = it }
            exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.let { meta["Captured At"] = it }
            exif.latLong?.let { coords -> meta["GPS"] = "${coords[0]}, ${coords[1]}" }
        }
        if (meta.isEmpty()) meta["EXIF Status"] = "Stripped / Screenshot (No camera EXIF)"

        val ocrText = runCatching {
            val image = InputImage.fromFilePath(context, uri)
            textRecognizer.process(image).await().text.trim()
        }.getOrDefault("")

        ExtractedMediaPayload(extractedText = ocrText, metadataMap = meta)
    }

    suspend fun extractFromAudioOrVideo(uri: Uri): ExtractedMediaPayload = withContext(dispatchers.io) {
        val meta = mutableMapOf<String, String>()
        val retriever = MediaMetadataRetriever()
        runCatching {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.let { meta["Duration (ms)"] = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)?.let { meta["Encoded Date"] = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION)?.let { meta["Location"] = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.let { w ->
                val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).orEmpty()
                meta["Resolution"] = "${w}x$h"
            }
        }
        retriever.release()
        ExtractedMediaPayload(extractedText = "", metadataMap = meta)
    }
}
