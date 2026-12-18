package com.rootminusone8004.cardex.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.util.Size
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.material.snackbar.Snackbar
import com.rootminusone8004.cardex.R
import com.rootminusone8004.cardex.databinding.ActivityScanCardBinding
import com.rootminusone8004.cardex.scan.CardDetector
import com.rootminusone8004.cardex.scan.CardImages
import com.rootminusone8004.cardex.scan.GrayImages
import com.rootminusone8004.cardex.scan.Quad
import com.rootminusone8004.cardex.scan.QuadTracker
import com.rootminusone8004.cardex.util.applySystemBarInsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Photographs a visiting card: the front, then (optionally) the back. The card's edges are
 * found live in the preview and outlined; holding it steady takes the photo automatically.
 * Each photo first shows the outline found in it, which can be corrected by dragging corners
 * or sides, since detection may catch only part of the card. Only then is the card cut out
 * and straightened, and shown for review. Returns the straightened images in [Result].
 */
class ScanCardActivity : AppCompatActivity() {

    /** The image files of a finished scan; [back] is null when the back side was skipped. */
    data class Result(val front: File, val back: File?)

    /** Launches the scanner; yields null when the user leaves without scanning. */
    class Contract : ActivityResultContract<Unit, Result?>() {
        override fun createIntent(context: Context, input: Unit) = Intent(context, ScanCardActivity::class.java)

        override fun parseResult(resultCode: Int, intent: Intent?): Result? {
            if (resultCode != RESULT_OK || intent == null) return null
            val front = intent.getStringExtra(EXTRA_FRONT) ?: return null
            return Result(File(front), intent.getStringExtra(EXTRA_BACK)?.let(::File))
        }
    }

    private enum class Step(val front: Boolean) {
        FRONT_CAMERA(true), FRONT_REVIEW(true), FRONT_CROP(true),
        BACK_CAMERA(false), BACK_REVIEW(false), BACK_CROP(false);

        val camera get() = this == FRONT_CAMERA || this == BACK_CAMERA
        val review get() = this == FRONT_REVIEW || this == BACK_REVIEW
        val crop get() = this == FRONT_CROP || this == BACK_CROP
        fun toCamera() = if (front) FRONT_CAMERA else BACK_CAMERA
        fun toReview() = if (front) FRONT_REVIEW else BACK_REVIEW
        fun toCrop() = if (front) FRONT_CROP else BACK_CROP
    }

    /** One side of the card: the photo it was cut from, where the card is in it, and its turns. */
    private class Side(dir: File, name: String) {
        val original = File(dir, "${name}_original.jpg")
        val output = File(dir, "$name.jpg")
        var quad: Quad? = null
        var quarterTurns = 0
    }

    private lateinit var binding: ActivityScanCardBinding
    private var step = Step.FRONT_CAMERA
    private var reviewBitmap: Bitmap? = null
    private var cropSource: Bitmap? = null
    private var busy = false

    /** The corners step was opened from review (to re-adjust) rather than right after a photo. */
    private var cropFromReview = false

    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var torchOn = false
    private lateinit var cameraExecutor: ExecutorService
    private lateinit var analysisExecutor: ExecutorService

    private val tracker = QuadTracker()

    /** Live detection runs only while a camera step is showing and nothing else is going on. */
    @Volatile
    private var detecting = false

    /** Automatic capture waits until this time, so it doesn't fire the moment a step opens. */
    private var autoArmedAt = 0L
    private var autoCapture = true

    private val scanDir by lazy { File(cacheDir, "scan") }
    private val front by lazy { Side(scanDir, "front") }
    private val back by lazy { Side(scanDir, "back") }
    private val side get() = if (step.front) front else back

    private val prefs by lazy { getSharedPreferences(PREFS, MODE_PRIVATE) }

