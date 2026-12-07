package com.luma.camera.android

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.util.Rational
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CameraCharacteristics
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.label.ImageLabel
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import com.luma.camera.App
import com.luma.camera.analysis.CaptureTimerOptions
import com.luma.camera.analysis.CaptureBurstOptions
import com.luma.camera.analysis.ManualExposureOptions
import com.luma.camera.analysis.ManualFocusOptions
import com.luma.camera.analysis.ExposureMeterAnalyzer
import com.luma.camera.analysis.LightingSceneAnalyzer
import com.luma.camera.analysis.WhiteBalancePreset
import com.luma.camera.analysis.FocusPeakingAnalyzer
import com.luma.camera.analysis.FocusPeakingPoint
import com.luma.camera.analysis.ZebraExposureAnalyzer
import com.luma.camera.analysis.ZebraMark
import com.luma.camera.analysis.CompositionAnalyzer
import com.luma.camera.analysis.CompositionInput
import com.luma.camera.analysis.PhotoQualityAnalyzer
import com.luma.camera.analysis.PhotoQualityInput
import com.luma.camera.analysis.SceneAdviceInput
import com.luma.camera.analysis.SceneAdvisor
import com.luma.camera.analysis.GuidedShootingDirector
import com.luma.camera.analysis.GuidedShootingInput
import com.luma.camera.analysis.GuidedShootingState
import com.luma.camera.analysis.GuidedStage
import com.luma.camera.analysis.SceneClassifier
import com.luma.camera.analysis.SceneLabelInput
import com.luma.camera.analysis.DetectedSubjectInput
import com.luma.camera.analysis.SubjectCompositionAnalyzer
import com.luma.camera.analysis.SubjectTrackingSmoother
import com.luma.camera.analysis.TrackingBox
import com.luma.camera.analysis.ShootingIntent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

private const val TAG = "LumaCamera"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableImmersiveCameraUi()
        setContent { LumaCameraApplication() }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enableImmersiveCameraUi()
    }

    private fun enableImmersiveCameraUi() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}

@Composable
private fun LumaCameraApplication() {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var captureAction by remember { mutableStateOf<((Int, Int) -> Unit)?>(null) }
    var zoomAction by remember { mutableStateOf<((Float) -> Unit)?>(null) }
    var exposureAction by remember { mutableStateOf<((Int) -> Unit)?>(null) }
    var manualExposureAction by remember { mutableStateOf<((Boolean, Int, Long) -> Unit)?>(null) }
    var manualExposureSupported by remember { mutableStateOf(false) }
    var manualExposureEnabled by remember { mutableStateOf(false) }
    var manualIsoRange by remember { mutableStateOf(100..800) }
    var manualIso by remember { mutableStateOf(100) }
    var manualShutterNs by remember { mutableStateOf(16_666_667L) }
    var manualShutterMinNs by remember { mutableStateOf(500_000L) }
    var manualShutterMaxNs by remember { mutableStateOf(30_000_000_000L) }
    var manualFocusAction by remember { mutableStateOf<((Boolean, Float) -> Unit)?>(null) }
    var manualFocusSupported by remember { mutableStateOf(false) }
    var manualFocusEnabled by remember { mutableStateOf(false) }
    var manualFocusDistance by remember { mutableStateOf(0f) }
    var minimumFocusDistance by remember { mutableStateOf(0f) }
    var exposureHistogram by remember { mutableStateOf(emptyList<Float>()) }
    var exposureWarning by remember { mutableStateOf("노출 분포 분석 중…") }
    var whiteBalanceAction by remember { mutableStateOf<((WhiteBalancePreset) -> Unit)?>(null) }
    var whiteBalancePresets by remember { mutableStateOf(emptyList<WhiteBalancePreset>()) }
    var selectedWhiteBalancePreset by remember { mutableStateOf(WhiteBalancePreset.AUTO) }
    var focusPeakingEnabled by remember { mutableStateOf(false) }
    var focusPeakingPoints by remember { mutableStateOf(emptyList<FocusPeakingPoint>()) }
    var zebraExposureEnabled by remember { mutableStateOf(false) }
    var zebraMarks by remember { mutableStateOf(emptyList<ZebraMark>()) }
    var lowLightBoostSupported by remember { mutableStateOf(false) }
    var lowLightBoostEnabled by remember { mutableStateOf(false) }
    var lowLightBoostAction by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    var torchAction by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    var captureStatus by remember { mutableStateOf("카메라 초기화 중…") }
    var zoomRatio by remember { mutableStateOf(1f) }
    var minZoomRatio by remember { mutableStateOf(1f) }
    var maxZoomRatio by remember { mutableStateOf(1f) }
    var exposureIndex by remember { mutableStateOf(0) }
    var minExposureIndex by remember { mutableStateOf(0) }
    var maxExposureIndex by remember { mutableStateOf(0) }
    var faceGuidance by remember { mutableStateOf("인물 모드에서만 얼굴을 분석합니다.") }
    var captureAspectRatio by remember { mutableStateOf("3:4") }
    var faceCenterX by remember { mutableStateOf(0.5) }
    var faceCenterY by remember { mutableStateOf(0.5) }
    var faceArea by remember { mutableStateOf(0.0) }
    var detectedSubjectGuidance by remember { mutableStateOf("") }
    var detectedSubjectAreaRatio by remember { mutableStateOf(0.0) }
    var aiGuideAspectRatio by remember { mutableStateOf(1.0) }
    var guidedAnalysisFrame by remember { mutableStateOf(0L) }
    var lastProcessedGuidanceFrame by remember { mutableStateOf(0L) }
    var aiGuideCenterX by remember { mutableStateOf(0.5) }
    var aiGuideCenterY by remember { mutableStateOf(0.5) }
    var aiGuideAreaRatio by remember { mutableStateOf(0.0) }
    var aiGuideSubjectLabel by remember { mutableStateOf<String?>(null) }
    var aiGuideMissedFrames by remember { mutableStateOf(0) }
    var aiGuideSubjectCount by remember { mutableStateOf(0) }
    var aiGuideTargetX by remember { mutableStateOf(0.66) }
    var aiGuideTargetY by remember { mutableStateOf(0.54) }
    var aiGuideBoxLeft by remember { mutableStateOf(0.35) }
    var aiGuideBoxTop by remember { mutableStateOf(0.35) }
    var aiGuideBoxRight by remember { mutableStateOf(0.65) }
    var aiGuideBoxBottom by remember { mutableStateOf(0.65) }
    var aiGuideTargetLocked by remember { mutableStateOf(false) }
    var focusPointX by remember { mutableStateOf(0.5) }
    var focusPointY by remember { mutableStateOf(0.5) }
    var focusPointVisible by remember { mutableStateOf(false) }
    var horizonTilt by remember { mutableStateOf(0f) }
    var cameraPitchDegrees by remember { mutableStateOf(0f) }
    var shootingIntent by remember { mutableStateOf(ShootingIntent.PORTRAIT) }
    var guidedShootingState by remember { mutableStateOf<GuidedShootingState?>(null) }
    var photoQualitySummary by remember { mutableStateOf("") }
    var photoQualityLines by remember { mutableStateOf(emptyList<String>()) }
    var cameraCapabilitySummary by remember { mutableStateOf("카메라 지원 기능 확인 중…") }
    var sceneRecognitionSummary by remember { mutableStateOf("온디바이스 장면 분석 준비 중…") }
    var recognizedShootingIntent by remember { mutableStateOf<ShootingIntent?>(null) }
    var torchEnabled by remember { mutableStateOf(false) }
    var captureTimerSeconds by remember { mutableStateOf(0) }
    var captureBurstCount by remember { mutableStateOf(1) }
    var gridMode by remember { mutableStateOf("삼분할") }
    var lensFacing by remember { mutableStateOf(CameraSelector.LENS_FACING_BACK) }
    val qualityExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(qualityExecutor) { onDispose { qualityExecutor.shutdownNow() } }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPermission = granted
        captureStatus = if (granted) "카메라 권한 허용됨" else "카메라 권한이 거부되었습니다."
    }
    LaunchedEffect(Unit) {
        if (!hasCameraPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }
    LaunchedEffect(lensFacing) {
        manualExposureEnabled = false
        manualExposureSupported = false
        manualExposureAction = null
        manualFocusEnabled = false
        manualFocusSupported = false
        manualFocusAction = null
        whiteBalanceAction = null
        whiteBalancePresets = emptyList()
        selectedWhiteBalancePreset = WhiteBalancePreset.AUTO
        lowLightBoostSupported = false
        lowLightBoostEnabled = false
        lowLightBoostAction = null
        focusPeakingPoints = emptyList()
        zebraMarks = emptyList()
    }

    val sensorManager = remember(context) { context.getSystemService(SensorManager::class.java) }
    DisposableEffect(sensorManager) {
        val sensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val listener = object : SensorEventListener {
            private val rotation = FloatArray(9)
            private val remapped = FloatArray(9)
            private val orientation = FloatArray(3)
            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rotation, event.values)
                val displayRotation = (context.getSystemService(android.view.WindowManager::class.java)?.defaultDisplay?.rotation ?: Surface.ROTATION_0)
                val axes = when (displayRotation) {
                    Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                    Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                    Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                    else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
                }
                if (SensorManager.remapCoordinateSystem(rotation, axes.first, axes.second, remapped)) {
                    SensorManager.getOrientation(remapped, orientation)
                    cameraPitchDegrees = Math.toDegrees(orientation[1].toDouble()).toFloat().coerceIn(-90f, 90f)
                    val degrees = Math.toDegrees(orientation[2].toDouble()).toFloat()
                    horizonTilt = if (abs(degrees) > 90f) (if (degrees > 0) degrees - 180f else degrees + 180f) else degrees
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (sensor != null) sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sensorManager.unregisterListener(listener) }
    }

    val guidedSubjectDetected = if (shootingIntent == ShootingIntent.PORTRAIT) faceArea > 0.001 else detectedSubjectAreaRatio > 0.001
    val guidedSubjectArea = if (shootingIntent == ShootingIntent.PORTRAIT) faceArea else detectedSubjectAreaRatio
    val guidedSubjectX = if (shootingIntent == ShootingIntent.PORTRAIT) faceCenterX else aiGuideCenterX
    val guidedSubjectY = if (shootingIntent == ShootingIntent.PORTRAIT) faceCenterY else aiGuideCenterY
    LaunchedEffect(guidedAnalysisFrame, shootingIntent) {
        if (guidedAnalysisFrame <= lastProcessedGuidanceFrame) return@LaunchedEffect
        lastProcessedGuidanceFrame = guidedAnalysisFrame
        val guidedInput = GuidedShootingInput(
            intent = shootingIntent,
            cameraPitchDegrees = cameraPitchDegrees.toDouble(),
            currentZoomRatio = zoomRatio,
            minZoomRatio = minZoomRatio,
            maxZoomRatio = maxZoomRatio,
            detectedObjectAreaRatio = guidedSubjectArea,
            subjectCenterX = guidedSubjectX,
            subjectCenterY = guidedSubjectY,
            subjectDetected = guidedSubjectDetected,
            subjectAspectRatio = if (shootingIntent == ShootingIntent.PORTRAIT) 0.75 else aiGuideAspectRatio,
            horizonTiltDegrees = horizonTilt.toDouble(),
            visibleSubjectCount = aiGuideSubjectCount
        )
        val previous = guidedShootingState ?: GuidedShootingDirector.start(guidedInput)
        guidedShootingState = GuidedShootingDirector.advance(previous, guidedInput)
        if (guidedShootingState?.stage == GuidedStage.COMPOSITION) {
            aiGuideTargetX = guidedShootingState?.targetCenterX ?: aiGuideTargetX
            aiGuideTargetY = guidedShootingState?.targetCenterY ?: aiGuideTargetY
            aiGuideTargetLocked = true
        }
    }

    val composition = CompositionAnalyzer.analyze(
        CompositionInput(faceCenterX, faceCenterY, faceArea, horizonTilt.toDouble())
    )
    val compositionHint = composition.suggestions.firstOrNull() ?: "현재 구도를 유지하며 촬영해 보세요."
    val sceneAdvice = SceneAdvisor.advise(
        SceneAdviceInput(
            intent = shootingIntent,
            subjectCenterX = faceCenterX,
            subjectCenterY = faceCenterY,
            subjectAreaRatio = faceArea,
            horizonTiltDegrees = horizonTilt.toDouble(),
            currentZoomRatio = zoomRatio,
            minZoomRatio = minZoomRatio,
            maxZoomRatio = maxZoomRatio,
            cameraPitchDegrees = cameraPitchDegrees.toDouble(),
            detectedObjectAreaRatio = detectedSubjectAreaRatio
        )
    )
    val guidance = if (faceArea <= 0.0) listOf(faceGuidance, detectedSubjectGuidance).filter { it.isNotBlank() && it != "인물 모드에서만 얼굴을 분석합니다." }.joinToString(" · ").ifBlank { faceGuidance } else {
        val framingHint = when {
            faceArea < 0.025 -> "피사체가 작아요 · 한 단계 가까이 또는 줌 인"
            faceArea > 0.22 -> "얼굴이 화면을 많이 차지해요 · 한 걸음 뒤로 또는 줌 아웃"
            else -> "얼굴 크기가 적절해요 · 삼분할 위치를 확인하세요"
        }
        val tiltHint = when {
            abs(horizonTilt) > 4f -> "수평을 맞춰보세요"
            else -> "수평 양호"
        }
        "$framingHint  ·  $tiltHint  ·  $compositionHint"
    }

    Box(Modifier.fillMaxSize()) {
    App(
        isFrontCamera = lensFacing == CameraSelector.LENS_FACING_FRONT,
        onToggleCamera = { lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK },
        onCaptureClick = { captureAction?.invoke(captureTimerSeconds, captureBurstCount) },
        captureTimerSeconds = captureTimerSeconds,
        onCaptureTimerChange = { captureTimerSeconds = it },
        captureBurstCount = captureBurstCount,
        onCaptureBurstCountChange = { captureBurstCount = it },
        gridMode = gridMode,
        onGridModeChange = { gridMode = it },
        captureStatus = captureStatus,
        zoomRatio = zoomRatio,
        minZoomRatio = minZoomRatio,
        maxZoomRatio = maxZoomRatio,
        onZoomChange = { zoomAction?.invoke(it) },
        exposureIndex = exposureIndex,
        minExposureIndex = minExposureIndex,
        maxExposureIndex = maxExposureIndex,
        onExposureChange = { exposureAction?.invoke(it) },
        manualExposureSupported = manualExposureSupported,
        manualExposureEnabled = manualExposureEnabled,
        manualIso = manualIso,
        manualIsoMin = manualIsoRange.first,
        manualIsoMax = manualIsoRange.last,
        manualShutterNs = manualShutterNs,
        manualShutterMinNs = manualShutterMinNs,
        manualShutterMaxNs = manualShutterMaxNs,
        onManualIsoChange = { value ->
            manualIso = value
            if (manualExposureEnabled && !lowLightBoostEnabled) manualExposureAction?.invoke(true, value, manualShutterNs)
        },
        onManualShutterChange = { value ->
            manualShutterNs = value
            if (manualExposureEnabled && !lowLightBoostEnabled) manualExposureAction?.invoke(true, manualIso, value)
        },
        onManualExposureToggle = { enabled ->
            if (enabled && lowLightBoostEnabled) {
                captureStatus = "수동 노출을 사용하려면 먼저 저조도 부스트를 해제하세요."
            } else {
                manualExposureEnabled = enabled
                manualExposureAction?.invoke(enabled, manualIso, manualShutterNs)
            }
        },
        onApplyManualExposure = {
            if (lowLightBoostEnabled) {
                captureStatus = "수동 노출을 사용하려면 먼저 저조도 부스트를 해제하세요."
            } else {
                manualExposureAction?.invoke(true, manualIso, manualShutterNs)
            }
        },
        manualFocusSupported = manualFocusSupported,
        manualFocusEnabled = manualFocusEnabled,
        manualFocusDistance = manualFocusDistance,
        minimumFocusDistance = minimumFocusDistance,
        onManualFocusToggle = { enabled ->
            manualFocusEnabled = enabled
            manualFocusAction?.invoke(enabled, manualFocusDistance)
        },
        onManualFocusDistanceChange = { manualFocusDistance = it },
        onApplyManualFocus = { manualFocusAction?.invoke(true, manualFocusDistance) },
        whiteBalancePresets = whiteBalancePresets,
        selectedWhiteBalancePreset = selectedWhiteBalancePreset,
        onWhiteBalancePresetChange = { preset ->
            selectedWhiteBalancePreset = preset
            whiteBalanceAction?.invoke(preset)
        },
        exposureHistogram = exposureHistogram,
        exposureWarning = exposureWarning,
        focusPeakingEnabled = focusPeakingEnabled,
        focusPeakingPoints = focusPeakingPoints,
        onFocusPeakingToggle = { enabled ->
            focusPeakingEnabled = enabled
            if (!enabled) focusPeakingPoints = emptyList()
        },
        zebraExposureEnabled = zebraExposureEnabled,
        zebraMarks = zebraMarks,
        onZebraExposureToggle = { enabled ->
            zebraExposureEnabled = enabled
            if (!enabled) zebraMarks = emptyList()
        },
        lowLightBoostSupported = lowLightBoostSupported,
        lowLightBoostEnabled = lowLightBoostEnabled,
        onLowLightBoostToggle = { enabled ->
            if (enabled && manualExposureEnabled) {
                captureStatus = "저조도 부스트를 사용하려면 먼저 수동 노출을 자동으로 전환하세요."
            } else {
                lowLightBoostAction?.invoke(enabled)
            }
        },
        horizonTiltDegrees = horizonTilt,
        compositionGuidance = guidance,
        shootingIntent = shootingIntent,
        onShootingIntentChange = { intent ->
            shootingIntent = intent
            guidedShootingState = null
            faceArea = 0.0
            aiGuideAreaRatio = 0.0
            aiGuideTargetLocked = false
            aiGuideMissedFrames = 0
            aiGuideSubjectCount = 0
            aiGuideSubjectLabel = null
            aiGuideTargetX = 0.66
            aiGuideTargetY = if (intent == ShootingIntent.PORTRAIT) 0.42 else 0.54
            aiGuideBoxLeft = 0.35
            aiGuideBoxTop = 0.35
            aiGuideBoxRight = 0.65
            aiGuideBoxBottom = 0.65
            detectedSubjectGuidance = ""
            detectedSubjectAreaRatio = 0.0
            aiGuideAspectRatio = 1.0
            guidedAnalysisFrame += 1L
            faceGuidance = if (intent == ShootingIntent.PORTRAIT) "인물 모드 · 얼굴 구도 분석" else "${intent.label} 피사체 위치 분석 중"
        },
        captureAspectRatio = captureAspectRatio,
        onCaptureAspectRatioChange = { captureAspectRatio = it },
        aiGuideCenterX = aiGuideCenterX,
        aiGuideCenterY = aiGuideCenterY,
        aiGuideAreaRatio = aiGuideAreaRatio,
        aiGuideTargetX = aiGuideTargetX,
        aiGuideTargetY = aiGuideTargetY,
        aiGuideBoxLeft = aiGuideBoxLeft,
        aiGuideBoxTop = aiGuideBoxTop,
        aiGuideBoxRight = aiGuideBoxRight,
        aiGuideBoxBottom = aiGuideBoxBottom,
        focusPointX = focusPointX,
        focusPointY = focusPointY,
        focusPointVisible = focusPointVisible,
        updateContent = { AppUpdateController() },
        adviceSummary = guidedShootingState?.instruction ?: sceneAdvice.summary,
        adviceLines = if (guidedShootingState?.stage == GuidedStage.READY) listOf("최종 점검: 초점·노출·수평·배경 가장자리") else sceneAdvice.recommendations.filterNot { it.contains("추천 배율") },
        suggestedZoomRatio = if (guidedShootingState?.stage == GuidedStage.ZOOM) guidedShootingState?.targetZoomRatio else null,
        onApplySuggestedZoom = { zoomAction?.invoke(it) },
        photoQualitySummary = photoQualitySummary,
        photoQualityLines = photoQualityLines,
        cameraCapabilitySummary = cameraCapabilitySummary,
        sceneRecognitionSummary = sceneRecognitionSummary,
        recognizedShootingIntent = recognizedShootingIntent,
        onApplyRecognizedScene = { intent ->
            shootingIntent = intent
            guidedShootingState = null
            faceArea = 0.0
            aiGuideAreaRatio = 0.0
            detectedSubjectAreaRatio = 0.0
            aiGuideTargetLocked = false
            aiGuideMissedFrames = 0
            aiGuideSubjectCount = 0
            aiGuideSubjectLabel = null
            aiGuideTargetX = 0.66
            aiGuideTargetY = if (intent == ShootingIntent.PORTRAIT) 0.42 else 0.54
            aiGuideBoxLeft = 0.35
            aiGuideBoxTop = 0.35
            aiGuideBoxRight = 0.65
            aiGuideBoxBottom = 0.65
            detectedSubjectGuidance = ""
            aiGuideAspectRatio = 1.0
            guidedAnalysisFrame += 1L
        },
        torchEnabled = torchEnabled,
        onTorchToggle = { enabled -> torchAction?.invoke(enabled) },
        cameraPreview = {
            if (hasCameraPermission) {
                CameraPreview(
                    shootingIntent = shootingIntent,
                    captureAspectRatio = captureAspectRatio,
                    onCaptureActionAvailable = { captureAction = it },
                    onCaptureStatus = { captureStatus = it },
                    onZoomActionAvailable = { zoomAction = it },
                    onExposureActionAvailable = { exposureAction = it },
                    onManualExposureActionAvailable = { manualExposureAction = it },
                    onManualFocusActionAvailable = { manualFocusAction = it },
                    onWhiteBalanceActionAvailable = { whiteBalanceAction = it },
                    onWhiteBalancePresets = { presets ->
                        whiteBalancePresets = presets
                        if (selectedWhiteBalancePreset !in presets) {
                            val fallback = presets.firstOrNull() ?: WhiteBalancePreset.AUTO
                            selectedWhiteBalancePreset = fallback
                            if (fallback in presets) whiteBalanceAction?.invoke(fallback)
                        }
                    },
                    onRestoreWhiteBalance = { whiteBalanceAction?.invoke(selectedWhiteBalancePreset) },
                    onRestoreManualFocus = { if (manualFocusEnabled) manualFocusAction?.invoke(true, manualFocusDistance) },
                    onManualFocusSupport = { supported, maximum ->
                        manualFocusSupported = supported
                        minimumFocusDistance = maximum
                        manualFocusDistance = manualFocusDistance.coerceIn(0f, maximum)
                        if (!supported) manualFocusEnabled = false
                    },
                    onFocusPeakingPoints = { points -> focusPeakingPoints = points },
                    focusPeakingEnabled = focusPeakingEnabled,
                    zebraExposureEnabled = zebraExposureEnabled,
                    onZebraMarks = { marks -> zebraMarks = marks },
                    onExposureMeter = { histogram, warning ->
                        exposureHistogram = histogram
                        exposureWarning = warning
                    },
                    onManualExposureSupport = { supported, minimum, maximum, shutterMinimum, shutterMaximum ->
                        val uiShutterMinimum = maxOf(500_000L, shutterMinimum)
                        val uiShutterMaximum = minOf(30_000_000_000L, shutterMaximum)
                        manualExposureSupported = supported && uiShutterMaximum >= uiShutterMinimum
                        if (manualExposureSupported) {
                            manualIsoRange = minimum..maximum
                            manualIso = manualIso.coerceIn(minimum, maximum)
                            manualShutterMinNs = uiShutterMinimum
                            manualShutterMaxNs = uiShutterMaximum
                            manualShutterNs = manualShutterNs.coerceIn(uiShutterMinimum, uiShutterMaximum)
                        } else {
                            manualExposureEnabled = false
                        }
                    },
                    onTorchActionAvailable = { torchAction = it },
                    onTorchInfo = { torchEnabled = it },
                    onLowLightBoostActionAvailable = { lowLightBoostAction = it },
                    onLowLightBoostSupport = { supported ->
                        lowLightBoostSupported = supported
                        if (!supported) lowLightBoostEnabled = false
                    },
                    onLowLightBoostState = { enabled -> lowLightBoostEnabled = enabled },
                    onZoomInfo = { current, minimum, maximum -> zoomRatio = current; minZoomRatio = minimum; maxZoomRatio = maximum },
                    onExposureInfo = { current, minimum, maximum ->
                        exposureIndex = current; minExposureIndex = minimum; maxExposureIndex = maximum
                    },
                    qualityExecutor = qualityExecutor,
                    lensFacing = lensFacing,
                    onPhotoQualitySummary = { photoQualitySummary = it },
                    onPhotoQualityLines = { photoQualityLines = it },
                    onCameraCapabilitySummary = { cameraCapabilitySummary = it },
                    onSceneLabels = { labels ->
                        val classification = SceneClassifier.classify(labels)
                        if (classification == null) {
                            sceneRecognitionSummary = if (labels.isEmpty()) "장면을 분석하고 있습니다." else "장면을 확신 있게 분류하지 못했어요. 피사체를 더 크게 비춰보세요."
                            recognizedShootingIntent = null
                        } else {
                            val percent = (classification.confidence * 100).toInt()
                            val matched = classification.matchedLabels.take(2).joinToString(" · ")
                            sceneRecognitionSummary = "${classification.intent.label} 장면 후보 · 신뢰도 ${percent}% · $matched"
                            recognizedShootingIntent = classification.intent
                        }
                    },
                    onFaceDetected = { _, _, _, left, top, right, bottom, sourceAspectRatio ->
                        guidedAnalysisFrame += 1L
                        val mapped = SubjectCompositionAnalyzer.mapToAspectCrop(
                            DetectedSubjectInput(left, top, right, bottom, "Face", 0.99),
                            sourceAspectRatio, captureAspectRatioValue(captureAspectRatio)
                        )
                        val mappedX = (mapped.left + mapped.right) / 2.0
                        val mappedY = (mapped.top + mapped.bottom) / 2.0
                        val mappedArea = ((mapped.right - mapped.left) * (mapped.bottom - mapped.top)).coerceIn(0.0, 1.0)
                        faceCenterX = mappedX; faceCenterY = mappedY; faceArea = mappedArea
                        aiGuideCenterX = mappedX; aiGuideCenterY = mappedY; aiGuideAreaRatio = mappedArea
                        aiGuideBoxLeft = mapped.left; aiGuideBoxTop = mapped.top
                        aiGuideBoxRight = mapped.right; aiGuideBoxBottom = mapped.bottom
                        faceGuidance = "얼굴 피사체 감지 · 구도 분석 중"
                    },
                    onFaceLost = { guidedAnalysisFrame += 1L; faceArea = 0.0; aiGuideAreaRatio = 0.0; faceGuidance = "인물 모드에서 얼굴을 분석합니다." },
                    onFocusPoint = { x, y -> focusPointX = x; focusPointY = y; focusPointVisible = true },
                    onDetectedSubjects = { subjects, sourceAspectRatio ->
                        guidedAnalysisFrame += 1L
                        val croppedSubjects = subjects.map {
                            SubjectCompositionAnalyzer.mapToAspectCrop(it, sourceAspectRatio, captureAspectRatioValue(captureAspectRatio))
                        }
                        val result = SubjectCompositionAnalyzer.analyze(croppedSubjects, aiGuideCenterX, aiGuideCenterY, aiGuideSubjectLabel, shootingIntent)
                        if (result != null) {
                            val hadTrackedSubject = aiGuideAreaRatio > 0.001
                            aiGuideMissedFrames = 0
                            aiGuideSubjectCount = result.secondarySubjectCount + 1
                            if (result.label != null) aiGuideSubjectLabel = result.label
                            // Confidence-adaptive smoothing follows reliable movement quickly,
                            // while damping sudden low-confidence jumps that often indicate a target switch.
                            val smoothedBox = SubjectTrackingSmoother.update(
                                previous = if (hadTrackedSubject) TrackingBox(
                                    aiGuideBoxLeft, aiGuideBoxTop, aiGuideBoxRight, aiGuideBoxBottom
                                ) else null,
                                detected = TrackingBox(result.left, result.top, result.right, result.bottom),
                                confidence = result.detectionConfidence
                            )
                            aiGuideBoxLeft = smoothedBox.left
                            aiGuideBoxTop = smoothedBox.top
                            aiGuideBoxRight = smoothedBox.right
                            aiGuideBoxBottom = smoothedBox.bottom
                            aiGuideCenterX = smoothedBox.centerX
                            aiGuideCenterY = smoothedBox.centerY
                            aiGuideAreaRatio = ((smoothedBox.right - smoothedBox.left) *
                                (smoothedBox.bottom - smoothedBox.top)).coerceIn(0.0, 1.0)
                            aiGuideAspectRatio = ((smoothedBox.right - smoothedBox.left) /
                                (smoothedBox.bottom - smoothedBox.top).coerceAtLeast(0.005)).coerceIn(0.2, 5.0)
                            detectedSubjectAreaRatio = aiGuideAreaRatio
                            if (!aiGuideTargetLocked) {
                                aiGuideTargetX = if (aiGuideCenterX < 0.5) 0.66 else 0.34
                                aiGuideTargetLocked = true
                            }
                        } else {
                            // Keep the last overlay briefly to avoid visual flicker, but do not
                            // count a missed detector frame as a valid composition frame.
                            detectedSubjectAreaRatio = 0.0
                            aiGuideMissedFrames += 1
                            if (aiGuideMissedFrames >= 3) {
                                aiGuideAreaRatio = 0.0
                                aiGuideSubjectCount = 0
                                aiGuideSubjectLabel = null
                                aiGuideBoxLeft = 0.35
                                aiGuideBoxTop = 0.35
                                aiGuideBoxRight = 0.65
                                aiGuideBoxBottom = 0.65
                                aiGuideTargetLocked = false
                            }
                        }
                        if (result != null) {
                            detectedSubjectGuidance = "${result.compositionGrade} ${result.compositionScore}점 · " + (result.label?.let { label -> "$label · " } ?: "") + result.guidance
                        } else if (aiGuideMissedFrames >= 3) {
                            detectedSubjectGuidance = ""
                        }
                    }
                )
            } else {
                Box(Modifier.fillMaxSize().background(Color(0xFF101419)), contentAlignment = Alignment.Center) {
                    Text("카메라 권한이 필요합니다.", color = Color.White)
                }
            }
        }
    )
        Box(Modifier.align(Alignment.BottomEnd).padding(bottom = 150.dp, end = 8.dp)) { AppUpdateController() }
    }
}

