package com.taicute21.peopleanalytics

import ai.onnxruntime.OrtEnvironment
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.taicute21.peopleanalytics.databinding.ActivityMainBinding
import com.taicute21.peopleanalytics.databinding.DialogStatsBinding
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var cameraExecutor: ExecutorService

    private var ortEnv: OrtEnvironment? = null
    private var yoloDetector: YoloOnnxDetector? = null
    private var genderAgeAnalyzer: GenderAgeOnnxAnalyzer? = null
    private var mlKitFaceDetector: FaceDetector? = null

    private val tracker = CentroidTracker(maxDisappeared = 25, maxDistanceRatio = 0.16f)
    private val stats = SessionStats()

    @Volatile
    private var faceDetectionEnabled = true
    @Volatile
    private var lensFacing = CameraSelector.LENS_FACING_BACK
    @Volatile
    private var modelsReady = false

    private var frameCount = 0
    private var lastFrameTimeNs = 0L
    private var smoothedFps = 0f
    private var lastFaces = listOf<RectF>()

    private val linePosition = 0.5f
    private val faceDetectInterval = 2

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            binding.permissionLayout.visibility = View.GONE
            startCamera()
        } else {
            binding.permissionLayout.visibility = View.VISIBLE
            Toast.makeText(this, "Vui lòng cấp quyền Camera để sử dụng app", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        cameraExecutor = Executors.newSingleThreadExecutor()

        setupControls()
        initModelsAsync()

        if (hasCameraPermission()) {
            startCamera()
        } else {
            binding.permissionLayout.visibility = View.VISIBLE
            requestPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun setupControls() {
        binding.btnGrantPermission.setOnClickListener {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA)
        }

        binding.btnSwitchCamera.setOnClickListener {
            lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                CameraSelector.LENS_FACING_FRONT
            } else {
                CameraSelector.LENS_FACING_BACK
            }
            if (hasCameraPermission()) {
                startCamera()
            }
        }

        binding.btnToggleFace.setOnClickListener {
            faceDetectionEnabled = !faceDetectionEnabled
            if (faceDetectionEnabled) {
                binding.btnToggleFace.text = getString(R.string.btn_face_on)
                binding.btnToggleFace.setTextColor(ContextCompat.getColor(this, R.color.accent_green))
            } else {
                binding.btnToggleFace.text = getString(R.string.btn_face_off)
                binding.btnToggleFace.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
                lastFaces = emptyList()
            }
        }

        binding.btnStats.setOnClickListener {
            showStatsDialog()
        }

        binding.btnReset.setOnClickListener {
            tracker.resetCounts()
            stats.reset()
            genderAgeAnalyzer?.clearAll()
            lastFaces = emptyList()
            updateCountersUi(0, 0, 0)
            Toast.makeText(this, "Đã reset bộ đếm và thống kê", Toast.LENGTH_SHORT).show()
        }
    }

    private fun initModelsAsync() {
        cameraExecutor.execute {
            try {
                val env = OrtEnvironment.getEnvironment()
                ortEnv = env
                yoloDetector = YoloOnnxDetector(this, env, "yolov8n.onnx", confThreshold = 0.45f)
                genderAgeAnalyzer = GenderAgeOnnxAnalyzer(this, env, "genderage.onnx")

                val faceOptions = FaceDetectorOptions.Builder()
                    .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                    .setMinFaceSize(0.08f)
                    .build()
                mlKitFaceDetector = FaceDetection.getClient(faceOptions)

                modelsReady = true
                runOnUiThread {
                    binding.tvStatus.text = "ONNX Runtime sẵn sàng • Đang đợi khung hình"
                }
            } catch (e: Throwable) {
                runOnUiThread {
                    binding.tvStatus.text = "Lỗi tải model: ${e.message}"
                    Toast.makeText(this, "Không thể tải model ONNX: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(binding.previewView.surfaceProvider)
            }

            val analyzer = ImageAnalysis.Builder()
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also {
                    it.setAnalyzer(cameraExecutor) { imageProxy ->
                        processFrame(imageProxy)
                    }
                }

            val cameraSelector = CameraSelector.Builder()
                .requireLensFacing(lensFacing)
                .build()

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(this, cameraSelector, preview, analyzer)
            } catch (e: Exception) {
                Toast.makeText(this, "Lỗi mở camera: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun processFrame(imageProxy: ImageProxy) {
        if (!modelsReady) {
            imageProxy.close()
            return
        }

        val detector = yoloDetector ?: run {
            imageProxy.close()
            return
        }

        val startNs = System.nanoTime()
        var uprightBitmap: Bitmap? = null
        try {
            val rawBitmap = imageProxy.toBitmap()
            val rotation = imageProxy.imageInfo.rotationDegrees
            val isFront = lensFacing == CameraSelector.LENS_FACING_FRONT

            uprightBitmap = if (rotation != 0 || isFront) {
                val matrix = Matrix().apply {
                    if (rotation != 0) postRotate(rotation.toFloat())
                    if (isFront) postScale(-1f, 1f)
                }
                Bitmap.createBitmap(
                    rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true
                ).also {
                    if (it !== rawBitmap) rawBitmap.recycle()
                }
            } else {
                rawBitmap
            }

            val frame = uprightBitmap
            val frameW = frame.width
            val frameH = frame.height
            val lineX = frameW * linePosition
            frameCount++

            // 1. Run YOLOv8n ONNX person detection
            val detections = detector.detectPersons(frame)

            // 2. Update centroid tracker & check line crossings
            val trackedBase = tracker.update(detections, lineX, frameW)

            // 3. Detect faces (every N frames) & estimate gender/age via genderage.onnx
            val gaAnalyzer = genderAgeAnalyzer
            val fd = mlKitFaceDetector
            if (faceDetectionEnabled && trackedBase.isNotEmpty() && fd != null && gaAnalyzer != null) {
                if (frameCount % faceDetectInterval == 0) {
                    try {
                        val inputImage = InputImage.fromBitmap(frame, 0)
                        val faces = Tasks.await(fd.process(inputImage), 300, TimeUnit.MILLISECONDS)
                        lastFaces = faces.map { f -> RectF(f.boundingBox) }
                    } catch (_: Throwable) {
                        // Ignore occasional timeout
                    }
                }
            } else if (!faceDetectionEnabled || trackedBase.isEmpty()) {
                lastFaces = emptyList()
            }

            val enrichedPeople = trackedBase.map { person ->
                var matchedFace: RectF? = null
                var ga: GenderAgeResult? = gaAnalyzer?.cache?.get(person.id)

                if (faceDetectionEnabled && lastFaces.isNotEmpty()) {
                    // Match face whose center lies inside the upper 70% of the person box
                    val upperBottom = person.rect.top + person.rect.height() * 0.72f
                    matchedFace = lastFaces.firstOrNull { f ->
                        val fcx = f.centerX()
                        val fcy = f.centerY()
                        fcx >= person.rect.left && fcx <= person.rect.right &&
                            fcy >= person.rect.top && fcy <= upperBottom
                    }
                    if (ga == null && matchedFace != null && gaAnalyzer != null) {
                        try {
                            ga = gaAnalyzer.analyzeAndCache(person.id, frame, matchedFace)
                        } catch (_: Throwable) {
                            // Skip invalid face crop
                        }
                    }
                }

                person.copy(faceRect = matchedFace, genderAge = ga)
            }

            if (gaAnalyzer != null) {
                gaAnalyzer.clearStale(tracker.activeIds())
            }

            // 4. Record crossings & resolve any pending gender/age stats
            val crossings = tracker.consumeRecentCrossings()
            for (c in crossings) {
                val ga = gaAnalyzer?.cache?.get(c.id)
                stats.recordCrossing(c.id, c.direction, ga)
            }
            if (gaAnalyzer != null) {
                stats.updatePending(gaAnalyzer.cache)
            }

            // 5. Compute FPS
            val nowNs = System.nanoTime()
            if (lastFrameTimeNs != 0L) {
                val deltaSec = (nowNs - lastFrameTimeNs) / 1_000_000_000f
                if (deltaSec > 0f) {
                    val instantFps = 1f / deltaSec
                    smoothedFps = if (smoothedFps == 0f) instantFps else smoothedFps * 0.75f + instantFps * 0.25f
                }
            }
            lastFrameTimeNs = nowNs

            val inferMs = (nowNs - startNs) / 1_000_000
            val countIn = tracker.countIn
            val countOut = tracker.countOut
            val inside = tracker.getInside()

            // 6. Update UI & overlay
            binding.overlayView.updateResults(
                people = enrichedPeople,
                frameWidth = frameW,
                frameHeight = frameH,
                linePosition = linePosition,
                faceEnabled = faceDetectionEnabled
            )

            runOnUiThread {
                updateCountersUi(countIn, countOut, inside)
                binding.tvStatus.text = String.format(
                    Locale.US,
                    "FPS: %.1f • %dms • ONNX",
                    smoothedFps,
                    inferMs
                )
            }
        } catch (_: Throwable) {
            // Keep camera pipeline alive on transient frame issues
        } finally {
            uprightBitmap?.recycle()
            imageProxy.close()
        }
    }

    private fun updateCountersUi(countIn: Int, countOut: Int, inside: Int) {
        binding.tvCountIn.text = countIn.toString()
        binding.tvCountOut.text = countOut.toString()
        binding.tvCountInside.text = inside.toString()
    }

    private fun showStatsDialog() {
        val dialogBinding = DialogStatsBinding.inflate(LayoutInflater.from(this))
        val inside = (stats.totalIn - stats.totalOut).coerceAtLeast(0)
        dialogBinding.tvStatsSummary.text =
            "VÀO: ${stats.totalIn}   •   RA: ${stats.totalOut}   •   BÊN TRONG: $inside"

        val male = stats.genderCounts["Nam"] ?: 0
        val female = stats.genderCounts["Nữ"] ?: 0
        val totalGender = (male + female).coerceAtLeast(1)
        dialogBinding.tvGenderStats.text = buildString {
            appendLine("• Nam: $male (${male * 100 / totalGender}%)")
            append("• Nữ: $female (${female * 100 / totalGender}%)")
        }

        val totalAge = stats.ageCounts.values.sum().coerceAtLeast(1)
        dialogBinding.tvAgeStats.text = stats.ageCounts.entries.joinToString("\n") { (group, cnt) ->
            "• $group tuổi: $cnt (${cnt * 100 / totalAge}%)"
        }

        val hourly = stats.getHourlySnapshot()
        dialogBinding.tvHourlyStats.text = if (hourly.isEmpty()) {
            "Chưa có lượt người qua vạch đếm."
        } else {
            hourly.joinToString("\n") { (h, inCnt, outCnt) ->
                String.format(Locale.US, "• %02d:00 — VÀO: %d | RA: %d", h, inCnt, outCnt)
            }
        }

        val dialog = AlertDialog.Builder(this)
            .setView(dialogBinding.root)
            .setPositiveButton("Đóng", null)
            .create()

        dialogBinding.btnExportCsv.setOnClickListener {
            exportAndShareCsv()
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun exportAndShareCsv() {
        val csv = stats.toCsv()
        val dateStr = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date())
        try {
            val outFile = File(getExternalFilesDir(null), "report_$dateStr.csv")
            outFile.writeText(csv, Charsets.UTF_8)
            Toast.makeText(this, "Đã lưu: ${outFile.name}", Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {
            // Continue with share sheet even if file save fails
        }

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Báo cáo Đếm Người Thông Minh ($dateStr)")
            putExtra(Intent.EXTRA_TEXT, csv)
        }
        startActivity(Intent.createChooser(shareIntent, "Chia sẻ báo cáo CSV"))
    }

    override fun onDestroy() {
        super.onDestroy()
        modelsReady = false
        cameraExecutor.execute {
            yoloDetector?.close()
            genderAgeAnalyzer?.close()
            mlKitFaceDetector?.close()
        }
        cameraExecutor.shutdown()
    }
}