    private val requestCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera() else showNoCamera(R.string.camera_permission_needed, offerPermission = true)
    }
    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) importPhoto(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityScanCardBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets(binding.root)
        cameraExecutor = Executors.newSingleThreadExecutor()
        analysisExecutor = Executors.newSingleThreadExecutor()
        autoCapture = prefs.getBoolean(KEY_AUTO, true)

        if (savedInstanceState == null) {
            scanDir.deleteRecursively()
            scanDir.mkdirs()
        } else {
            step = Step.entries[savedInstanceState.getInt(KEY_STEP)]
            cropFromReview = savedInstanceState.getBoolean(KEY_CROP_FROM_REVIEW)
            binding.guideView.upright = savedInstanceState.getBoolean(KEY_UPRIGHT)
            restoreSide(front, savedInstanceState, "front")
            restoreSide(back, savedInstanceState, "back")
        }

        binding.btnClose.setOnClickListener { finish() }
        binding.btnCapture.setOnClickListener { capture() }
        binding.btnImport.setOnClickListener { pickImage.launch("image/*") }
        binding.btnTorch.setOnClickListener { setTorch(!torchOn) }
        binding.btnFrame.setOnClickListener { toggleFrame() }
        binding.btnAuto.setOnClickListener { toggleAuto() }
        binding.btnSkipBack.setOnClickListener { finishWith(includeBack = false) }
        binding.btnRetake.setOnClickListener { showStep(step.toCamera()) }
        binding.btnCrop.setOnClickListener {
            cropFromReview = true
            showStep(step.toCrop())
        }
        binding.btnRotate.setOnClickListener { rotateReview() }
        binding.btnAccept.setOnClickListener {
            if (step == Step.FRONT_REVIEW) showStep(Step.BACK_CAMERA) else finishWith(includeBack = true)
        }
        binding.btnCropCancel.setOnClickListener { leaveCrop() }
        binding.btnCropWhole.setOnClickListener { binding.cornerView.selectWholeImage() }
        binding.btnCropApply.setOnClickListener { applyCrop() }
        binding.btnAllowCamera.setOnClickListener { requestCamera.launch(Manifest.permission.CAMERA) }
        setUpTapToFocus()
        updateAutoButton()
        updateFrameButton()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    step == Step.FRONT_CAMERA -> finish()
                    step == Step.BACK_CAMERA -> showStep(Step.FRONT_REVIEW)
                    step.crop -> leaveCrop()
                    else -> showStep(step.toCamera())
                }
            }
        })

        showStep(step)
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
            showNoCamera(R.string.camera_unavailable, offerPermission = false)
        } else if (hasCameraPermission()) {
            startCamera()
        } else {
            requestCamera.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_STEP, step.ordinal)
        outState.putBoolean(KEY_CROP_FROM_REVIEW, cropFromReview)
        outState.putBoolean(KEY_UPRIGHT, binding.guideView.upright)
        saveSide(front, outState, "front")
        saveSide(back, outState, "back")
    }

    private fun saveSide(s: Side, out: Bundle, key: String) {
        s.quad?.let { out.putFloatArray("${key}_quad", it.toArray()) }
        out.putInt("${key}_turns", s.quarterTurns)
    }

    private fun restoreSide(s: Side, state: Bundle, key: String) {
        s.quad = state.getFloatArray("${key}_quad")?.let(Quad::fromArray)
        s.quarterTurns = state.getInt("${key}_turns")
    }

    override fun onDestroy() {
        super.onDestroy()
        detecting = false
        cameraExecutor.shutdown()
        analysisExecutor.shutdown()
    }

    // region Steps

    private fun showStep(next: Step) {
        step = next
        val onBack = !next.front

        binding.layoutCameraControls.isVisible = next.camera
        binding.layoutReviewControls.isVisible = next.review
        binding.layoutCropControls.isVisible = next.crop
        binding.guideView.isVisible = next.camera
        binding.ivCaptured.isVisible = next.review
        binding.cornerView.isVisible = next.crop
        binding.btnSkipBack.isVisible = next == Step.BACK_CAMERA

        styleStepPill(binding.tvStepFront, active = !onBack, done = onBack)
        styleStepPill(binding.tvStepBack, active = onBack, done = false)

        if (next == Step.FRONT_REVIEW) {
            binding.btnAccept.setText(R.string.action_next_back)
            binding.btnAccept.setIconResource(R.drawable.ic_arrow_forward)
        } else if (next == Step.BACK_REVIEW) {
            binding.btnAccept.setText(R.string.action_done)
            binding.btnAccept.setIconResource(R.drawable.ic_check)
        }

        if (next.camera) {
            tracker.reset()
            binding.guideView.detected = null
            binding.guideView.steadiness = 0f
            autoArmedAt = SystemClock.elapsedRealtime() + AUTO_ARM_DELAY
            detecting = !busy
        } else {
            detecting = false
            setTorch(false)
        }

        if (next.review) {
            reviewBitmap = CardImages.load(side.output)
            if (reviewBitmap == null) {
                showStep(next.toCamera())
                return
            }
            binding.ivCaptured.setImageBitmap(reviewBitmap)
        } else {
            binding.ivCaptured.setImageDrawable(null)
            reviewBitmap = null
        }

        if (next.crop) {
            val source = CardImages.load(side.original)
            if (source == null) {
                showStep(next.toCamera())
                return
            }
            binding.btnCropCancel.setText(if (cropFromReview) R.string.action_cancel else R.string.action_retake)
            cropSource = source
            binding.cornerView.setImage(source, side.quad ?: Quad.fromRect(0f, 0f, 1f, 1f))
        } else {
            cropSource = null
        }

        updateHint()
    }

    private fun updateHint() {
        val found = binding.guideView.detected != null
        binding.tvHint.setText(
            when {
                step.crop -> R.string.hint_crop
                step == Step.FRONT_REVIEW -> R.string.hint_review_front
                step == Step.BACK_REVIEW -> R.string.hint_review_back
                found && autoCapture -> R.string.hint_hold_steady
                found -> R.string.hint_card_found
                step == Step.FRONT_CAMERA -> R.string.hint_front
                else -> R.string.hint_back
            }
        )
    }

    /** Orange for the side being scanned, grey otherwise; a finished side keeps white text. */
    private fun styleStepPill(pill: TextView, active: Boolean, done: Boolean) {
        val bg = if (active) R.color.primaryOrange else R.color.customSurfaceElevated
        pill.backgroundTintList = ContextCompat.getColorStateList(this, bg)
        pill.setTextColor(ContextCompat.getColor(this, if (active || done) R.color.white else R.color.textSecondary))
    }

    private fun finishWith(includeBack: Boolean) {
        if (!front.output.exists()) return
        setResult(
            RESULT_OK,
            Intent().putExtra(EXTRA_FRONT, front.output.absolutePath)
                .putExtra(EXTRA_BACK, back.output.takeIf { includeBack && it.exists() }?.absolutePath),
        )
        finish()
    }

    private fun toggleFrame() {
        binding.guideView.upright = !binding.guideView.upright
        updateFrameButton()
    }

    private fun updateFrameButton() {
        binding.btnFrame.setImageResource(
            if (binding.guideView.upright) R.drawable.ic_crop_landscape else R.drawable.ic_crop_portrait
        )
    }

    private fun toggleAuto() {
        autoCapture = !autoCapture
        prefs.edit().putBoolean(KEY_AUTO, autoCapture).apply()
        updateAutoButton()
        updateHint()
        Toast.makeText(this, if (autoCapture) R.string.auto_on else R.string.auto_off, Toast.LENGTH_SHORT).show()
    }

    private fun updateAutoButton() {
        binding.btnAuto.backgroundTintList = ContextCompat.getColorStateList(
            this, if (autoCapture) R.color.primaryOrange else R.color.customSurfaceElevated,
        )
        binding.btnAuto.setTextColor(
            ContextCompat.getColor(this, if (autoCapture) R.color.white else R.color.textSecondary)
        )
        binding.btnAuto.isSelected = autoCapture
    }

    private fun setBusy(value: Boolean) {
        busy = value
        detecting = !value && step.camera
        binding.progress.isVisible = value
        binding.btnCapture.isEnabled = !value && camera != null
        binding.btnImport.isEnabled = !value
        binding.btnRotate.isEnabled = !value
        binding.btnCrop.isEnabled = !value
        binding.btnAccept.isEnabled = !value
        binding.btnCropApply.isEnabled = !value
        binding.btnCropWhole.isEnabled = !value
        binding.btnCropCancel.isEnabled = !value
    }

    // endregion

    // region Camera

    private fun hasCameraPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun showNoCamera(message: Int, offerPermission: Boolean) {
        binding.layoutNoCamera.isVisible = true
        binding.tvNoCamera.setText(message)
        binding.btnAllowCamera.isVisible = offerPermission
        binding.btnCapture.isEnabled = false
        binding.btnTorch.isEnabled = false
        binding.btnFrame.isEnabled = false
        binding.btnAuto.isEnabled = false
    }

    private fun startCamera() {
        binding.layoutNoCamera.isVisible = false
        binding.btnFrame.isEnabled = true
        binding.btnAuto.isEnabled = true
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = runCatching { future.get() }.getOrNull()
            if (provider == null) {
                showNoCamera(R.string.camera_unavailable, offerPermission = false)
                return@addListener
            }
            // The view port is known once the preview has been laid out.
            binding.previewView.post { bindCamera(provider) }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCamera(provider: ProcessCameraProvider) {
        val viewPort = binding.previewView.viewPort ?: return
        val fourThree = AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
        val preview = Preview.Builder()
            .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(fourThree).build())
            .build()
            .also { it.setSurfaceProvider(binding.previewView.surfaceProvider) }
        val capture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(fourThree)
                    .setResolutionStrategy(
                        ResolutionStrategy(Size(3264, 2448), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
                    )
                    .build()
            )
            .setTargetRotation(binding.previewView.display?.rotation ?: 0)
            .build()
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(fourThree)
                    .setResolutionStrategy(
                        ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                    )
                    .build()
            )
            .build()
            .also { it.setAnalyzer(analysisExecutor, ::analyze) }

        // One view port for everything, so frames, photos and the preview all show the same area
        // and a position found in a frame applies to the photo and to the screen.
        fun group(withAnalysis: Boolean) = UseCaseGroup.Builder()
            .setViewPort(viewPort)
            .addUseCase(preview)
            .addUseCase(capture)
            .apply { if (withAnalysis) addUseCase(analysis) }
            .build()

        camera = try {
            provider.unbindAll()
            provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, group(withAnalysis = true))
        } catch (e: Exception) {
            // Some cameras can't stream three outputs at once: scan without live detection.
            runCatching {
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, group(withAnalysis = false))
            }.getOrNull()
        }
        if (camera == null) {
            showNoCamera(R.string.camera_unavailable, offerPermission = false)
            return
        }
        imageCapture = capture
        binding.btnCapture.isEnabled = !busy
        val hasFlash = camera?.cameraInfo?.hasFlashUnit() == true
        binding.btnTorch.isEnabled = hasFlash
        binding.btnTorch.alpha = if (hasFlash) 1f else 0.4f
    }

    /** Runs on the analysis thread for each preview frame. */
    private fun analyze(frame: ImageProxy) {
        if (!detecting) {
            frame.close()
            return
        }
        val quad = try {
            val gray = GrayImages.fromLuma(frame, CardDetector.LIVE_SIZE)
            CardDetector.detect(gray)?.rotateFractions(frame.imageInfo.rotationDegrees)
        } catch (e: Exception) {
            null
        } finally {
            frame.close()
        }
        runOnUiThread { onFrameDetected(quad) }
    }

    private fun onFrameDetected(quad: Quad?) {
        if (!detecting || isFinishing) return
        val now = SystemClock.elapsedRealtime()
        val wasFound = binding.guideView.detected != null
        tracker.update(quad, now)
        binding.guideView.detected = tracker.quad
        val steady = if (autoCapture && now >= autoArmedAt) tracker.steadiness(now) else 0f
        binding.guideView.steadiness = steady
        if (wasFound != (tracker.quad != null)) updateHint()
        if (steady >= 1f && !busy && imageCapture != null) {
            binding.root.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            capture()
        }
    }

    private fun setTorch(on: Boolean) {
        val cam = camera ?: return
        if (!cam.cameraInfo.hasFlashUnit()) return
        torchOn = on
        cam.cameraControl.enableTorch(on)
        binding.btnTorch.setImageResource(if (on) R.drawable.ic_flash_on else R.drawable.ic_flash_off)
        binding.btnTorch.imageTintList = ContextCompat.getColorStateList(
            this, if (on) R.color.primaryOrangeLight else R.color.textPrimary,
        )
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setUpTapToFocus() {
        binding.guideView.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                val point = binding.previewView.meteringPointFactory.createPoint(event.x, event.y)
                camera?.cameraControl?.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
            }
            true
        }
    }

    private fun capture() {
        val capture = imageCapture ?: return
        if (busy || !step.camera) return
        val target = side
        val cameraStep = step
        // Fallbacks if the card isn't found in the photo itself: where it was in the preview,
        // else the guide frame.
        val live = tracker.quad
        val guide = CardImages.guideQuad(binding.guideView.guideFraction())
        setBusy(true)
        lifecycleScope.launch {
            try {
                val image = takePicture(capture)
                withContext(Dispatchers.Default) {
                    val photo = image.use { CardImages.visibleFrame(it) }
                    val found = CardDetector.detect(GrayImages.fromBitmap(photo, CardDetector.CAPTURE_SIZE))
                    keep(target, photo, found ?: live ?: guide)
                }
                openCorners(cameraStep)
            } catch (e: Exception) {
                Snackbar.make(binding.root, getString(R.string.capture_failed, e.message), Snackbar.LENGTH_LONG).show()
            } finally {
                setBusy(false)
            }
        }
    }

    private suspend fun takePicture(capture: ImageCapture): ImageProxy = suspendCancellableCoroutine { cont ->
        capture.takePicture(cameraExecutor, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                if (cont.isActive) cont.resume(image) else image.close()
            }

            override fun onError(exception: ImageCaptureException) {
                if (cont.isActive) cont.resumeWithException(exception)
            }
        })
    }

    /**
     * Stores [photo] as the side's original with the outline found in it, to be checked on the
     * corners step before anything is cut. Recycles [photo].
     */
    private fun keep(target: Side, photo: Bitmap, quad: Quad) {
        CardImages.save(photo, target.original)
        target.output.delete()
        target.quad = quad
        target.quarterTurns = 0
        photo.recycle()
    }

    /** After a photo: show it with the outline found so it can be corrected before cropping. */
    private fun openCorners(cameraStep: Step) {
        cropFromReview = false
        showStep(cameraStep.toCrop())
    }

    /** Back or cancel on the corners step: to review when re-adjusting, else take the photo again. */
    private fun leaveCrop() {
        if (cropFromReview && side.output.exists()) showStep(step.toReview())
        else showStep(step.toCamera())
    }

    // endregion

    // region Gallery, review and corners

    private fun importPhoto(uri: Uri) {
        val target = side
        val cameraStep = step.toCamera()
        setBusy(true)
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.Default) {
                runCatching {
                    val photo = CardImages.decode(this@ScanCardActivity, uri) ?: return@runCatching false
                    val found = CardDetector.detect(GrayImages.fromBitmap(photo, CardDetector.CAPTURE_SIZE))
                    keep(target, photo, found ?: Quad.fromRect(0f, 0f, 1f, 1f))
                    true
                }.getOrDefault(false)
            }
            setBusy(false)
            if (ok) openCorners(cameraStep)
            else Snackbar.make(binding.root, R.string.import_failed, Snackbar.LENGTH_LONG).show()
        }
    }

    private fun rotateReview() {
        val bitmap = reviewBitmap ?: return
        val target = side
        setBusy(true)
        lifecycleScope.launch {
            val rotated = withContext(Dispatchers.Default) {
                CardImages.rotate(bitmap, 90, keepSource = true).also { CardImages.save(it, target.output) }
            }
            target.quarterTurns = (target.quarterTurns + 1) % 4
            reviewBitmap = rotated
            binding.ivCaptured.setImageBitmap(rotated)
            setBusy(false)
        }
    }

    private fun applyCrop() {
        val source = cropSource ?: return
        val target = side
        val quad = binding.cornerView.quad
        val reviewStep = step.toReview()
        setBusy(true)
        lifecycleScope.launch {
            withContext(Dispatchers.Default) {
                val card = CardImages.straighten(source, quad, target.quarterTurns)
                CardImages.save(card, target.output)
                card.recycle()
            }
            target.quad = quad
            cropFromReview = false
            setBusy(false)
            showStep(reviewStep)
        }
    }

    // endregion

    companion object {
        private const val EXTRA_FRONT = "front"
        private const val EXTRA_BACK = "back"
        private const val KEY_STEP = "step"
        private const val KEY_UPRIGHT = "upright"
        private const val KEY_CROP_FROM_REVIEW = "crop_from_review"
        private const val PREFS = "scan"
        private const val KEY_AUTO = "auto_capture"
        private const val AUTO_ARM_DELAY = 1200L
    }
}