@OptIn(ExperimentalCamera2Interop::class)
@Composable
private fun CameraPreview(
    shootingIntent: ShootingIntent,
    captureAspectRatio: String,
    onCaptureActionAvailable: (((Int, Int) -> Unit)?) -> Unit,
    onCaptureStatus: (String) -> Unit,
    onZoomActionAvailable: (((Float) -> Unit)?) -> Unit,
    onExposureActionAvailable: (((Int) -> Unit)?) -> Unit,
    onManualExposureActionAvailable: (((Boolean, Int, Long) -> Unit)?) -> Unit,
    onManualFocusActionAvailable: (((Boolean, Float) -> Unit)?) -> Unit,
    onRestoreManualFocus: () -> Unit,
    onWhiteBalanceActionAvailable: (((WhiteBalancePreset) -> Unit)?) -> Unit,
    onWhiteBalancePresets: (List<WhiteBalancePreset>) -> Unit,
    onRestoreWhiteBalance: () -> Unit,
    onManualFocusSupport: (Boolean, Float) -> Unit,
    onExposureMeter: (List<Float>, String) -> Unit,
    focusPeakingEnabled: Boolean,
    onFocusPeakingPoints: (List<FocusPeakingPoint>) -> Unit,
    zebraExposureEnabled: Boolean,
    onZebraMarks: (List<ZebraMark>) -> Unit,
    onManualExposureSupport: (Boolean, Int, Int, Long, Long) -> Unit,
    onTorchActionAvailable: (((Boolean) -> Unit)?) -> Unit,
    onTorchInfo: (Boolean) -> Unit,
    onLowLightBoostActionAvailable: (((Boolean) -> Unit)?) -> Unit,
    onLowLightBoostSupport: (Boolean) -> Unit,
    onLowLightBoostState: (Boolean) -> Unit,
    onZoomInfo: (Float, Float, Float) -> Unit,
    onExposureInfo: (Int, Int, Int) -> Unit,
    qualityExecutor: java.util.concurrent.ExecutorService,
    lensFacing: Int,
    onPhotoQualitySummary: (String) -> Unit,
    onPhotoQualityLines: (List<String>) -> Unit,
    onCameraCapabilitySummary: (String) -> Unit,
    onSceneLabels: (List<SceneLabelInput>) -> Unit,
    onFaceDetected: (Double, Double, Double, Double, Double, Double, Double, Double) -> Unit,
    onFaceLost: () -> Unit,
    onDetectedSubjects: (List<DetectedSubjectInput>, Double) -> Unit,
    onFocusPoint: (Double, Double) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentShootingIntent by rememberUpdatedState(shootingIntent)
    val currentFocusPeakingEnabled by rememberUpdatedState(focusPeakingEnabled)
    val currentZebraExposureEnabled by rememberUpdatedState(zebraExposureEnabled)
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val cameraProviderFuture = remember(context) { ProcessCameraProvider.getInstance(context) }
    val detector = remember(lensFacing) {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .enableTracking()
                .build()
        )
    }
    val imageLabeler = remember(lensFacing) { ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS) }
    val objectDetector = remember(lensFacing) {
        val options = ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
            .enableMultipleObjects()
            .enableClassification()
            .build()
        ObjectDetection.getClient(options)
    }

    DisposableEffect(lifecycleOwner, cameraProviderFuture, previewView, detector, imageLabeler, objectDetector, lensFacing, captureAspectRatio) {
        var imageCapture: ImageCapture? = null
        var imageAnalysis: ImageAnalysis? = null
        var boundProvider: ProcessCameraProvider? = null
        var isCapturing = false
        var isDisposed = false
        var lowLightRequestId = 0L
        val timerHandler = Handler(Looper.getMainLooper())
        var countdownRunnable: Runnable? = null
        val analysisBusy = AtomicBoolean(false)
        val analysisExecutor = Executors.newSingleThreadExecutor()
        var lastSceneLabelTimestamp = 0L
        var lastObjectDetectionTimestamp = 0L
        var lastExposureMeterTimestamp = 0L
        var lastFocusPeakingTimestamp = 0L
        var lastZebraTimestamp = 0L
        val listener = Runnable {
            if (isDisposed) return@Runnable
            try {
                val provider = cameraProviderFuture.get()
                boundProvider = provider
                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                val ratioParts = captureAspectRatio.split(":").mapNotNull { it.toIntOrNull() }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setTargetRotation(previewView.display?.rotation ?: Surface.ROTATION_0)
                    .build().also { useCase ->
                        if (ratioParts.size == 2 && ratioParts.all { it > 0 }) {
                            useCase.setCropAspectRatio(Rational(ratioParts[0], ratioParts[1]))
                        }
                    }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                imageAnalysis = analysis
                analysis.setAnalyzer(analysisExecutor) { proxy ->
                    val mediaImage = proxy.image
                    if (mediaImage == null || !analysisBusy.compareAndSet(false, true)) {
                        proxy.close()
                    } else {
                        try {
                            val input = InputImage.fromMediaImage(mediaImage, proxy.imageInfo.rotationDegrees)
                            val meterNow = SystemClock.elapsedRealtime()
                            if (meterNow - lastExposureMeterTimestamp >= 350L) {
                                lastExposureMeterTimestamp = meterNow
                                val samples = sampleLumaGrid(proxy, 24, 14)
                                if (samples.isNotEmpty()) {
                                    val meter = ExposureMeterAnalyzer.analyze(samples)
                                    val lighting = LightingSceneAnalyzer.analyze(samples, 24, 14)
                                    val combinedGuidance = listOf(meter.warning, lighting.condition + " · " + lighting.guidance)
                                        .distinct().joinToString(" · ")
                                    mainExecutor.execute { if (!isDisposed) onExposureMeter(meter.histogram.map { it.toFloat() }, combinedGuidance) }
                                }
                            }
                            if (currentFocusPeakingEnabled && meterNow - lastFocusPeakingTimestamp >= 250L) {
                                lastFocusPeakingTimestamp = meterNow
                                val width = 40
                                val height = 30
                                val samples = sampleLumaGrid(proxy, width, height)
                                if (samples.size == width * height) {
                                    val points = FocusPeakingAnalyzer.analyze(
                                        samples = samples,
                                        width = width,
                                        height = height,
                                        threshold = 48,
                                        rotationDegrees = proxy.imageInfo.rotationDegrees,
                                        mirrorHorizontally = lensFacing == CameraSelector.LENS_FACING_FRONT,
                                        maxPoints = 420
                                    )
                                    mainExecutor.execute { if (!isDisposed && currentFocusPeakingEnabled) onFocusPeakingPoints(points) }
                                }
                            }

                            if (currentZebraExposureEnabled && meterNow - lastZebraTimestamp >= 300L) {
                                lastZebraTimestamp = meterNow
                                val width = 32
                                val height = 24
                                val samples = sampleLumaGrid(proxy, width, height)
                                if (samples.size == width * height) {
                                    val marks = ZebraExposureAnalyzer.analyze(
                                        samples = samples,
                                        width = width,
                                        height = height,
                                        threshold = 245,
                                        rotationDegrees = proxy.imageInfo.rotationDegrees,
                                        mirrorHorizontally = lensFacing == CameraSelector.LENS_FACING_FRONT,
                                        maxMarks = 360
                                    )
                                    mainExecutor.execute { if (!isDisposed && currentZebraExposureEnabled) onZebraMarks(marks) }
                                }
                            }
                            val portraitMode = currentShootingIntent == ShootingIntent.PORTRAIT
                            val faceTask = if (portraitMode) detector.process(input) else Tasks.forResult(emptyList<com.google.mlkit.vision.face.Face>())
                            val now = SystemClock.elapsedRealtime()
                            val shouldLabelScene = now - lastSceneLabelTimestamp >= 1_000L
                            val labelTask = if (shouldLabelScene) {
                                lastSceneLabelTimestamp = now
                                imageLabeler.process(input)
                            } else {
                                Tasks.forResult(emptyList<ImageLabel>())
                            }
                            val shouldDetectObjects = !portraitMode && now - lastObjectDetectionTimestamp >= 500L
                            val objectTask = if (shouldDetectObjects) {
                                lastObjectDetectionTimestamp = now
                                objectDetector.process(input)
                            } else {
                                Tasks.forResult(emptyList<com.google.mlkit.vision.objects.DetectedObject>())
                            }
                            Tasks.whenAllComplete(faceTask, labelTask, objectTask).addOnCompleteListener(mainExecutor) {
                                if (!isDisposed) {
                                    if (portraitMode && faceTask.isSuccessful) {
                                        val face = faceTask.result.maxByOrNull { it.boundingBox.width().toLong() * it.boundingBox.height().toLong() }
                                        if (face == null) {
                                            onFaceLost()
                                        } else {
                                            val bounds = face.boundingBox
                                            val rotation = proxy.imageInfo.rotationDegrees
                                            val rotatedWidth = if (rotation == 90 || rotation == 270) mediaImage.height else mediaImage.width
                                            val rotatedHeight = if (rotation == 90 || rotation == 270) mediaImage.width else mediaImage.height
                                            val width = rotatedWidth.toDouble().coerceAtLeast(1.0)
                                            val height = rotatedHeight.toDouble().coerceAtLeast(1.0)
                                            val rawLeft = (bounds.left / width).coerceIn(0.0, 1.0)
                                            val rawRight = (bounds.right / width).coerceIn(0.0, 1.0)
                                            val left = if (lensFacing == CameraSelector.LENS_FACING_FRONT) 1.0 - rawRight else rawLeft
                                            val right = if (lensFacing == CameraSelector.LENS_FACING_FRONT) 1.0 - rawLeft else rawRight
                                            val centerX = (left + right) / 2.0
                                            val top = (bounds.top / height).coerceIn(0.0, 1.0)
                                            val bottom = (bounds.bottom / height).coerceIn(0.0, 1.0)
                                            val centerY = (top + bottom) / 2.0
                                            val area = ((right - left) * (bottom - top)).coerceIn(0.0, 1.0)
                                            onFaceDetected(centerX, centerY, area, left, top, right, bottom, width / height)
                                        }
                                    } else if (portraitMode) {
                                        Log.w(TAG, "On-device face detection failed", faceTask.exception)
                                    }
                                    if (shouldLabelScene) {
                                        if (labelTask.isSuccessful) {
                                            onSceneLabels(labelTask.result.map { SceneLabelInput(it.text, it.confidence.toDouble()) })
                                        } else {
                                            Log.w(TAG, "On-device scene labeling failed", labelTask.exception)
                                        }
                                    }
                                    if (shouldDetectObjects) {
                                        if (objectTask.isSuccessful) {
                                            val rotation = proxy.imageInfo.rotationDegrees
                                            val rotatedWidth = if (rotation == 90 || rotation == 270) mediaImage.height else mediaImage.width
                                            val rotatedHeight = if (rotation == 90 || rotation == 270) mediaImage.width else mediaImage.height
                                            val frameWidth = rotatedWidth.toDouble().coerceAtLeast(1.0)
                                            val frameHeight = rotatedHeight.toDouble().coerceAtLeast(1.0)
                                            val subjects = objectTask.result.mapNotNull { detected ->
                                                val bounds = detected.boundingBox
                                                val rawLeft = (bounds.left / frameWidth).coerceIn(0.0, 1.0)
                                                val rawRight = (bounds.right / frameWidth).coerceIn(0.0, 1.0)
                                                val left = if (lensFacing == CameraSelector.LENS_FACING_FRONT) 1.0 - rawRight else rawLeft
                                                val right = if (lensFacing == CameraSelector.LENS_FACING_FRONT) 1.0 - rawLeft else rawRight
                                                val bestLabel = detected.labels.maxByOrNull { it.confidence }
                                                DetectedSubjectInput(
                                                    left = left,
                                                    top = (bounds.top / frameHeight).coerceIn(0.0, 1.0),
                                                    right = right,
                                                    bottom = (bounds.bottom / frameHeight).coerceIn(0.0, 1.0),
                                                    label = bestLabel?.text,
                                                    confidence = bestLabel?.confidence?.toDouble() ?: 0.65
                                                )
                                            }
                                            onDetectedSubjects(subjects, frameWidth / frameHeight)
                                        } else {
                                            Log.w(TAG, "On-device object detection failed", objectTask.exception)
                                        }
                                    }
                                }
                                analysisBusy.set(false)
                                proxy.close()
                            }
                        } catch (error: Exception) {
                            analysisBusy.set(false)
                            proxy.close()
                            Log.w(TAG, "Camera frame analysis failed", error)
                        }
                    }
                }

                provider.unbindAll()
                val cameraSelector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
                if (!provider.hasCamera(cameraSelector)) {
                    throw IllegalStateException(if (lensFacing == CameraSelector.LENS_FACING_FRONT) "전면 카메라를 찾을 수 없습니다." else "후면 카메라를 찾을 수 없습니다.")
                }
                val boundCamera = provider.bindToLifecycle(
                    lifecycleOwner, cameraSelector, preview, capture, analysis
                )
                imageCapture = capture

                // Read Camera2 characteristics for the active rear camera. This is inspection only.
                val camera2Info = Camera2CameraInfo.from(boundCamera.cameraInfo)
                val isoRange = camera2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
                val shutterRange = camera2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
                val awbModes = camera2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES)
                    ?: intArrayOf(CameraCharacteristics.CONTROL_AWB_MODE_AUTO)
                val capabilities = camera2Info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                    ?: intArrayOf()
                val manualSensorSupported = capabilities.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)
                val minimumFocus = camera2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
                val camera2Control = runCatching { Camera2CameraControl.from(boundCamera.cameraControl) }.getOrNull()
                val supportedWhiteBalancePresets = awbModes.toList().mapNotNull { mode ->
                    when (mode) {
                        CameraCharacteristics.CONTROL_AWB_MODE_AUTO -> WhiteBalancePreset.AUTO
                        CameraCharacteristics.CONTROL_AWB_MODE_INCANDESCENT -> WhiteBalancePreset.INCANDESCENT
                        CameraCharacteristics.CONTROL_AWB_MODE_FLUORESCENT -> WhiteBalancePreset.FLUORESCENT
                        CameraCharacteristics.CONTROL_AWB_MODE_WARM_FLUORESCENT -> WhiteBalancePreset.WARM_FLUORESCENT
                        CameraCharacteristics.CONTROL_AWB_MODE_DAYLIGHT -> WhiteBalancePreset.DAYLIGHT
                        CameraCharacteristics.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT -> WhiteBalancePreset.CLOUDY_DAYLIGHT
                        CameraCharacteristics.CONTROL_AWB_MODE_TWILIGHT -> WhiteBalancePreset.TWILIGHT
                        CameraCharacteristics.CONTROL_AWB_MODE_SHADE -> WhiteBalancePreset.SHADE
                        else -> null
                    }
                }.distinct()
                onWhiteBalanceActionAvailable { preset ->
                    if (preset !in supportedWhiteBalancePresets || camera2Control == null) {
                        onCaptureStatus("선택한 화이트밸런스 모드를 지원하지 않습니다.")
                    } else {
                        val options = CaptureRequestOptions.Builder()
                            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, preset.toCamera2Mode())
                            .build()
                        val future = camera2Control.addCaptureRequestOptions(options)
                        future.addListener({
                            runCatching { future.get() }
                                .onSuccess { onCaptureStatus("화이트밸런스 적용 · ${preset.label}") }
                                .onFailure { error -> onCaptureStatus("화이트밸런스 적용 실패: ${error.localizedMessage ?: "카메라 오류"}") }
                        }, mainExecutor)
                    }
                }
                onWhiteBalancePresets(supportedWhiteBalancePresets)
                val manualFocusAvailable = manualSensorSupported && minimumFocus.isFinite() && minimumFocus > 0f && camera2Control != null
                onManualFocusSupport(manualFocusAvailable, if (manualFocusAvailable) minimumFocus else 0f)
                val manualExposureAvailable = manualSensorSupported &&
                    isoRange != null && isoRange.lower > 0 &&
                    shutterRange != null && shutterRange.lower > 0 &&
                    camera2Control != null
                onManualExposureSupport(manualExposureAvailable, isoRange?.lower ?: 100, isoRange?.upper ?: 800, shutterRange?.lower ?: 500_000L, shutterRange?.upper ?: 30_000_000_000L)
                onManualFocusActionAvailable { enabled, requestedDistance ->
                    if (!manualFocusAvailable || camera2Control == null) {
                        onCaptureStatus("이 렌즈는 수동 초점을 지원하지 않습니다.")
                    } else {
                        val options = CaptureRequestOptions.Builder()
                            .setCaptureRequestOption(
                                CaptureRequest.CONTROL_AF_MODE,
                                if (enabled) CaptureRequest.CONTROL_AF_MODE_OFF else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                            )
                            .apply {
                                if (enabled) setCaptureRequestOption(
                                    CaptureRequest.LENS_FOCUS_DISTANCE,
                                    ManualFocusOptions.normalizeDiopters(requestedDistance, minimumFocus)
                                )
                            }
                            .build()
                        val future = camera2Control.addCaptureRequestOptions(options)
                        future.addListener({
                            runCatching { future.get() }
                                .onSuccess { onCaptureStatus(if (enabled) "수동 초점 적용 · ${"%.2f".format(requestedDistance)} D" else "자동 초점으로 전환했습니다.") }
                                .onFailure { error -> onCaptureStatus("초점 설정 실패: ${error.localizedMessage ?: "카메라 오류"}") }
                        }, mainExecutor)
                    }
                }
                onManualExposureActionAvailable { enabled, requestedIso, requestedShutterNs ->
                    if (!manualExposureAvailable || camera2Control == null) {
                        onCaptureStatus("이 카메라는 수동 ISO·셔터를 지원하지 않습니다.")
                    } else if (!enabled) {
                        val future = camera2Control.clearCaptureRequestOptions()
                        future.addListener({
                            runCatching { future.get() }
                                .onSuccess {
                                    onRestoreManualFocus()
                                    onRestoreWhiteBalance()
                                    onCaptureStatus("자동 노출 모드로 전환했습니다.")
                                }
                                .onFailure { error -> onCaptureStatus("자동 노출 전환 실패: ${error.localizedMessage ?: "카메라 오류"}") }
                        }, mainExecutor)
                    } else {
                        val safeIso = ManualExposureOptions.normalizeIso(requestedIso, isoRange!!.lower, isoRange.upper)
                        val safeShutterNs = ManualExposureOptions.normalizeExposureTime(requestedShutterNs, shutterRange!!.lower, shutterRange.upper)
                        val options = CaptureRequestOptions.Builder()
                            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                            .setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, safeIso)
                            .setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, safeShutterNs)
                            .build()
                        val future = camera2Control.addCaptureRequestOptions(options)
                        future.addListener({
                            runCatching { future.get() }
                                .onSuccess { onCaptureStatus("수동 노출 적용 · ISO $safeIso · ${"%.1f".format(safeShutterNs / 1_000_000.0)} ms") }
                                .onFailure { error -> onCaptureStatus("수동 노출 적용 실패: ${error.localizedMessage ?: "카메라 오류"}") }
                        }, mainExecutor)
                    }
                }
                val awbNames = awbModes.toList().mapNotNull { mode ->
                    when (mode) {
                        CameraCharacteristics.CONTROL_AWB_MODE_AUTO -> "자동"
                        CameraCharacteristics.CONTROL_AWB_MODE_INCANDESCENT -> "백열등"
                        CameraCharacteristics.CONTROL_AWB_MODE_FLUORESCENT -> "형광등"
                        CameraCharacteristics.CONTROL_AWB_MODE_WARM_FLUORESCENT -> "온백색 형광등"
                        CameraCharacteristics.CONTROL_AWB_MODE_DAYLIGHT -> "주광"
                        CameraCharacteristics.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT -> "흐림"
                        CameraCharacteristics.CONTROL_AWB_MODE_TWILIGHT -> "황혼"
                        CameraCharacteristics.CONTROL_AWB_MODE_SHADE -> "그늘"
                        else -> null
                    }
                }.distinct()
                val isoText = isoRange?.let { "ISO ${it.lower}–${it.upper}" } ?: "ISO 범위 미제공"
                val shutterText = shutterRange?.let {
                    "셔터 ${"%.2f".format(it.lower / 1_000_000.0)}–${"%.2f".format(it.upper / 1_000_000.0)} ms"
                } ?: "셔터 범위 미제공"
                val manualText = if (manualSensorSupported && isoRange != null && shutterRange != null) {
                    "수동 ISO·셔터 지원"
                } else {
                    "수동 ISO·셔터 미지원 또는 제한"
                }
                val lowLightSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM &&
                    boundCamera.cameraInfo.isLowLightBoostSupported()
                onLowLightBoostSupport(lowLightSupported)
                onCameraCapabilitySummary(
                    (if (lensFacing == CameraSelector.LENS_FACING_FRONT) "전면 카메라 · " else "후면 카메라 · ") +
                        (if (boundCamera.cameraInfo.hasFlashUnit()) "플래시 있음" else "플래시 없음") + "\n" +
                        manualText + " · " + isoText + " · " + shutterText + "\n" +
                        "화이트밸런스: " + awbNames.joinToString(" · ").ifBlank { "지원 모드 확인 불가" } + "\n" +
                        "저조도 부스트: " + if (lowLightSupported) "지원" else "미지원"
                )

                val zoomState = boundCamera.cameraInfo.zoomState.value
                val minZoom = (zoomState?.minZoomRatio ?: 1f).coerceAtLeast(0.1f)
                val maxZoom = (zoomState?.maxZoomRatio ?: 1f).coerceAtLeast(minZoom)
                val currentZoom = zoomState?.zoomRatio?.coerceIn(minZoom, maxZoom) ?: minZoom
                onZoomInfo(currentZoom, minZoom, maxZoom)
                onZoomActionAvailable { ratio ->
                    val safeRatio = ratio.takeIf { it.isFinite() }?.coerceIn(minZoom, maxZoom) ?: minZoom
                    boundCamera.cameraControl.setZoomRatio(safeRatio)
                    onZoomInfo(safeRatio, minZoom, maxZoom)
                }
                val exposureRange = boundCamera.cameraInfo.exposureState.exposureCompensationRange
                val currentExposure = boundCamera.cameraInfo.exposureState.exposureCompensationIndex
                onExposureInfo(currentExposure, exposureRange.lower, exposureRange.upper)
                onExposureActionAvailable { index ->
                    val safeIndex = index.coerceIn(exposureRange.lower, exposureRange.upper)
                    boundCamera.cameraControl.setExposureCompensationIndex(safeIndex)
                    onExposureInfo(safeIndex, exposureRange.lower, exposureRange.upper)
                }
                onTorchInfo(false)
                onLowLightBoostState(false)
                onLowLightBoostActionAvailable { enabled ->
                    if (!lowLightSupported) {
                        onCaptureStatus("이 카메라는 저조도 부스트를 지원하지 않습니다.")
                    } else {
                        val requestId = ++lowLightRequestId
                        fun applyBoost() {
                            val future = boundCamera.cameraControl.enableLowLightBoostAsync(enabled)
                            future.addListener({
                                val result = runCatching { future.get() }
                                if (!isDisposed && requestId == lowLightRequestId) {
                                    result
                                        .onSuccess {
                                            onLowLightBoostState(enabled)
                                            onCaptureStatus(if (enabled) "저조도 부스트 활성화 · 어두운 환경에서 미리보기 보조" else "저조도 부스트 해제")
                                        }
                                        .onFailure { error ->
                                            onLowLightBoostState(false)
                                            onCaptureStatus("저조도 부스트 적용 실패: ${error.localizedMessage ?: "기기 설정 충돌"}")
                                        }
                                }
                            }, mainExecutor)
                        }
                        if (enabled && boundCamera.cameraInfo.hasFlashUnit()) {
                            val torchOffFuture = boundCamera.cameraControl.enableTorch(false)
                            torchOffFuture.addListener({
                                val torchOffResult = runCatching { torchOffFuture.get() }
                                if (!isDisposed && requestId == lowLightRequestId) {
                                    torchOffResult
                                        .onSuccess {
                                            onTorchInfo(false)
                                            applyBoost()
                                        }
                                        .onFailure { error ->
                                            onCaptureStatus("플래시를 끄지 못해 저조도 부스트를 적용하지 못했습니다: ${error.localizedMessage ?: "카메라 오류"}")
                                        }
                                }
                            }, mainExecutor)
                        } else {
                            applyBoost()
                        }
                    }
                }
                onTorchActionAvailable { enabled ->
                    if (boundCamera.cameraInfo.hasFlashUnit()) {
                        val future = boundCamera.cameraControl.enableTorch(enabled)
                        future.addListener({
                            runCatching { future.get() }
                                .onSuccess {
                                    if (!isDisposed) {
                                        if (enabled) onLowLightBoostState(false)
                                        onTorchInfo(enabled)
                                    }
                                }
                                .onFailure { error ->
                                    if (!isDisposed) {
                                        onCaptureStatus("플래시 설정 실패: ${error.localizedMessage ?: "카메라 오류"}")
                                    }
                                }
                        }, mainExecutor)
                    }
                }
                var pinchInProgress = false
                val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    override fun onScaleBegin(detector: ScaleGestureDetector): Boolean { pinchInProgress = true; return true }
                    override fun onScale(detector: ScaleGestureDetector): Boolean {
                        val zoom = boundCamera.cameraInfo.zoomState.value ?: return true
                        val target = (zoom.zoomRatio * detector.scaleFactor).coerceIn(zoom.minZoomRatio, zoom.maxZoomRatio)
                        boundCamera.cameraControl.setZoomRatio(target)
                        return true
                    }
                    override fun onScaleEnd(detector: ScaleGestureDetector) { previewView.post { pinchInProgress = false } }
                })
                previewView.setOnTouchListener { _, event ->
                    scaleDetector.onTouchEvent(event)
                    when (event.actionMasked) {
                        MotionEvent.ACTION_UP -> {
                            if (!pinchInProgress && event.pointerCount == 1) {
                                val point = previewView.meteringPointFactory.createPoint(event.x, event.y)
                                boundCamera.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
                                onCaptureStatus("선택한 위치에 초점을 맞추는 중…")
                                onFocusPoint(
                                    (event.x / previewView.width.coerceAtLeast(1)).coerceIn(0f, 1f).toDouble(),
                                    (event.y / previewView.height.coerceAtLeast(1)).coerceIn(0f, 1f).toDouble()
                                )
                            }
                            true
                        }
                        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> true
                        else -> true
                    }
                }
                onCaptureStatus((if (lensFacing == CameraSelector.LENS_FACING_FRONT) "전면" else "후면") + " 카메라 연결됨 · 얼굴/장면 분석 및 터치 초점 준비")
                fun captureNow(remainingShots: Int, totalShots: Int) {
                    val activeCapture = imageCapture
                    if (activeCapture == null) {
                        isCapturing = false
                        onCaptureStatus("카메라가 아직 준비되지 않았습니다.")
                        return
                    }
                    activeCapture.targetRotation = previewView.display?.rotation ?: Surface.ROTATION_0
                    val completedShots = totalShots - remainingShots
                    onCaptureStatus(if (totalShots > 1) "연속 촬영 중 · ${completedShots + 1}/$totalShots" else "사진 촬영 중…")
                    saveCapture(activeCapture, context, mainExecutor,
                        onSaved = { uri ->
                            if (remainingShots > 1) {
                                onCaptureStatus("연속 촬영 저장 중 · ${completedShots + 1}/$totalShots")
                                captureNow(remainingShots - 1, totalShots)
                            } else {
                                isCapturing = false
                                onCaptureStatus("저장 완료 · 사진 품질 분석 중…")
                                onPhotoQualitySummary("저장된 사진을 기기 안에서 분석하고 있습니다.")
                                onPhotoQualityLines(emptyList())
                                analyzeSavedPhoto(uri, context, qualityExecutor, mainExecutor,
                                    onResult = { result ->
                                        onPhotoQualitySummary("종합 ${result.score}점 · 노출 ${result.exposureScore}점 · 명암 ${result.contrastScore}점 · 디테일 ${result.detailScore}점")
                                        onPhotoQualityLines(result.suggestions)
                                        onCaptureStatus(if (totalShots > 1) "${totalShots}장 저장 및 마지막 사진 분석 완료" else "저장 및 사진 품질 분석 완료 · 갤러리에서도 확인할 수 있습니다.")
                                    },
                                    onFailure = { message ->
                                        onPhotoQualitySummary("사진은 저장됐지만 분석하지 못했습니다.")
                                        onPhotoQualityLines(listOf(message))
                                        onCaptureStatus("사진 저장 완료 · 품질 분석은 실패했습니다.")
                                    }
                                )
                                Log.i(TAG, "Photo saved: $uri")
                            }
                        },
                        onFailure = { message ->
                            isCapturing = false
                            onCaptureStatus("촬영 실패: $message")
                            Log.e(TAG, "Capture failed: $message")
                        }
                    )
                }
                onCaptureActionAvailable { delaySeconds, requestedBurstCount ->
                    if (isCapturing) {
                        onCaptureStatus("카운트다운 또는 촬영이 이미 진행 중입니다.")
                    } else {
                        isCapturing = true
                        val safeDelay = CaptureTimerOptions.normalize(delaySeconds)
                        val burstCount = CaptureBurstOptions.normalize(requestedBurstCount)
                        if (safeDelay == 0) {
                            captureNow(burstCount, burstCount)
                        } else {
                            var remaining = safeDelay
                            lateinit var tick: Runnable
                            tick = Runnable {
                                if (isDisposed) return@Runnable
                                if (remaining <= 0) {
                                    countdownRunnable = null
                                    captureNow(burstCount, burstCount)
                                } else {
                                    onCaptureStatus("${remaining}초 후 ${burstCount}장 촬영")
                                    remaining -= 1
                                    timerHandler.postDelayed(tick, 1000L)
                                }
                            }
                            countdownRunnable = tick
                            timerHandler.post(tick)
                        }
                    }
                }
            } catch (error: Exception) {
                onCaptureActionAvailable(null)
                onZoomActionAvailable(null)
                onExposureActionAvailable(null)
                onManualExposureActionAvailable(null)
                onManualFocusActionAvailable(null)
                onWhiteBalanceActionAvailable(null)
                onWhiteBalancePresets(emptyList())
                onFocusPeakingPoints(emptyList())
                onZebraMarks(emptyList())
                onManualFocusSupport(false, 0f)
                onManualExposureSupport(false, 100, 800, 500_000L, 30_000_000_000L)
                onTorchActionAvailable(null)
                onLowLightBoostActionAvailable(null)
                onLowLightBoostSupport(false)
                onLowLightBoostState(false)
                onCaptureStatus("카메라 연결 실패: ${error.localizedMessage ?: "알 수 없는 오류"}")
                Log.e(TAG, "Camera binding failed", error)
            }
        }
        cameraProviderFuture.addListener(listener, mainExecutor)
        onDispose {
            isDisposed = true
            countdownRunnable?.let(timerHandler::removeCallbacks)
            countdownRunnable = null
            isCapturing = false
            onCaptureActionAvailable(null)
            onZoomActionAvailable(null)
            onExposureActionAvailable(null)
            onManualExposureActionAvailable(null)
            onManualFocusActionAvailable(null)
            onWhiteBalanceActionAvailable(null)
            onWhiteBalancePresets(emptyList())
            onFocusPeakingPoints(emptyList())
            onZebraMarks(emptyList())
            onManualFocusSupport(false, 0f)
            onManualExposureSupport(false, 100, 800, 500_000L, 30_000_000_000L)
            onTorchActionAvailable(null)
            onLowLightBoostActionAvailable(null)
            onLowLightBoostSupport(false)
            onLowLightBoostState(false)
            previewView.setOnTouchListener(null)
            imageAnalysis?.clearAnalyzer()
            imageAnalysis = null
            imageCapture = null
            runCatching { boundProvider?.unbindAll() }
            boundProvider = null
            analysisExecutor.shutdown()
            detector.close()
            imageLabeler.close()
            objectDetector.close()
        }
    }
    val ratioParts = captureAspectRatio.split(":").mapNotNull { it.toIntOrNull() }
    val selectedRatio = if (ratioParts.size == 2 && ratioParts.all { it > 0 }) ratioParts[0].toFloat() / ratioParts[1].toFloat() else 3f / 4f
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        val previewWidth = if (maxHeight * selectedRatio <= maxWidth) maxHeight * selectedRatio else maxWidth
        val previewHeight = previewWidth / selectedRatio
        AndroidView(factory = { previewView }, modifier = Modifier.width(previewWidth).height(previewHeight))
    }
}


