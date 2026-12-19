package com.taicute21.peopleanalytics

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import java.nio.FloatBuffer
import java.util.Collections
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Lightweight gender & age estimator powered by ONNX Runtime Mobile (genderage.onnx, ~1.3 MB).
 * Verified tensor spec:
 *   input:  "data" [1, 3, 96, 96] float32 RGB in [0, 255] (mean=0, std=1)
 *   output: "fc1"  [1, 3]         float32 ([female_logit, male_logit, age_norm])
 */
class GenderAgeOnnxAnalyzer(
    context: Context,
    private val ortEnv: OrtEnvironment,
    modelAssetName: String = "genderage.onnx"
) : AutoCloseable {

    private val inputSize = 96
    private val inputShape = longArrayOf(1, 3, inputSize.toLong(), inputSize.toLong())
    private val session: OrtSession
    private val inputName: String
    private val cropBitmap = Bitmap.createBitmap(inputSize, inputSize, Bitmap.Config.ARGB_8888)
    private val cropCanvas = Canvas(cropBitmap)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pixelBuffer = IntArray(inputSize * inputSize)
    private val floatArray = FloatArray(3 * inputSize * inputSize)

    val cache = mutableMapOf<Int, GenderAgeResult>()

    init {
        val modelBytes = context.assets.open(modelAssetName).use { it.readBytes() }
        val options = OrtSession.SessionOptions().apply {
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            setIntraOpNumThreads(2)
        }
        session = ortEnv.createSession(modelBytes, options)
        inputName = session.inputNames.first()
    }

    fun analyzeAndCache(personId: Int, frame: Bitmap, faceRect: RectF): GenderAgeResult? {
        cache[personId]?.let { return it }

        val w = faceRect.width()
        val h = faceRect.height()
        if (w < 24f || h < 24f) return null

        // Square crop expanded by 1.5x matching InsightFace Attribute preprocessing
        val side = max(w, h) * 1.5f
        val cx = faceRect.centerX()
        val cy = faceRect.centerY()

        val srcLeft = (cx - side / 2f).roundToInt().coerceIn(0, frame.width - 1)
        val srcTop = (cy - side / 2f).roundToInt().coerceIn(0, frame.height - 1)
        val srcRight = (cx + side / 2f).roundToInt().coerceIn(srcLeft + 1, frame.width)
        val srcBottom = (cy + side / 2f).roundToInt().coerceIn(srcTop + 1, frame.height)

        cropCanvas.drawColor(Color.BLACK)
        val src = Rect(srcLeft, srcTop, srcRight, srcBottom)
        val dst = Rect(0, 0, inputSize, inputSize)
        cropCanvas.drawBitmap(frame, src, dst, paint)

        // Pack into CHW RGB float32 [0..255]
        cropBitmap.getPixels(pixelBuffer, 0, inputSize, 0, 0, inputSize, inputSize)
        val area = inputSize * inputSize
        for (i in 0 until area) {
            val px = pixelBuffer[i]
            floatArray[i] = ((px shr 16) and 0xFF).toFloat()
            floatArray[area + i] = ((px shr 8) and 0xFF).toFloat()
            floatArray[2 * area + i] = (px and 0xFF).toFloat()
        }

        val inputBuffer = FloatBuffer.wrap(floatArray)
        val result = OnnxTensor.createTensor(ortEnv, inputBuffer, inputShape).use { tensor ->
            session.run(Collections.singletonMap(inputName, tensor)).use { outputs ->
                @Suppress("UNCHECKED_CAST")
                val out = outputs[0].value as Array<FloatArray>
                val pred = out[0]
                if (pred.size < 3) return null
                val gender = if (pred[1] >= pred[0]) "Nam" else "Nữ"
                val ageRaw = (pred[2] * 100f).roundToInt().coerceIn(1, 100)
                val ageGroup = ageToGroup(ageRaw)
                GenderAgeResult(gender, ageGroup, ageRaw)
            }
        }

        cache[personId] = result
        return result
    }

    fun clearStale(activeIds: Set<Int>) {
        val iter = cache.keys.iterator()
        while (iter.hasNext()) {
            if (iter.next() !in activeIds) iter.remove()
        }
    }

    fun clearAll() {
        cache.clear()
    }

    private fun ageToGroup(age: Int): String = when {
        age <= 12 -> "<12"
        age <= 25 -> "13-25"
        age <= 45 -> "26-45"
        age <= 60 -> "46-60"
        else -> ">60"
    }

    override fun close() {
        session.close()
        cropBitmap.recycle()
    }
}
