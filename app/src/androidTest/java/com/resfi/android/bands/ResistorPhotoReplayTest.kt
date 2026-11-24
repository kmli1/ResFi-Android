package com.resfi.android.bands

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.resfi.android.colors.ColorMethod
import com.resfi.android.contracts.FrameInput
import com.resfi.android.contracts.InputMode
import com.resfi.android.contracts.ReadResult
import com.resfi.android.contracts.ResistorColor
import com.resfi.android.contracts.RoiOutcome
import com.resfi.android.decoder.ResFiGeometryDecoder
import com.resfi.android.geometry.BandGeometryValidator
import com.resfi.android.geometry.GeometryConfig
import com.resfi.android.roi.ResistorSmallObjectRetry
import com.resfi.android.roi.ResistorSmartRoiRefiner
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.opencv.android.OpenCVLoader
import java.io.File

class ResistorPhotoReplayTest {
    @Test
    fun replayPhotos() {
        // Use -e resistorPhotoIds 29,30 to replay selected MediaStore images on a test device.
        val arguments = InstrumentationRegistry.getArguments()
        val ids = arguments.getString("resistorPhotoIds")
        assumeTrue(ids != null)
        val photos = checkNotNull(ids).split(",").map { it.trim().toLong() }.distinct()
        check(photos.all { it > 0 })
        // Optionally assert annotated reading order, e.g. 29:YELLOW+VIOLET+BROWN+GOLD.
        val expected = arguments.getString("resistorPhotoColors").orEmpty()
            .split(",").filter { it.isNotBlank() }.associate { entry ->
                val (id, colors) = entry.split(":", limit = 2)
                id.toLong() to colors.split("+").map(ResistorColor::valueOf)
            }
        val mismatches = mutableListOf<String>()
        assertTrue(OpenCVLoader.initLocal())
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val outputs = checkNotNull(instrumentation.targetContext.getExternalFilesDir("resistor-replay-output"))
        val decoder = ResFiGeometryDecoder(
            validator = BandGeometryValidator(GeometryConfig(minWidthRatio = 0.009, edgeMarginRatio = 0.0))
        )
        for (id in photos) {
            val descriptor = instrumentation.uiAutomation.executeShellCommand(
                "content read --uri content://media/external/images/media/$id"
            )
            val bytes = android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
            val bitmap = loadPhoto(bytes)
            val frame = FrameInput(bitmap, id, 0, InputMode.RESISTOR)
            when (val result = ResistorSmallObjectRetry().extract(frame)) {
                is RoiOutcome.Rejected -> {
                    Log.i(TAG, "image=$id input=${bitmap.width}x${bitmap.height} K1=${result.reason}")
                    if (id in expected) mismatches += "image=$id K1=${result.reason}"
                }
                is RoiOutcome.Found -> {
                    val roi = ResistorSmartRoiRefiner().refine(result.roi)
                    savePng(roi.bitmap, File(outputs, "$id-roi.png"))
                    for (method in ColorMethod.entries) {
                        val bands = ResistorBandAnalyzerV4(method).analyze(roi)
                        val overlay = checkNotNull(roi.bitmap.copy(Bitmap.Config.ARGB_8888, true))
                        try {
                            val canvas = Canvas(overlay)
                            val paint = Paint().apply {
                                color = Color.CYAN
                                strokeWidth = 1f
                                style = Paint.Style.STROKE
                            }
                            for (band in bands) {
                                canvas.drawRect(band.xStart.toFloat(), 1f,
                                    (band.xEndExclusive - 1).toFloat(), (overlay.height - 2).toFloat(), paint)
                            }
                            savePng(overlay, File(outputs, "$id-$method.png"))
                        } finally {
                            overlay.recycle()
                        }
                        val reading = decoder.decode(roi, bands)
                        val annotation = expected[id]
                        if (annotation != null && (reading as? ReadResult.Accepted)?.orderedColors != annotation) {
                            mismatches += "image=$id $method expected=$annotation got=$reading"
                        }
                        Log.i(TAG, "image=$id $method input=${bitmap.width}x${bitmap.height} " +
                                "roi=${roi.bitmap.width}x${roi.bitmap.height} angle=${roi.rotationDegrees} " +
                                "bands=${bands.map { "${it.xStart}-${it.xEndExclusive}:${it.colorCandidates}" }} " +
                                "K3=$reading")
                    }
                    if (roi.bitmap !== result.roi.bitmap) roi.bitmap.recycle()
                    result.roi.bitmap.recycle()
                }
            }
            bitmap.recycle()
        }
        assertTrue(mismatches.joinToString("\n"), mismatches.isEmpty())
    }

    private fun loadPhoto(bytes: ByteArray): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > 1200 || bounds.outHeight / sample > 1200) sample *= 2
        val bitmap = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
            inSampleSize = sample
        }))
        val angle = when (ExifInterface(bytes.inputStream()).getAttributeInt(
            ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
        )) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (angle == 0f) return bitmap
        val matrix = Matrix().apply { postRotate(angle) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    private fun savePng(bitmap: Bitmap, file: File) {
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    private companion object {
        const val TAG = "ResFiPhotoReplay"
    }
}