/**
 * Samples the first (Y/luma) plane over the ImageProxy crop rectangle.
 * Uses absolute ByteBuffer reads and long index arithmetic so padded row/pixel
 * strides and non-zero buffer positions are handled without reading past limit.
 */
private fun sampleLumaGrid(proxy: ImageProxy, width: Int, height: Int): List<Int> {
    if (width <= 0 || height <= 0) return emptyList()
    val plane = proxy.planes.firstOrNull() ?: return emptyList()
    if (plane.rowStride <= 0 || plane.pixelStride <= 0) return emptyList()
    val crop = proxy.cropRect
    if (crop.width() <= 0 || crop.height() <= 0) return emptyList()

    val buffer = plane.buffer.duplicate()
    val base = buffer.position().toLong()
    val result = ArrayList<Int>(width * height)
    for (row in 0 until height) {
        val y = (crop.top + ((row + 0.5) * crop.height() / height).toInt())
            .coerceIn(crop.top, crop.bottom - 1)
        for (column in 0 until width) {
            val x = (crop.left + ((column + 0.5) * crop.width() / width).toInt())
                .coerceIn(crop.left, crop.right - 1)
            val index = base + y.toLong() * plane.rowStride + x.toLong() * plane.pixelStride
            if (index >= 0L && index < buffer.limit().toLong()) {
                result.add(buffer.get(index.toInt()).toInt() and 0xFF)
            }
        }
    }
    return result
}

