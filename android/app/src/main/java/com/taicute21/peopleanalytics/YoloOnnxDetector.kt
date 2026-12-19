package com.taicute21.peopleanalytics

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import java.nio.FloatBuffer
import java.util.Collections
import kotlin.math.max
import kotlin.math.min

/**
 * YOLOv8n person detector powered by ONNX Runtime Mobile.
 * Expects assets/yolov8n.onnx exported at 320x320:
 *   input:  "images"  [1, 3, 320, 320] float32 RGB in [0, 1]
 *   output: "output0" [1, 84, 2100]    float32 (cx, cy, w, h, 80 COCO class scores)
 */
class YoloOnnxDetector(
    context: Context,
    private val ortEnv: OrtEnvironment,
    modelAssetName: String = "yolov8n.onnx",
    private val confThreshold: Float = 0.45f,
    private val iouThreshold: Float = 0.45f
) : AutoCloseable {

    private val inputSize = 320
    private val inputShape = longArrayOf(1, 3, inputSize.toLong(), inputSize.toLong())
    private val session: OrtSession
    private val inputName: String
    private val letterboxBitmap = Bitmap.createBitmap(inputSize, inputSize, Bitmap.Config.ARGB_8888)
    private val letterboxCanvas = Canvas(letterboxBitmap)
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pixelBuffer = IntArray(inputSize * inputSize)
    private val floatArray = FloatArray(3 * inputSize * inputSize)
    private val bgColor = Color.rgb(114, 114, 114)

    init {
        val modelBytes = context.assets.open(modelAssetName).use { it.readBytes() }
        val options = OrtSession.SessionOptions().apply {
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
            setIntraOpNumThreads(threads)
            try {
                addXnnpack(mapOf("intra_op_num_threads" to threads.toString()))
            } catch (_: Throwable) {
                // Fall back silently to default CPU execution provider
            }
        }
        session = ortEnv.createSession(modelBytes, options)
        inputName = session.inputNames.first()
    }

    fun detectPersons(frame: Bitmap): List<Detection> {
        val srcW = frame.width
        val srcH = frame.height
        if (srcW <= 0 || srcH <= 0) return emptyList()

        // Letterbox resize keeping aspect ratio
        val scale = min(inputSize.toFloat() / srcW, inputSize.toFloat() / srcH)
        val newW = (srcW * scale).toInt()
        val newH = (srcH * scale).toInt()
        val padX = (inputSize - newW) / 2f
        val padY = (inputSize - newH) / 2f

        letterboxCanvas.drawColor(bgColor)
        val dstRect = RectF(padX, padY, padX + newW, padY + newH)
        letterboxCanvas.drawBitmap(frame, null, dstRect, bitmapPaint)

        // Convert ARGB pixels -> CHW float32 RGB normalized [0, 1]
        letterboxBitmap.getPixels(pixelBuffer, 0, inputSize, 0, 0, inputSize, inputSize)
        val area = inputSize * inputSize
        val inv255 = 1f / 255f
        for (i in 0 until area) {
            val px = pixelBuffer[i]
            floatArray[i] = ((px shr 16) and 0xFF) * inv255
            floatArray[area + i] = ((px shr 8) and 0xFF) * inv255
            floatArray[2 * area + i] = (px and 0xFF) * inv255
        }

        val inputBuffer = FloatBuffer.wrap(floatArray)
        val candidates = ArrayList<Detection>()

        OnnxTensor.createTensor(ortEnv, inputBuffer, inputShape).use { inputTensor ->
            session.run(Collections.singletonMap(inputName, inputTensor)).use { result ->
                @Suppress("UNCHECKED_CAST")
                val output = result[0].value as Array<Array<FloatArray>>
                val data = output[0] // [84][2100]
                val cxArr = data[0]
                val cyArr = data[1]
                val wArr = data[2]
                val hArr = data[3]
                val personScoreArr = data[4] // class 0 = person
                val numBoxes = personScoreArr.size

                for (i in 0 until numBoxes) {
                    val conf = personScoreArr[i]
                    if (conf < confThreshold) continue

                    val cx = cxArr[i]
                    val cy = cyArr[i]
                    val bw = wArr[i]
                    val bh = hArr[i]

                    val x1 = ((cx - bw / 2f) - padX) / scale
                    val y1 = ((cy - bh / 2f) - padY) / scale
                    val x2 = ((cx + bw / 2f) - padX) / scale
                    val y2 = ((cy + bh / 2f) - padY) / scale

                    val clampedX1 = x1.coerceIn(0f, srcW.toFloat())
                    val clampedY1 = y1.coerceIn(0f, srcH.toFloat())
                    val clampedX2 = x2.coerceIn(0f, srcW.toFloat())
                    val clampedY2 = y2.coerceIn(0f, srcH.toFloat())

                    if (clampedX2 - clampedX1 >= 20f && clampedY2 - clampedY1 >= 30f) {
                        candidates.add(
                            Detection(
                                RectF(clampedX1, clampedY1, clampedX2, clampedY2),
                                conf
                            )
                        )
                    }
                }
            }
        }

        return applyNms(candidates)
    }

    private fun applyNms(detections: List<Detection>): List<Detection> {
        if (detections.size <= 1) return detections
        val sorted = detections.sortedByDescending { it.confidence }
        val kept = ArrayList<Detection>(sorted.size)
        val suppressed = BooleanArray(sorted.size)

        for (i in sorted.indices) {
            if (suppressed[i]) continue
            val best = sorted[i]
            kept.add(best)
            for (j in i + 1 until sorted.size) {
                if (suppressed[j]) continue
                if (iou(best.rect, sorted[j].rect) > iouThreshold) {
                    suppressed[j] = true
                }
            }
        }
        return kept
    }

    private fun iou(a: RectF, b: RectF): Float {
        val interLeft = max(a.left, b.left)
        val interTop = max(a.top, b.top)
        val interRight = min(a.right, b.right)
        val interBottom = min(a.bottom, b.bottom)
        val interW = max(0f, interRight - interLeft)
        val interH = max(0f, interBottom - interTop)
        val interArea = interW * interH
        if (interArea <= 0f) return 0f
        val areaA = (a.right - a.left) * (a.bottom - a.top)
        val areaB = (b.right - b.left) * (b.bottom - b.top)
        return interArea / (areaA + areaB - interArea + 1e-6f)
    }

    override fun close() {
        session.close()
        letterboxBitmap.recycle()
    }
}