private fun saveCapture(
    imageCapture: ImageCapture,
    context: android.content.Context,
    executor: Executor,
    onSaved: (Uri) -> Unit,
    onFailure: (String) -> Unit
) {
    val resolver = context.contentResolver
    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "LUMA_$timestamp.jpg")
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LumaCameraAI")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    val outputOptions = ImageCapture.OutputFileOptions.Builder(
        resolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
    ).build()
    imageCapture.takePicture(outputOptions, executor, object : ImageCapture.OnImageSavedCallback {
        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
            val uri = output.savedUri
            if (uri == null) {
                onFailure("저장된 사진 위치를 확인할 수 없습니다.")
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val ready = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                runCatching { resolver.update(uri, ready, null, null) }
            }
            onSaved(uri)
        }
        override fun onError(exception: ImageCaptureException) {
            onFailure(exception.localizedMessage ?: "사진을 저장하지 못했습니다.")
        }
    })
}

private fun analyzeSavedPhoto(
    uri: Uri,
    context: android.content.Context,
    worker: java.util.concurrent.ExecutorService,
    mainExecutor: Executor,
    onResult: (com.luma.camera.analysis.PhotoQualityResult) -> Unit,
    onFailure: (String) -> Unit
) {
    worker.execute {
        try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                ?: throw IllegalStateException("저장된 사진을 열 수 없습니다.")
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > 128 || bounds.outHeight / sampleSize > 128) {
                sampleSize *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: throw IllegalStateException("사진 미리보기를 생성할 수 없습니다.")
            val sample = Bitmap.createScaledBitmap(decoded, 64, 64, true)
            if (sample !== decoded) decoded.recycle()
            try {
                val pixels = IntArray(64 * 64)
                sample.getPixels(pixels, 0, 64, 0, 0, 64, 64)
                val grayscale = pixels.map { color ->
                    val red = (color shr 16) and 0xFF
                    val green = (color shr 8) and 0xFF
                    val blue = color and 0xFF
                    (red * 299 + green * 587 + blue * 114) / 1000
                }
                val result = PhotoQualityAnalyzer.analyze(PhotoQualityInput(64, 64, grayscale))
                mainExecutor.execute { onResult(result) }
            } finally {
                sample.recycle()
            }
        } catch (error: Exception) {
            val message = error.localizedMessage ?: "알 수 없는 분석 오류"
            mainExecutor.execute { onFailure(message) }
        }
    }
}

private fun WhiteBalancePreset.toCamera2Mode(): Int = when (this) {
    WhiteBalancePreset.AUTO -> CameraCharacteristics.CONTROL_AWB_MODE_AUTO
    WhiteBalancePreset.INCANDESCENT -> CameraCharacteristics.CONTROL_AWB_MODE_INCANDESCENT
    WhiteBalancePreset.FLUORESCENT -> CameraCharacteristics.CONTROL_AWB_MODE_FLUORESCENT
    WhiteBalancePreset.WARM_FLUORESCENT -> CameraCharacteristics.CONTROL_AWB_MODE_WARM_FLUORESCENT
    WhiteBalancePreset.DAYLIGHT -> CameraCharacteristics.CONTROL_AWB_MODE_DAYLIGHT
    WhiteBalancePreset.CLOUDY_DAYLIGHT -> CameraCharacteristics.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
    WhiteBalancePreset.TWILIGHT -> CameraCharacteristics.CONTROL_AWB_MODE_TWILIGHT
    WhiteBalancePreset.SHADE -> CameraCharacteristics.CONTROL_AWB_MODE_SHADE
}


private fun captureAspectRatioValue(value: String): Double {
    val parts = value.split(":").mapNotNull { it.toDoubleOrNull() }
    return if (parts.size == 2 && parts.all { it.isFinite() && it > 0.0 }) {
        parts[0] / parts[1]
    } else 0.75
}
}{lighting.condition} · ${'
                                }
                            }
                            if (currentFocusPeakingEnabled && meterNow - lastFocusPeakingTimestamp >= 250L) {
                                lastFocusPeakingTimestamp = meterNow
                                val width = 40
                                val height = 30
                                val samples = sampleLumaGrid(proxy, width, height)
                                if (samples.size == width * height) {
                                    val points = FocusPeakingAnalyzer.analyze(
                                        samples = samples,
                                        width = width,
                                        height = height,
                                        threshold = 48,
                                        rotationDegrees = proxy.imageInfo.rotationDegrees,
                                        mirrorHorizontally = lensFacing == CameraSelector.LENS_FACING_FRONT,
                                        maxPoints = 420
                                    )
                                    mainExecutor.execute { if (!isDisposed && currentFocusPeakingEnabled) onFocusPeakingPoints(points) }
                                }
                            }

                            if (currentZebraExposureEnabled && meterNow - lastZebraTimestamp >= 300L) {
                                lastZebraTimestamp = meterNow
                                val width = 32
                                val height = 24
                                val samples = sampleLumaGrid(proxy, width, height)
                                if (samples.size == width * height) {
                                    val marks = ZebraExposureAnalyzer.analyze(
                                        samples = samples,
                                        width = width,
                                        height = height,
                                        threshold = 245,
                                        rotationDegrees = proxy.imageInfo.rotationDegrees,
                                        mirrorHorizontally = lensFacing == CameraSelector.LENS_FACING_FRONT,
                                        maxMarks = 360
                                    )
                                    mainExecutor.execute { if (!isDisposed && currentZebraExposureEnabled) onZebraMarks(marks) }
                                }
                            }
                            val portraitMode = currentShootingIntent == ShootingIntent.PORTRAIT
                            val faceTask = if (portraitMode) detector.process(input) else Tasks.forResult(emptyList<com.google.mlkit.vision.face.Face>())
                            val now = SystemClock.elapsedRealtime()
                            val shouldLabelScene = now - lastSceneLabelTimestamp >= 1_000L
                            val labelTask = if (shouldLabelScene) {
                                lastSceneLabelTimestamp = now
                                imageLabeler.process(input)
                            } else {
                                Tasks.forResult(emptyList<ImageLabel>())
                            }
                            val shouldDetectObjects = !portraitMode && now - lastObjectDetectionTimestamp >= 500L
                            val objectTask = if (shouldDetectObjects) {
                                lastObjectDetectionTimestamp = now
                                objectDetector.process(input)
                            } else {
                                Tasks.forResult(emptyList<com.google.mlkit.vision.objects.DetectedObject>())
                            }
                            Tasks.whenAllComplete(faceTask, labelTask, objectTask).addOnCompleteListener(mainExecutor) {
                                if (!isDisposed) {
                                    if (portraitMode && faceTask.isSuccessful) {
                                        val face = faceTask.result.maxByOrNull { it.boundingBox.width().toLong() * it.boundingBox.height().toLong() }
                                        if (face == null) {
                                            onFaceLost()
                                        } else {
                                            val bounds = face.boundingBox
                                            val rotation = proxy.imageInfo.rotationDegrees
                                            val rotatedWidth = if (rotation == 90 || rotation == 270) mediaImage.height else mediaImage.width
                                            val rotatedHeight = if (rotation == 90 || rotation == 270) mediaImage.width else mediaImage.height
                                            val width = rotatedWidth.toDouble().coerceAtLeast(1.0)
                                            val height = rotatedHeight.toDouble().coerceAtLeast(1.0)
                                            val rawLeft = (bounds.left / width).coerceIn(0.0, 1.0)
                                            val rawRight = (bounds.right / width).coerceIn(0.0, 1.0)
                                            val left = if (lensFacing == CameraSelector.LENS_FACING_FRONT) 1.0 - rawRight else rawLeft
                                            val right = if (lensFacing == CameraSelector.LENS_FACING_FRONT) 1.0 - rawLeft else rawRight
                                            val centerX = (left + right) / 2.0
                                            val top = (bounds.top / height).coerceIn(0.0, 1.0)
                                            val bottom = (bounds.bottom / height).coerceIn(0.0, 1.0)
                                            val centerY = (top + bottom) / 2.0
                                            val area = ((right - left) * (bottom - top)).coerceIn(0.0, 1.0)
                                            onFaceDetected(centerX, centerY, area, left, top, right, bottom, width / height)
                                        }
                                    } else if (portraitMode) {
                                        Log.w(TAG, "On-device face detection failed", faceTask.exception)
                                    }
                                    if (shouldLabelScene) {
                                        if (labelTask.isSuccessful) {
                                            onSceneLabels(labelTask.result.map { SceneLabelInput(it.text, it.confidence.toDouble()) })
                                        } else {
                                            Log.w(TAG, "On-device scene labeling failed", labelTask.exception)
                                        }
                                    }
                                    if (shouldDetectObjects) {
                                        if (objectTask.isSuccessful) {
                                            val rotation = proxy.imageInfo.rotationDegrees
                                            val rotatedWidth = if (rotation == 90 || rotation == 270) mediaImage.height else mediaImage.width
                                            val rotatedHeight = if (rotation == 90 || rotation == 270) mediaImage.width else mediaImage.height
                                            val frameWidth = rotatedWidth.toDouble().coerceAtLeast(1.0)
                                            val frameHeight = rotatedHeight.toDouble().coerceAtLeast(1.0)
                                            val subjects = objectTask.result.mapNotNull { detected ->
                                                val bounds = detected.boundingBox
                                                val rawLeft = (bounds.left / frameWidth).coerceIn(0.0, 1.0)
                                                val rawRight = (bounds.right / frameWidth).coerceIn(0.0, 1.0)
                                                val left = if (lensFacing == CameraSelector.LENS_FACING_FRONT) 1.0 - rawRight else rawLeft
                                                val right = if (lensFacing == CameraSelector.LENS_FACING_FRONT) 1.0 - rawLeft else rawRight
                                                val bestLabel = detected.labels.maxByOrNull { it.confidence }
                                                DetectedSubjectInput(
                                                    left = left,
                                                    top = (bounds.top / frameHeight).coerceIn(0.0, 1.0),
                                                    right = right,
                                                    bottom = (bounds.bottom / frameHeight).coerceIn(0.0, 1.0),
                                                    label = bestLabel?.text,
                                                    confidence = bestLabel?.confidence?.toDouble() ?: 0.65
                                                )
                                            }
                                            onDetectedSubjects(subjects, frameWidth / frameHeight)
                                        } else {
                                            Log.w(TAG, "On-device object detection failed", objectTask.exception)
                                        }
                                    }
                                }
                                analysisBusy.set(false)
                                proxy.close()
                            }
                        } catch (error: Exception) {
                            analysisBusy.set(false)
                            proxy.close()
                            Log.w(TAG, "Camera frame analysis failed", error)
                        }
                    }
                }

                provider.unbindAll()
                val cameraSelector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
                if (!provider.hasCamera(cameraSelector)) {
                    throw IllegalStateException(if (lensFacing == CameraSelector.LENS_FACING_FRONT) "전면 카메라를 찾을 수 없습니다." else "후면 카메라를 찾을 수 없습니다.")
                }
                val boundCamera = provider.bindToLifecycle(
                    lifecycleOwner, cameraSelector, preview, capture, analysis
                )
                imageCapture = capture

                // Read Camera2 characteristics for the active rear camera. This is inspection only.
                val camera2Info = Camera2CameraInfo.from(boundCamera.cameraInfo)
                val isoRange = camera2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
                val shutterRange = camera2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
                val awbModes = camera2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES)
                    ?: intArrayOf(CameraCharacteristics.CONTROL_AWB_MODE_AUTO)
                val capabilities = camera2Info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                    ?: intArrayOf()
                val manualSensorSupported = capabilities.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)
                val minimumFocus = camera2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
                val camera2Control = runCatching { Camera2CameraControl.from(boundCamera.cameraControl) }.getOrNull()
                val supportedWhiteBalancePresets = awbModes.toList().mapNotNull { mode ->
                    when (mode) {
                        CameraCharacteristics.CONTROL_AWB_MODE_AUTO -> WhiteBalancePreset.AUTO
                        CameraCharacteristics.CONTROL_AWB_MODE_INCANDESCENT -> WhiteBalancePreset.INCANDESCENT
                        CameraCharacteristics.CONTROL_AWB_MODE_FLUORESCENT -> WhiteBalancePreset.FLUORESCENT
                        CameraCharacteristics.CONTROL_AWB_MODE_WARM_FLUORESCENT -> WhiteBalancePreset.WARM_FLUORESCENT
                        CameraCharacteristics.CONTROL_AWB_MODE_DAYLIGHT -> WhiteBalancePreset.DAYLIGHT
                        CameraCharacteristics.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT -> WhiteBalancePreset.CLOUDY_DAYLIGHT
                        CameraCharacteristics.CONTROL_AWB_MODE_TWILIGHT -> WhiteBalancePreset.TWILIGHT
                        CameraCharacteristics.CONTROL_AWB_MODE_SHADE -> WhiteBalancePreset.SHADE
                        else -> null
                    }
                }.distinct()
                onWhiteBalanceActionAvailable { preset ->
                    if (preset !in supportedWhiteBalancePresets || camera2Control == null) {
                        onCaptureStatus("선택한 화이트밸런스 모드를 지원하지 않습니다.")
                    } else {
                        val options = CaptureRequestOptions.Builder()
                            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, preset.toCamera2Mode())
                            .build()
                        val future = camera2Control.addCaptureRequestOptions(options)
                        future.addListener({
                            runCatching { future.get() }
                                .onSuccess { onCaptureStatus("화이트밸런스 적용 · ${preset.label}") }
                                .onFailure { error -> onCaptureStatus("화이트밸런스 적용 실패: ${error.localizedMessage ?: "카메라 오류"}") }
                        }, mainExecutor)
                    }
                }
                onWhiteBalancePresets(supportedWhiteBalancePresets)
                val manualFocusAvailable = manualSensorSupported && minimumFocus.isFinite() && minimumFocus > 0f && camera2Control != null
                onManualFocusSupport(manualFocusAvailable, if (manualFocusAvailable) minimumFocus else 0f)
                val manualExposureAvailable = manualSensorSupported &&
                    isoRange != null && isoRange.lower > 0 &&
                    shutterRange != null && shutterRange.lower > 0 &&
                    camera2Control != null
                onManualExposureSupport(manualExposureAvailable, isoRange?.lower ?: 100, isoRange?.upper ?: 800, shutterRange?.lower ?: 500_000L, shutterRange?.upper ?: 30_000_000_000L)
                onManualFocusActionAvailable { enabled, requestedDistance ->
                    if (!manualFocusAvailable || camera2Control == null) {
                        onCaptureStatus("이 렌즈는 수동 초점을 지원하지 않습니다.")
                    } else {
                        val options = CaptureRequestOptions.Builder()
                            .setCaptureRequestOption(
                                CaptureRequest.CONTROL_AF_MODE,
                                if (enabled) CaptureRequest.CONTROL_AF_MODE_OFF else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                            )
                            .apply {
                                if (enabled) setCaptureRequestOption(
                                    CaptureRequest.LENS_FOCUS_DISTANCE,
                                    ManualFocusOptions.normalizeDiopters(requestedDistance, minimumFocus)
                                )
                            }
                            .build()
                        val future = camera2Control.addCaptureRequestOptions(options)
                        future.addListener({
                            runCatching { future.get() }
                                .onSuccess { onCaptureStatus(if (enabled) "수동 초점 적용 · ${"%.2f".format(requestedDistance)} D" else "자동 초점으로 전환했습니다.") }
                                .onFailure { error -> onCaptureStatus("초점 설정 실패: ${error.localizedMessage ?: "카메라 오류"}") }
                        }, mainExecutor)
                    }
                }
                onManualExposureActionAvailable { enabled, requestedIso, requestedShutterNs ->
                    if (!manualExposureAvailable || camera2Control == null) {
                        onCaptureStatus("이 카메라는 수동 ISO·셔터를 지원하지 않습니다.")
                    } else if (!enabled) {
                        val future = camera2Control.clearCaptureRequestOptions()
                        future.addListener({
                            runCatching { future.get() }
                                .onSuccess {
                                    onRestoreManualFocus()
                                    onRestoreWhiteBalance()
                                    onCaptureStatus("자동 노출 모드로 전환했습니다.")
                                }
                                .onFailure { error -> onCaptureStatus("자동 노출 전환 실패: ${error.localizedMessage ?: "카메라 오류"}") }
                        }, mainExecutor)
                    } else {
                        val safeIso = ManualExposureOptions.normalizeIso(requestedIso, isoRange!!.lower, isoRange.upper)
                        val safeShutterNs = ManualExposureOptions.normalizeExposureTime(requestedShutterNs, shutterRange!!.lower, shutterRange.upper)
                        val options = CaptureRequestOptions.Builder()
                            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                            .setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, safeIso)
                            .setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, safeShutterNs)
                            .build()
                        val future = camera2Control.addCaptureRequestOptions(options)
                        future.addListener({
                            runCatching { future.get() }
                                .onSuccess { onCaptureStatus("수동 노출 적용 · ISO $safeIso · ${"%.1f".format(safeShutterNs / 1_000_000.0)} ms") }
                                .onFailure { error -> onCaptureStatus("수동 노출 적용 실패: ${error.localizedMessage ?: "카메라 오류"}") }
                        }, mainExecutor)
                    }
                }
                val awbNames = awbModes.toList().mapNotNull { mode ->
                    when (mode) {
                        CameraCharacteristics.CONTROL_AWB_MODE_AUTO -> "자동"
                        CameraCharacteristics.CONTROL_AWB_MODE_INCANDESCENT -> "백열등"
                        CameraCharacteristics.CONTROL_AWB_MODE_FLUORESCENT -> "형광등"
                        CameraCharacteristics.CONTROL_AWB_MODE_WARM_FLUORESCENT -> "온백색 형광등"
                        CameraCharacteristics.CONTROL_AWB_MODE_DAYLIGHT -> "주광"
                        CameraCharacteristics.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT -> "흐림"
                        CameraCharacteristics.CONTROL_AWB_MODE_TWILIGHT -> "황혼"
                        CameraCharacteristics.CONTROL_AWB_MODE_SHADE -> "그늘"
                        else -> null
                    }
                }.distinct()
                val isoText = isoRange?.let { "ISO ${it.lower}–${it.upper}" } ?: "ISO 범위 미제공"
                val shutterText = shutterRange?.let {
                    "셔터 ${"%.2f".format(it.lower / 1_000_000.0)}–${"%.2f".format(it.upper / 1_000_000.0)} ms"
                } ?: "셔터 범위 미제공"
                val manualText = if (manualSensorSupported && isoRange != null && shutterRange != null) {
                    "수동 ISO·셔터 지원"
                } else {
                    "수동 ISO·셔터 미지원 또는 제한"
                }
                val lowLightSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM &&
                    boundCamera.cameraInfo.isLowLightBoostSupported()
                onLowLightBoostSupport(lowLightSupported)
                onCameraCapabilitySummary(
                    (if (lensFacing == CameraSelector.LENS_FACING_FRONT) "전면 카메라 · " else "후면 카메라 · ") +
                        (if (boundCamera.cameraInfo.hasFlashUnit()) "플래시 있음" else "플래시 없음") + "\n" +
                        manualText + " · " + isoText + " · " + shutterText + "\n" +
                        "화이트밸런스: " + awbNames.joinToString(" · ").ifBlank { "지원 모드 확인 불가" } + "\n" +
                        "저조도 부스트: " + if (lowLightSupported) "지원" else "미지원"
                )

                val zoomState = boundCamera.cameraInfo.zoomState.value
                val minZoom = (zoomState?.minZoomRatio ?: 1f).coerceAtLeast(0.1f)
                val maxZoom = (zoomState?.maxZoomRatio ?: 1f).coerceAtLeast(minZoom)
                val currentZoom = zoomState?.zoomRatio?.coerceIn(minZoom, maxZoom) ?: minZoom
                onZoomInfo(currentZoom, minZoom, maxZoom)
                onZoomActionAvailable { ratio ->
                    val safeRatio = ratio.takeIf { it.isFinite() }?.coerceIn(minZoom, maxZoom) ?: minZoom
                    boundCamera.cameraControl.setZoomRatio(safeRatio)
                    onZoomInfo(safeRatio, minZoom, maxZoom)
                }
                val exposureRange = boundCamera.cameraInfo.exposureState.exposureCompensationRange
                val currentExposure = boundCamera.cameraInfo.exposureState.exposureCompensationIndex
                onExposureInfo(currentExposure, exposureRange.lower, exposureRange.upper)
                onExposureActionAvailable { index ->
                    val safeIndex = index.coerceIn(exposureRange.lower, exposureRange.upper)
                    boundCamera.cameraControl.setExposureCompensationIndex(safeIndex)
                    onExposureInfo(safeIndex, exposureRange.lower, exposureRange.upper)
                }
                onTorchInfo(false)
                onLowLightBoostState(false)
                onLowLightBoostActionAvailable { enabled ->
                    if (!lowLightSupported) {
                        onCaptureStatus("이 카메라는 저조도 부스트를 지원하지 않습니다.")
                    } else {
                        val requestId = ++lowLightRequestId
                        fun applyBoost() {
                            val future = boundCamera.cameraControl.enableLowLightBoostAsync(enabled)
                            future.addListener({
                                val result = runCatching { future.get() }
                                if (!isDisposed && requestId == lowLightRequestId) {
                                    result
                                        .onSuccess {
                                            onLowLightBoostState(enabled)
                                            onCaptureStatus(if (enabled) "저조도 부스트 활성화 · 어두운 환경에서 미리보기 보조" else "저조도 부스트 해제")
                                        }
                                        .onFailure { error ->
                                            onLowLightBoostState(false)
                                            onCaptureStatus("저조도 부스트 적용 실패: ${error.localizedMessage ?: "기기 설정 충돌"}")
                                        }
                                }
                            }, mainExecutor)
                        }
                        if (enabled && boundCamera.cameraInfo.hasFlashUnit()) {
                            val torchOffFuture = boundCamera.cameraControl.enableTorch(false)
                            torchOffFuture.addListener({
                                val torchOffResult = runCatching { torchOffFuture.get() }
                                if (!isDisposed && requestId == lowLightRequestId) {
                                    torchOffResult
                                        .onSuccess {
                                            onTorchInfo(false)
                                            applyBoost()
                                        }
                                        .onFailure { error ->
                                            onCaptureStatus("플래시를 끄지 못해 저조도 부스트를 적용하지 못했습니다: ${error.localizedMessage ?: "카메라 오류"}")
                                        }
                                }
                            }, mainExecutor)
                        } else {
                            applyBoost()
                        }
                    }
                }
                onTorchActionAvailable { enabled ->
                    if (boundCamera.cameraInfo.hasFlashUnit()) {
                        val future = boundCamera.cameraControl.enableTorch(enabled)
                        future.addListener({
                            runCatching { future.get() }
                                .onSuccess {
                                    if (!isDisposed) {
                                        if (enabled) onLowLightBoostState(false)
                                        onTorchInfo(enabled)
                                    }
                                }
                                .onFailure { error ->
                                    if (!isDisposed) {
                                        onCaptureStatus("플래시 설정 실패: ${error.localizedMessage ?: "카메라 오류"}")
                                    }
                                }
                        }, mainExecutor)
                    }
                }
                var pinchInProgress = false
                val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    override fun onScaleBegin(detector: ScaleGestureDetector): Boolean { pinchInProgress = true; return true }
                    override fun onScale(detector: ScaleGestureDetector): Boolean {
                        val zoom = boundCamera.cameraInfo.zoomState.value ?: return true
                        val target = (zoom.zoomRatio * detector.scaleFactor).coerceIn(zoom.minZoomRatio, zoom.maxZoomRatio)
                        boundCamera.cameraControl.setZoomRatio(target)
                        return true
                    }
                    override fun onScaleEnd(detector: ScaleGestureDetector) { previewView.post { pinchInProgress = false } }
                })
                previewView.setOnTouchListener { _, event ->
                    scaleDetector.onTouchEvent(event)
                    when (event.actionMasked) {
                        MotionEvent.ACTION_UP -> {
                            if (!pinchInProgress && event.pointerCount == 1) {
                                val point = previewView.meteringPointFactory.createPoint(event.x, event.y)
                                boundCamera.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
                                onCaptureStatus("선택한 위치에 초점을 맞추는 중…")
                                onFocusPoint(
                                    (event.x / previewView.width.coerceAtLeast(1)).coerceIn(0f, 1f).toDouble(),
                                    (event.y / previewView.height.coerceAtLeast(1)).coerceIn(0f, 1f).toDouble()
                                )
                            }
                            true
                        }
                        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> true
                        else -> true
                    }
                }
                onCaptureStatus((if (lensFacing == CameraSelector.LENS_FACING_FRONT) "전면" else "후면") + " 카메라 연결됨 · 얼굴/장면 분석 및 터치 초점 준비")
                fun captureNow(remainingShots: Int, totalShots: Int) {
                    val activeCapture = imageCapture
                    if (activeCapture == null) {
                        isCapturing = false
                        onCaptureStatus("카메라가 아직 준비되지 않았습니다.")
                        return
                    }
                    activeCapture.targetRotation = previewView.display?.rotation ?: Surface.ROTATION_0
                    val completedShots = totalShots - remainingShots
                    onCaptureStatus(if (totalShots > 1) "연속 촬영 중 · ${completedShots + 1}/$totalShots" else "사진 촬영 중…")
                    saveCapture(activeCapture, context, mainExecutor,
                        onSaved = { uri ->
                            if (remainingShots > 1) {
                                onCaptureStatus("연속 촬영 저장 중 · ${completedShots + 1}/$totalShots")
                                captureNow(remainingShots - 1, totalShots)
                            } else {
                                isCapturing = false
                                onCaptureStatus("저장 완료 · 사진 품질 분석 중…")
                                onPhotoQualitySummary("저장된 사진을 기기 안에서 분석하고 있습니다.")
                                onPhotoQualityLines(emptyList())
                                analyzeSavedPhoto(uri, context, qualityExecutor, mainExecutor,
                                    onResult = { result ->
                                        onPhotoQualitySummary("종합 ${result.score}점 · 노출 ${result.exposureScore}점 · 명암 ${result.contrastScore}점 · 디테일 ${result.detailScore}점")
                                        onPhotoQualityLines(result.suggestions)
                                        onCaptureStatus(if (totalShots > 1) "${totalShots}장 저장 및 마지막 사진 분석 완료" else "저장 및 사진 품질 분석 완료 · 갤러리에서도 확인할 수 있습니다.")
                                    },
                                    onFailure = { message ->
                                        onPhotoQualitySummary("사진은 저장됐지만 분석하지 못했습니다.")
                                        onPhotoQualityLines(listOf(message))
                                        onCaptureStatus("사진 저장 완료 · 품질 분석은 실패했습니다.")
                                    }
                                )
                                Log.i(TAG, "Photo saved: $uri")
                            }
                        },
                        onFailure = { message ->
                            isCapturing = false
                            onCaptureStatus("촬영 실패: $message")
                            Log.e(TAG, "Capture failed: $message")
                        }
                    )
                }
                onCaptureActionAvailable { delaySeconds, requestedBurstCount ->
                    if (isCapturing) {
                        onCaptureStatus("카운트다운 또는 촬영이 이미 진행 중입니다.")
                    } else {
                        isCapturing = true
                        val safeDelay = CaptureTimerOptions.normalize(delaySeconds)
                        val burstCount = CaptureBurstOptions.normalize(requestedBurstCount)
                        if (safeDelay == 0) {
                            captureNow(burstCount, burstCount)
                        } else {
                            var remaining = safeDelay
                            lateinit var tick: Runnable
                            tick = Runnable {
                                if (isDisposed) return@Runnable
                                if (remaining <= 0) {
                                    countdownRunnable = null
                                    captureNow(burstCount, burstCount)
                                } else {
                                    onCaptureStatus("${remaining}초 후 ${burstCount}장 촬영")
                                    remaining -= 1
                                    timerHandler.postDelayed(tick, 1000L)
                                }
                            }
                            countdownRunnable = tick
                            timerHandler.post(tick)
                        }
                    }
                }
            } catch (error: Exception) {
                onCaptureActionAvailable(null)
                onZoomActionAvailable(null)
                onExposureActionAvailable(null)
                onManualExposureActionAvailable(null)
                onManualFocusActionAvailable(null)
                onWhiteBalanceActionAvailable(null)
                onWhiteBalancePresets(emptyList())
                onFocusPeakingPoints(emptyList())
                onZebraMarks(emptyList())
                onManualFocusSupport(false, 0f)
                onManualExposureSupport(false, 100, 800, 500_000L, 30_000_000_000L)
                onTorchActionAvailable(null)
                onLowLightBoostActionAvailable(null)
                onLowLightBoostSupport(false)
                onLowLightBoostState(false)
                onCaptureStatus("카메라 연결 실패: ${error.localizedMessage ?: "알 수 없는 오류"}")
                Log.e(TAG, "Camera binding failed", error)
            }
        }
        cameraProviderFuture.addListener(listener, mainExecutor)
        onDispose {
            isDisposed = true
            countdownRunnable?.let(timerHandler::removeCallbacks)
            countdownRunnable = null
            isCapturing = false
            onCaptureActionAvailable(null)
            onZoomActionAvailable(null)
            onExposureActionAvailable(null)
            onManualExposureActionAvailable(null)
            onManualFocusActionAvailable(null)
            onWhiteBalanceActionAvailable(null)
            onWhiteBalancePresets(emptyList())
            onFocusPeakingPoints(emptyList())
            onZebraMarks(emptyList())
            onManualFocusSupport(false, 0f)
            onManualExposureSupport(false, 100, 800, 500_000L, 30_000_000_000L)
            onTorchActionAvailable(null)
            onLowLightBoostActionAvailable(null)
            onLowLightBoostSupport(false)
            onLowLightBoostState(false)
            previewView.setOnTouchListener(null)
            imageAnalysis?.clearAnalyzer()
            imageAnalysis = null
            imageCapture = null
            runCatching { boundProvider?.unbindAll() }
            boundProvider = null
            analysisExecutor.shutdown()
            detector.close()
            imageLabeler.close()
            objectDetector.close()
        }
    }
    val ratioParts = captureAspectRatio.split(":").mapNotNull { it.toIntOrNull() }
    val selectedRatio = if (ratioParts.size == 2 && ratioParts.all { it > 0 }) ratioParts[0].toFloat() / ratioParts[1].toFloat() else 3f / 4f
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        val previewWidth = if (maxHeight * selectedRatio <= maxWidth) maxHeight * selectedRatio else maxWidth
        val previewHeight = previewWidth / selectedRatio
        AndroidView(factory = { previewView }, modifier = Modifier.width(previewWidth).height(previewHeight))
    }
}


/**
 * Samples the first (Y/luma) plane over the ImageProxy crop rectangle.
 * Uses absolute ByteBuffer reads and long index arithmetic so padded row/pixel
 * strides and non-zero buffer positions are handled without reading past limit.
 */
private fun sampleLumaGrid(proxy: ImageProxy, width: Int, height: Int): List<Int> {
    if (width <= 0 || height <= 0) return emptyList()
    val plane = proxy.planes.firstOrNull() ?: return emptyList()
    if (plane.rowStride <= 0 || plane.pixelStride <= 0) return emptyList()
    val crop = proxy.cropRect
    if (crop.width() <= 0 || crop.height() <= 0) return emptyList()

    val buffer = plane.buffer.duplicate()
    val base = buffer.position().toLong()
    val result = ArrayList<Int>(width * height)
    for (row in 0 until height) {
        val y = (crop.top + ((row + 0.5) * crop.height() / height).toInt())
            .coerceIn(crop.top, crop.bottom - 1)
        for (column in 0 until width) {
            val x = (crop.left + ((column + 0.5) * crop.width() / width).toInt())
                .coerceIn(crop.left, crop.right - 1)
            val index = base + y.toLong() * plane.rowStride + x.toLong() * plane.pixelStride
            if (index >= 0L && index < buffer.limit().toLong()) {
                result.add(buffer.get(index.toInt()).toInt() and 0xFF)
            }
        }
    }
    return result
}

private fun saveCapture(
    imageCapture: ImageCapture,
    context: android.content.Context,
    executor: Executor,
    onSaved: (Uri) -> Unit,
    onFailure: (String) -> Unit
) {
    val resolver = context.contentResolver
    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "LUMA_$timestamp.jpg")
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LumaCameraAI")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    val outputOptions = ImageCapture.OutputFileOptions.Builder(
        resolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
    ).build()
    imageCapture.takePicture(outputOptions, executor, object : ImageCapture.OnImageSavedCallback {
        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
            val uri = output.savedUri
            if (uri == null) {
                onFailure("저장된 사진 위치를 확인할 수 없습니다.")
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val ready = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                runCatching { resolver.update(uri, ready, null, null) }
            }
            onSaved(uri)
        }
        override fun onError(exception: ImageCaptureException) {
            onFailure(exception.localizedMessage ?: "사진을 저장하지 못했습니다.")
        }
    })
}

private fun analyzeSavedPhoto(
    uri: Uri,
    context: android.content.Context,
    worker: java.util.concurrent.ExecutorService,
    mainExecutor: Executor,
    onResult: (com.luma.camera.analysis.PhotoQualityResult) -> Unit,
    onFailure: (String) -> Unit
) {
    worker.execute {
        try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                ?: throw IllegalStateException("저장된 사진을 열 수 없습니다.")
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > 128 || bounds.outHeight / sampleSize > 128) {
                sampleSize *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: throw IllegalStateException("사진 미리보기를 생성할 수 없습니다.")
            val sample = Bitmap.createScaledBitmap(decoded, 64, 64, true)
            if (sample !== decoded) decoded.recycle()
            try {
                val pixels = IntArray(64 * 64)
                sample.getPixels(pixels, 0, 64, 0, 0, 64, 64)
                val grayscale = pixels.map { color ->
                    val red = (color shr 16) and 0xFF
                    val green = (color shr 8) and 0xFF
                    val blue = color and 0xFF
                    (red * 299 + green * 587 + blue * 114) / 1000
                }
                val result = PhotoQualityAnalyzer.analyze(PhotoQualityInput(64, 64, grayscale))
                mainExecutor.execute { onResult(result) }
            } finally {
                sample.recycle()
            }
        } catch (error: Exception) {
            val message = error.localizedMessage ?: "알 수 없는 분석 오류"
            mainExecutor.execute { onFailure(message) }
        }
    }
}

private fun WhiteBalancePreset.toCamera2Mode(): Int = when (this) {
    WhiteBalancePreset.AUTO -> CameraCharacteristics.CONTROL_AWB_MODE_AUTO
    WhiteBalancePreset.INCANDESCENT -> CameraCharacteristics.CONTROL_AWB_MODE_INCANDESCENT
    WhiteBalancePreset.FLUORESCENT -> CameraCharacteristics.CONTROL_AWB_MODE_FLUORESCENT
    WhiteBalancePreset.WARM_FLUORESCENT -> CameraCharacteristics.CONTROL_AWB_MODE_WARM_FLUORESCENT
    WhiteBalancePreset.DAYLIGHT -> CameraCharacteristics.CONTROL_AWB_MODE_DAYLIGHT
    WhiteBalancePreset.CLOUDY_DAYLIGHT -> CameraCharacteristics.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
    WhiteBalancePreset.TWILIGHT -> CameraCharacteristics.CONTROL_AWB_MODE_TWILIGHT
    WhiteBalancePreset.SHADE -> CameraCharacteristics.CONTROL_AWB_MODE_SHADE
}


private fun captureAspectRatioValue(value: String): Double {
    val parts = value.split(":").mapNotNull { it.toDoubleOrNull() }
    return if (parts.size == 2 && parts.all { it.isFinite() && it > 0.0 }) {
        parts[0] / parts[1]
    } else 0.75
}
}{lighting.guidance}")
                                        .distinct().joinToString(" · ")
                                    mainExecutor.execute { if (!isDisposed) onExposureMeter(meter.histogram.map { it.toFloat() }, combinedGuidance) }
                                }
                            }
                            if (currentFocusPeakingEnabled && meterNow - lastFocusPeakingTimestamp >= 250L) {
                                lastFocusPeakingTimestamp = meterNow
                                val width = 40
                                val height = 30
                                val samples = sampleLumaGrid(proxy, width, height)
                                if (samples.size == width * height) {
                                    val points = FocusPeakingAnalyzer.analyze(
                                        samples = samples,
                                        width = width,
                                        height = height,
                                        threshold = 48,
                                        rotationDegrees = proxy.imageInfo.rotationDegrees,
                                        mirrorHorizontally = lensFacing == CameraSelector.LENS_FACING_FRONT,
                                        maxPoints = 420
                                    )
                                    mainExecutor.execute { if (!isDisposed && currentFocusPeakingEnabled) onFocusPeakingPoints(points) }
                                }
                            }

                            if (currentZebraExposureEnabled && meterNow - lastZebraTimestamp >= 300L) {
                                lastZebraTimestamp = meterNow
                                val width = 32
                                val height = 24
                                val samples = sampleLumaGrid(proxy, width, height)
                                if (samples.size == width * height) {
                                    val marks = ZebraExposureAnalyzer.analyze(
                                        samples = samples,
                                        width = width,
                                        height = height,
                                        threshold = 245,
                                        rotationDegrees = proxy.imageInfo.rotationDegrees,
                                        mirrorHorizontally = lensFacing == CameraSelector.LENS_FACING_FRONT,
                                        maxMarks = 360
                                    )
                                    mainExecutor.execute { if (!isDisposed && currentZebraExposureEnabled) onZebraMarks(marks) }
                                }
                            }
                            val portraitMode = currentShootingIntent == ShootingIntent.PORTRAIT
                            val faceTask = if (portraitMode) detector.process(input) else Tasks.forResult(emptyList<com.google.mlkit.vision.face.Face>())
                            val now = SystemClock.elapsedRealtime()
                            val shouldLabelScene = now - lastSceneLabelTimestamp >= 1_000L
                            val labelTask = if (shouldLabelScene) {
                                lastSceneLabelTimestamp = now
                                imageLabeler.process(input)
                            } else {
                                Tasks.forResult(emptyList<ImageLabel>())
                            }
                            val shouldDetectObjects = !portraitMode && now - lastObjectDetectionTimestamp >= 500L
                            val objectTask = if (shouldDetectObjects) {
                                lastObjectDetectionTimestamp = now
                                objectDetector.process(input)
                            } else {
                                Tasks.forResult(emptyList<com.google.mlkit.vision.objects.DetectedObject>())
                            }
                            Tasks.whenAllComplete(faceTask, labelTask, objectTask).addOnCompleteListener(mainExecutor) {
                                if (!isDisposed) {
                                    if (portraitMode && faceTask.isSuccessful) {
                                        val face = faceTask.result.maxByOrNull { it.boundingBox.width().toLong() * it.boundingBox.height().toLong() }
                                        if (face == null) {
                                            onFaceLost()
                                        } else {
                                            val bounds = face.boundingBox
                                            val rotation = proxy.imageInfo.rotationDegrees
                                            val rotatedWidth = if (rotation == 90 || rotation == 270) mediaImage.height else mediaImage.width
                                            val rotatedHeight = if (rotation == 90 || rotation == 270) mediaImage.width else mediaImage.height
                                            val width = rotatedWidth.toDouble().coerceAtLeast(1.0)
                                            val height = rotatedHeight.toDouble().coerceAtLeast(1.0)
                                            val rawLeft = (bounds.left / width).coerceIn(0.0, 1.0)
                                            val rawRight = (bounds.right / width).coerceIn(0.0, 1.0)
                                            val left = if (lensFacing == CameraSelector.LENS_FACING_FRONT) 1.0 - rawRight else rawLeft
                                            val right = if (lensFacing == CameraSelector.LENS_FACING_FRONT) 1.0 - rawLeft else rawRight
                                            val centerX = (left + right) / 2.0
                                            val top = (bounds.top / height).coerceIn(0.0, 1.0)
                                            val bottom = (bounds.bottom / height).coerceIn(0.0, 1.0)
                                            val centerY = (top + bottom) / 2.0
                                            val area = ((right - left) * (bottom - top)).coerceIn(0.0, 1.0)
                                            onFaceDetected(centerX, centerY, area, left, top, right, bottom, width / height)
                                        }
                                    } else if (portraitMode) {
                                        Log.w(TAG, "On-device face detection failed", faceTask.exception)
                                    }
                                    if (shouldLabelScene) {
                                        if (labelTask.isSuccessful) {
                                            onSceneLabels(labelTask.result.map { SceneLabelInput(it.text, it.confidence.toDouble()) })
                                        } else {
                                            Log.w(TAG, "On-device scene labeling failed", labelTask.exception)
                                        }
                                    }
                                    if (shouldDetectObjects) {
                                        if (objectTask.isSuccessful) {
                                            val rotation = proxy.imageInfo.rotationDegrees
                                            val rotatedWidth = if (rotation == 90 || rotation == 270) mediaImage.height else mediaImage.width
                                            val rotatedHeight = if (rotation == 90 || rotation == 270) mediaImage.width else mediaImage.height
                                            val frameWidth = rotatedWidth.toDouble().coerceAtLeast(1.0)
                                            val frameHeight = rotatedHeight.toDouble().coerceAtLeast(1.0)
                                            val subjects = objectTask.result.mapNotNull { detected ->
                                                val bounds = detected.boundingBox
                                                val rawLeft = (bounds.left / frameWidth).coerceIn(0.0, 1.0)
                                                val rawRight = (bounds.right / frameWidth).coerceIn(0.0, 1.0)
                                                val left = if (lensFacing == CameraSelector.LENS_FACING_FRONT) 1.0 - rawRight else rawLeft
                                                val right = if (lensFacing == CameraSelector.LENS_FACING_FRONT) 1.0 - rawLeft else rawRight
                                                val bestLabel = detected.labels.maxByOrNull { it.confidence }
                                                DetectedSubjectInput(
                                                    left = left,
                                                    top = (bounds.top / frameHeight).coerceIn(0.0, 1.0),
                                                    right = right,
                                                    bottom = (bounds.bottom / frameHeight).coerceIn(0.0, 1.0),
                                                    label = bestLabel?.text,
                                                    confidence = bestLabel?.confidence?.toDouble() ?: 0.65
                                                )
                                            }
                                            onDetectedSubjects(subjects, frameWidth / frameHeight)
                                        } else {
                                            Log.w(TAG, "On-device object detection failed", objectTask.exception)
                                        }
                                    }
                                }
                                analysisBusy.set(false)
                                proxy.close()
                            }
                        } catch (error: Exception) {
                            analysisBusy.set(false)
                            proxy.close()
                            Log.w(TAG, "Camera frame analysis failed", error)
                        }
                    }
                }

                provider.unbindAll()
                val cameraSelector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
                if (!provider.hasCamera(cameraSelector)) {
                    throw IllegalStateException(if (lensFacing == CameraSelector.LENS_FACING_FRONT) "전면 카메라를 찾을 수 없습니다." else "후면 카메라를 찾을 수 없습니다.")
                }
                val boundCamera = provider.bindToLifecycle(
                    lifecycleOwner, cameraSelector, preview, capture, analysis
                )
                imageCapture = capture

                // Read Camera2 characteristics for the active rear camera. This is inspection only.
                val camera2Info = Camera2CameraInfo.from(boundCamera.cameraInfo)
                val isoRange = camera2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
                val shutterRange = camera2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
                val awbModes = camera2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES)
                    ?: intArrayOf(CameraCharacteristics.CONTROL_AWB_MODE_AUTO)
                val capabilities = camera2Info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                    ?: intArrayOf()
                val manualSensorSupported = capabilities.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)
                val minimumFocus = camera2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
                val camera2Control = runCatching { Camera2CameraControl.from(boundCamera.cameraControl) }.getOrNull()
                val supportedWhiteBalancePresets = awbModes.toList().mapNotNull { mode ->
                    when (mode) {
                        CameraCharacteristics.CONTROL_AWB_MODE_AUTO -> WhiteBalancePreset.AUTO
                        CameraCharacteristics.CONTROL_AWB_MODE_INCANDESCENT -> WhiteBalancePreset.INCANDESCENT
                        CameraCharacteristics.CONTROL_AWB_MODE_FLUORESCENT -> WhiteBalancePreset.FLUORESCENT
                        CameraCharacteristics.CONTROL_AWB_MODE_WARM_FLUORESCENT -> WhiteBalancePreset.WARM_FLUORESCENT
                        CameraCharacteristics.CONTROL_AWB_MODE_DAYLIGHT -> WhiteBalancePreset.DAYLIGHT
                        CameraCharacteristics.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT -> WhiteBalancePreset.CLOUDY_DAYLIGHT
                        CameraCharacteristics.CONTROL_AWB_MODE_TWILIGHT -> WhiteBalancePreset.TWILIGHT
                        CameraCharacteristics.CONTROL_AWB_MODE_SHADE -> WhiteBalancePreset.SHADE
                        else -> null
                    }
                }.distinct()
                onWhiteBalanceActionAvailable { preset ->
                    if (preset !in supportedWhiteBalancePresets || camera2Control == null) {
                        onCaptureStatus("선택한 화이트밸런스 모드를 지원하지 않습니다.")
                    } else {
                        val options = CaptureRequestOptions.Builder()
                            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, preset.toCamera2Mode())
                            .build()
                        val future = camera2Control.addCaptureRequestOptions(options)
                        future.addListener({
                            runCatching { future.get() }
                                .onSuccess { onCaptureStatus("화이트밸런스 적용 · ${preset.label}") }
                                .onFailure { error -> onCaptureStatus("화이트밸런스 적용 실패: ${error.localizedMessage ?: "카메라 오류"}") }
                        }, mainExecutor)
                    }
                }
                onWhiteBalancePresets(supportedWhiteBalancePresets)
                val manualFocusAvailable = manualSensorSupported && minimumFocus.isFinite() && minimumFocus > 0f && camera2Control != null
                onManualFocusSupport(manualFocusAvailable, if (manualFocusAvailable) minimumFocus else 0f)
                val manualExposureAvailable = manualSensorSupported &&
                    isoRange != null && isoRange.lower > 0 &&
                    shutterRange != null && shutterRange.lower > 0 &&
                    camera2Control != null
                onManualExposureSupport(manualExposureAvailable, isoRange?.lower ?: 100, isoRange?.upper ?: 800, shutterRange?.lower ?: 500_000L, shutterRange?.upper ?: 30_000_000_000L)
                onManualFocusActionAvailable { enabled, requestedDistance ->
                    if (!manualFocusAvailable || camera2Control == null) {
                        onCaptureStatus("이 렌즈는 수동 초점을 지원하지 않습니다.")
                    } else {
                        val options = CaptureRequestOptions.Builder()
                            .setCaptureRequestOption(
                                CaptureRequest.CONTROL_AF_MODE,
                                if (enabled) CaptureRequest.CONTROL_AF_MODE_OFF else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                            )
                            .apply {
                                if (enabled) setCaptureRequestOption(
                                    CaptureRequest.LENS_FOCUS_DISTANCE,
                                    ManualFocusOptions.normalizeDiopters(requestedDistance, minimumFocus)
                                )
                            }
                            .build()
                        val future = camera2Control.addCaptureRequestOptions(options)
                        future.addListener({
                            runCatching { future.get() }
                                .onSuccess { onCaptureStatus(if (enabled) "수동 초점 적용 · ${"%.2f".format(requestedDistance)} D" else "자동 초점으로 전환했습니다.") }
                                .onFailure { error -> onCaptureStatus("초점 설정 실패: ${error.localizedMessage ?: "카메라 오류"}") }
                        }, mainExecutor)
                    }
                }
                onManualExposureActionAvailable { enabled, requestedIso, requestedShutterNs ->
                    if (!manualExposureAvailable || camera2Control == null) {
                        onCaptureStatus("이 카메라는 수동 ISO·셔터를 지원하지 않습니다.")
                    } else if (!enabled) {
                        val future = camera2Control.clearCaptureRequestOptions()
                        future.addListener({
                            runCatching { future.get() }
                                .onSuccess {
                                    onRestoreManualFocus()
                                    onRestoreWhiteBalance()
                                    onCaptureStatus("자동 노출 모드로 전환했습니다.")
                                }
                                .onFailure { error -> onCaptureStatus("자동 노출 전환 실패: ${error.localizedMessage ?: "카메라 오류"}") }
                        }, mainExecutor)
                    } else {
                        val safeIso = ManualExposureOptions.normalizeIso(requestedIso, isoRange!!.lower, isoRange.upper)
                        val safeShutterNs = ManualExposureOptions.normalizeExposureTime(requestedShutterNs, shutterRange!!.lower, shutterRange.upper)
                        val options = CaptureRequestOptions.Builder()
                            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                            .setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, safeIso)
                            .setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, safeShutterNs)
                            .build()
                        val future = camera2Control.addCaptureRequestOptions(options)
                        future.addListener({
                            runCatching { future.get() }
                                .onSuccess { onCaptureStatus("수동 노출 적용 · ISO $safeIso · ${"%.1f".format(safeShutterNs / 1_000_000.0)} ms") }
                                .onFailure { error -> onCaptureStatus("수동 노출 적용 실패: ${error.localizedMessage ?: "카메라 오류"}") }
                        }, mainExecutor)
                    }
                }
                val awbNames = awbModes.toList().mapNotNull { mode ->
                    when (mode) {
                        CameraCharacteristics.CONTROL_AWB_MODE_AUTO -> "자동"
                        CameraCharacteristics.CONTROL_AWB_MODE_INCANDESCENT -> "백열등"
                        CameraCharacteristics.CONTROL_AWB_MODE_FLUORESCENT -> "형광등"
                        CameraCharacteristics.CONTROL_AWB_MODE_WARM_FLUORESCENT -> "온백색 형광등"
                        CameraCharacteristics.CONTROL_AWB_MODE_DAYLIGHT -> "주광"
                        CameraCharacteristics.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT -> "흐림"
                        CameraCharacteristics.CONTROL_AWB_MODE_TWILIGHT -> "황혼"
                        CameraCharacteristics.CONTROL_AWB_MODE_SHADE -> "그늘"
                        else -> null
                    }
                }.distinct()
                val isoText = isoRange?.let { "ISO ${it.lower}–${it.upper}" } ?: "ISO 범위 미제공"
                val shutterText = shutterRange?.let {
                    "셔터 ${"%.2f".format(it.lower / 1_000_000.0)}–${"%.2f".format(it.upper / 1_000_000.0)} ms"
                } ?: "셔터 범위 미제공"
                val manualText = if (manualSensorSupported && isoRange != null && shutterRange != null) {
                    "수동 ISO·셔터 지원"
                } else {
                    "수동 ISO·셔터 미지원 또는 제한"
                }
                val lowLightSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM &&
                    boundCamera.cameraInfo.isLowLightBoostSupported()
                onLowLightBoostSupport(lowLightSupported)
                onCameraCapabilitySummary(
                    (if (lensFacing == CameraSelector.LENS_FACING_FRONT) "전면 카메라 · " else "후면 카메라 · ") +
                        (if (boundCamera.cameraInfo.hasFlashUnit()) "플래시 있음" else "플래시 없음") + "\n" +
                        manualText + " · " + isoText + " · " + shutterText + "\n" +
                        "화이트밸런스: " + awbNames.joinToString(" · ").ifBlank { "지원 모드 확인 불가" } + "\n" +
                        "저조도 부스트: " + if (lowLightSupported) "지원" else "미지원"
                )

                val zoomState = boundCamera.cameraInfo.zoomState.value
                val minZoom = (zoomState?.minZoomRatio ?: 1f).coerceAtLeast(0.1f)
                val maxZoom = (zoomState?.maxZoomRatio ?: 1f).coerceAtLeast(minZoom)
                val currentZoom = zoomState?.zoomRatio?.coerceIn(minZoom, maxZoom) ?: minZoom
                onZoomInfo(currentZoom, minZoom, maxZoom)
                onZoomActionAvailable { ratio ->
                    val safeRatio = ratio.takeIf { it.isFinite() }?.coerceIn(minZoom, maxZoom) ?: minZoom
                    boundCamera.cameraControl.setZoomRatio(safeRatio)
                    onZoomInfo(safeRatio, minZoom, maxZoom)
                }
                val exposureRange = boundCamera.cameraInfo.exposureState.exposureCompensationRange
                val currentExposure = boundCamera.cameraInfo.exposureState.exposureCompensationIndex
                onExposureInfo(currentExposure, exposureRange.lower, exposureRange.upper)
                onExposureActionAvailable { index ->
                    val safeIndex = index.coerceIn(exposureRange.lower, exposureRange.upper)
                    boundCamera.cameraControl.setExposureCompensationIndex(safeIndex)
                    onExposureInfo(safeIndex, exposureRange.lower, exposureRange.upper)
                }
                onTorchInfo(false)
                onLowLightBoostState(false)
                onLowLightBoostActionAvailable { enabled ->
                    if (!lowLightSupported) {
                        onCaptureStatus("이 카메라는 저조도 부스트를 지원하지 않습니다.")
                    } else {
                        val requestId = ++lowLightRequestId
                        fun applyBoost() {
                            val future = boundCamera.cameraControl.enableLowLightBoostAsync(enabled)
                            future.addListener({
                                val result = runCatching { future.get() }
                                if (!isDisposed && requestId == lowLightRequestId) {
                                    result
                                        .onSuccess {
                                            onLowLightBoostState(enabled)
                                            onCaptureStatus(if (enabled) "저조도 부스트 활성화 · 어두운 환경에서 미리보기 보조" else "저조도 부스트 해제")
                                        }
                                        .onFailure { error ->
                                            onLowLightBoostState(false)
                                            onCaptureStatus("저조도 부스트 적용 실패: ${error.localizedMessage ?: "기기 설정 충돌"}")
                                        }
                                }
                            }, mainExecutor)
                        }
                        if (enabled && boundCamera.cameraInfo.hasFlashUnit()) {
                            val torchOffFuture = boundCamera.cameraControl.enableTorch(false)
                            torchOffFuture.addListener({
                                val torchOffResult = runCatching { torchOffFuture.get() }
                                if (!isDisposed && requestId == lowLightRequestId) {
                                    torchOffResult
                                        .onSuccess {
                                            onTorchInfo(false)
                                            applyBoost()
                                        }
                                        .onFailure { error ->
                                            onCaptureStatus("플래시를 끄지 못해 저조도 부스트를 적용하지 못했습니다: ${error.localizedMessage ?: "카메라 오류"}")
                                        }
                                }
                            }, mainExecutor)
                        } else {
                            applyBoost()
                        }
                    }
                }
                onTorchActionAvailable { enabled ->
                    if (boundCamera.cameraInfo.hasFlashUnit()) {
                        val future = boundCamera.cameraControl.enableTorch(enabled)
                        future.addListener({
                            runCatching { future.get() }
                                .onSuccess {
                                    if (!isDisposed) {
                                        if (enabled) onLowLightBoostState(false)
                                        onTorchInfo(enabled)
                                    }
                                }
                                .onFailure { error ->
                                    if (!isDisposed) {
                                        onCaptureStatus("플래시 설정 실패: ${error.localizedMessage ?: "카메라 오류"}")
                                    }
                                }
                        }, mainExecutor)
                    }
                }
                var pinchInProgress = false
                val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    override fun onScaleBegin(detector: ScaleGestureDetector): Boolean { pinchInProgress = true; return true }
                    override fun onScale(detector: ScaleGestureDetector): Boolean {
                        val zoom = boundCamera.cameraInfo.zoomState.value ?: return true
                        val target = (zoom.zoomRatio * detector.scaleFactor).coerceIn(zoom.minZoomRatio, zoom.maxZoomRatio)
                        boundCamera.cameraControl.setZoomRatio(target)
                        return true
                    }
                    override fun onScaleEnd(detector: ScaleGestureDetector) { previewView.post { pinchInProgress = false } }
                })
                previewView.setOnTouchListener { _, event ->
                    scaleDetector.onTouchEvent(event)
                    when (event.actionMasked) {
                        MotionEvent.ACTION_UP -> {
                            if (!pinchInProgress && event.pointerCount == 1) {
                                val point = previewView.meteringPointFactory.createPoint(event.x, event.y)
                                boundCamera.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
                                onCaptureStatus("선택한 위치에 초점을 맞추는 중…")
                                onFocusPoint(
                                    (event.x / previewView.width.coerceAtLeast(1)).coerceIn(0f, 1f).toDouble(),
                                    (event.y / previewView.height.coerceAtLeast(1)).coerceIn(0f, 1f).toDouble()
                                )
                            }
                            true
                        }
                        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> true
                        else -> true
                    }
                }
                onCaptureStatus((if (lensFacing == CameraSelector.LENS_FACING_FRONT) "전면" else "후면") + " 카메라 연결됨 · 얼굴/장면 분석 및 터치 초점 준비")
                fun captureNow(remainingShots: Int, totalShots: Int) {
                    val activeCapture = imageCapture
                    if (activeCapture == null) {
                        isCapturing = false
                        onCaptureStatus("카메라가 아직 준비되지 않았습니다.")
                        return
                    }
                    activeCapture.targetRotation = previewView.display?.rotation ?: Surface.ROTATION_0
                    val completedShots = totalShots - remainingShots
                    onCaptureStatus(if (totalShots > 1) "연속 촬영 중 · ${completedShots + 1}/$totalShots" else "사진 촬영 중…")
                    saveCapture(activeCapture, context, mainExecutor,
                        onSaved = { uri ->
                            if (remainingShots > 1) {
                                onCaptureStatus("연속 촬영 저장 중 · ${completedShots + 1}/$totalShots")
                                captureNow(remainingShots - 1, totalShots)
                            } else {
                                isCapturing = false
                                onCaptureStatus("저장 완료 · 사진 품질 분석 중…")
                                onPhotoQualitySummary("저장된 사진을 기기 안에서 분석하고 있습니다.")
                                onPhotoQualityLines(emptyList())
                                analyzeSavedPhoto(uri, context, qualityExecutor, mainExecutor,
                                    onResult = { result ->
                                        onPhotoQualitySummary("종합 ${result.score}점 · 노출 ${result.exposureScore}점 · 명암 ${result.contrastScore}점 · 디테일 ${result.detailScore}점")
                                        onPhotoQualityLines(result.suggestions)
                                        onCaptureStatus(if (totalShots > 1) "${totalShots}장 저장 및 마지막 사진 분석 완료" else "저장 및 사진 품질 분석 완료 · 갤러리에서도 확인할 수 있습니다.")
                                    },
                                    onFailure = { message ->
                                        onPhotoQualitySummary("사진은 저장됐지만 분석하지 못했습니다.")
                                        onPhotoQualityLines(listOf(message))
                                        onCaptureStatus("사진 저장 완료 · 품질 분석은 실패했습니다.")
                                    }
                                )
                                Log.i(TAG, "Photo saved: $uri")
                            }
                        },
                        onFailure = { message ->
                            isCapturing = false
                            onCaptureStatus("촬영 실패: $message")
                            Log.e(TAG, "Capture failed: $message")
                        }
                    )
                }
                onCaptureActionAvailable { delaySeconds, requestedBurstCount ->
                    if (isCapturing) {
                        onCaptureStatus("카운트다운 또는 촬영이 이미 진행 중입니다.")
                    } else {
                        isCapturing = true
                        val safeDelay = CaptureTimerOptions.normalize(delaySeconds)
                        val burstCount = CaptureBurstOptions.normalize(requestedBurstCount)
                        if (safeDelay == 0) {
                            captureNow(burstCount, burstCount)
                        } else {
                            var remaining = safeDelay
                            lateinit var tick: Runnable
                            tick = Runnable {
                                if (isDisposed) return@Runnable
                                if (remaining <= 0) {
                                    countdownRunnable = null
                                    captureNow(burstCount, burstCount)
                                } else {
                                    onCaptureStatus("${remaining}초 후 ${burstCount}장 촬영")
                                    remaining -= 1
                                    timerHandler.postDelayed(tick, 1000L)
                                }
                            }
                            countdownRunnable = tick
                            timerHandler.post(tick)
                        }
                    }
                }
            } catch (error: Exception) {
                onCaptureActionAvailable(null)
                onZoomActionAvailable(null)
                onExposureActionAvailable(null)
                onManualExposureActionAvailable(null)
                onManualFocusActionAvailable(null)
                onWhiteBalanceActionAvailable(null)
                onWhiteBalancePresets(emptyList())
                onFocusPeakingPoints(emptyList())
                onZebraMarks(emptyList())
                onManualFocusSupport(false, 0f)
                onManualExposureSupport(false, 100, 800, 500_000L, 30_000_000_000L)
                onTorchActionAvailable(null)
                onLowLightBoostActionAvailable(null)
                onLowLightBoostSupport(false)
                onLowLightBoostState(false)
                onCaptureStatus("카메라 연결 실패: ${error.localizedMessage ?: "알 수 없는 오류"}")
                Log.e(TAG, "Camera binding failed", error)
            }
        }
        cameraProviderFuture.addListener(listener, mainExecutor)
        onDispose {
            isDisposed = true
            countdownRunnable?.let(timerHandler::removeCallbacks)
            countdownRunnable = null
            isCapturing = false
            onCaptureActionAvailable(null)
            onZoomActionAvailable(null)
            onExposureActionAvailable(null)
            onManualExposureActionAvailable(null)
            onManualFocusActionAvailable(null)
            onWhiteBalanceActionAvailable(null)
            onWhiteBalancePresets(emptyList())
            onFocusPeakingPoints(emptyList())
            onZebraMarks(emptyList())
            onManualFocusSupport(false, 0f)
            onManualExposureSupport(false, 100, 800, 500_000L, 30_000_000_000L)
            onTorchActionAvailable(null)
            onLowLightBoostActionAvailable(null)
            onLowLightBoostSupport(false)
            onLowLightBoostState(false)
            previewView.setOnTouchListener(null)
            imageAnalysis?.clearAnalyzer()
            imageAnalysis = null
            imageCapture = null
            runCatching { boundProvider?.unbindAll() }
            boundProvider = null
            analysisExecutor.shutdown()
            detector.close()
            imageLabeler.close()
            objectDetector.close()
        }
    }
    val ratioParts = captureAspectRatio.split(":").mapNotNull { it.toIntOrNull() }
    val selectedRatio = if (ratioParts.size == 2 && ratioParts.all { it > 0 }) ratioParts[0].toFloat() / ratioParts[1].toFloat() else 3f / 4f
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        val previewWidth = if (maxHeight * selectedRatio <= maxWidth) maxHeight * selectedRatio else maxWidth
        val previewHeight = previewWidth / selectedRatio
        AndroidView(factory = { previewView }, modifier = Modifier.width(previewWidth).height(previewHeight))
    }
}


/**
 * Samples the first (Y/luma) plane over the ImageProxy crop rectangle.
 * Uses absolute ByteBuffer reads and long index arithmetic so padded row/pixel
 * strides and non-zero buffer positions are handled without reading past limit.
 */
private fun sampleLumaGrid(proxy: ImageProxy, width: Int, height: Int): List<Int> {
    if (width <= 0 || height <= 0) return emptyList()
    val plane = proxy.planes.firstOrNull() ?: return emptyList()
    if (plane.rowStride <= 0 || plane.pixelStride <= 0) return emptyList()
    val crop = proxy.cropRect
    if (crop.width() <= 0 || crop.height() <= 0) return emptyList()

    val buffer = plane.buffer.duplicate()
    val base = buffer.position().toLong()
    val result = ArrayList<Int>(width * height)
    for (row in 0 until height) {
        val y = (crop.top + ((row + 0.5) * crop.height() / height).toInt())
            .coerceIn(crop.top, crop.bottom - 1)
        for (column in 0 until width) {
            val x = (crop.left + ((column + 0.5) * crop.width() / width).toInt())
                .coerceIn(crop.left, crop.right - 1)
            val index = base + y.toLong() * plane.rowStride + x.toLong() * plane.pixelStride
            if (index >= 0L && index < buffer.limit().toLong()) {
                result.add(buffer.get(index.toInt()).toInt() and 0xFF)
            }
        }
    }
    return result
}

private fun saveCapture(
    imageCapture: ImageCapture,
    context: android.content.Context,
    executor: Executor,
    onSaved: (Uri) -> Unit,
    onFailure: (String) -> Unit
) {
    val resolver = context.contentResolver
    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "LUMA_$timestamp.jpg")
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LumaCameraAI")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    val outputOptions = ImageCapture.OutputFileOptions.Builder(
        resolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
    ).build()
    imageCapture.takePicture(outputOptions, executor, object : ImageCapture.OnImageSavedCallback {
        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
            val uri = output.savedUri
            if (uri == null) {
                onFailure("저장된 사진 위치를 확인할 수 없습니다.")
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val ready = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                runCatching { resolver.update(uri, ready, null, null) }
            }
            onSaved(uri)
        }
        override fun onError(exception: ImageCaptureException) {
            onFailure(exception.localizedMessage ?: "사진을 저장하지 못했습니다.")
        }
    })
}

private fun analyzeSavedPhoto(
    uri: Uri,
    context: android.content.Context,
    worker: java.util.concurrent.ExecutorService,
    mainExecutor: Executor,
    onResult: (com.luma.camera.analysis.PhotoQualityResult) -> Unit,
    onFailure: (String) -> Unit
) {
    worker.execute {
        try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                ?: throw IllegalStateException("저장된 사진을 열 수 없습니다.")
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > 128 || bounds.outHeight / sampleSize > 128) {
                sampleSize *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: throw IllegalStateException("사진 미리보기를 생성할 수 없습니다.")
            val sample = Bitmap.createScaledBitmap(decoded, 64, 64, true)
            if (sample !== decoded) decoded.recycle()
            try {
                val pixels = IntArray(64 * 64)
                sample.getPixels(pixels, 0, 64, 0, 0, 64, 64)
                val grayscale = pixels.map { color ->
                    val red = (color shr 16) and 0xFF
                    val green = (color shr 8) and 0xFF
                    val blue = color and 0xFF
                    (red * 299 + green * 587 + blue * 114) / 1000
                }
                val result = PhotoQualityAnalyzer.analyze(PhotoQualityInput(64, 64, grayscale))
                mainExecutor.execute { onResult(result) }
            } finally {
                sample.recycle()
            }
        } catch (error: Exception) {
            val message = error.localizedMessage ?: "알 수 없는 분석 오류"
            mainExecutor.execute { onFailure(message) }
        }
    }
}

private fun WhiteBalancePreset.toCamera2Mode(): Int = when (this) {
    WhiteBalancePreset.AUTO -> CameraCharacteristics.CONTROL_AWB_MODE_AUTO
    WhiteBalancePreset.INCANDESCENT -> CameraCharacteristics.CONTROL_AWB_MODE_INCANDESCENT
    WhiteBalancePreset.FLUORESCENT -> CameraCharacteristics.CONTROL_AWB_MODE_FLUORESCENT
    WhiteBalancePreset.WARM_FLUORESCENT -> CameraCharacteristics.CONTROL_AWB_MODE_WARM_FLUORESCENT
    WhiteBalancePreset.DAYLIGHT -> CameraCharacteristics.CONTROL_AWB_MODE_DAYLIGHT
    WhiteBalancePreset.CLOUDY_DAYLIGHT -> CameraCharacteristics.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
    WhiteBalancePreset.TWILIGHT -> CameraCharacteristics.CONTROL_AWB_MODE_TWILIGHT
    WhiteBalancePreset.SHADE -> CameraCharacteristics.CONTROL_AWB_MODE_SHADE
}


private fun captureAspectRatioValue(value: String): Double {
    val parts = value.split(":").mapNotNull { it.toDoubleOrNull() }
    return if (parts.size == 2 && parts.all { it.isFinite() && it > 0.0 }) {
        parts[0] / parts[1]
    } else 0.75
}
