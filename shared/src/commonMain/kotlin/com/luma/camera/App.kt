package com.luma.camera

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.luma.camera.analysis.ShootingIntent
import com.luma.camera.analysis.WhiteBalancePreset
import com.luma.camera.analysis.FocusPeakingPoint
import com.luma.camera.analysis.ZebraMark
import com.luma.camera.analysis.CaptureTimerOptions
import com.luma.camera.analysis.CaptureBurstOptions
import kotlin.math.abs

private val Background = Color(0xFF080B0F)
private val Panel = Color(0xFF141A21)
private val PanelRaised = Color(0xFF1C252E)
private val Accent = Color(0xFFB7F36B)
private val Muted = Color(0xFF98A5B3)
private val TextMain = Color(0xFFF4F7F9)
private val Warning = Color(0xFFFFC477)

@Composable
fun App(
    cameraPreview: @Composable () -> Unit = { PreviewPlaceholder() },
    isFrontCamera: Boolean = false,
    onToggleCamera: () -> Unit = {},
    onCaptureClick: () -> Unit = {},
    captureStatus: String = "카메라 연결 대기 중",
    zoomRatio: Float = 1f,
    minZoomRatio: Float = 1f,
    maxZoomRatio: Float = 1f,
    onZoomChange: (Float) -> Unit = {},
    exposureIndex: Int = 0,
    minExposureIndex: Int = 0,
    maxExposureIndex: Int = 0,
    onExposureChange: (Int) -> Unit = {},
    manualExposureSupported: Boolean = false,
    manualExposureEnabled: Boolean = false,
    manualIso: Int = 100,
    manualIsoMin: Int = 100,
    manualIsoMax: Int = 800,
    manualShutterNs: Long = 16_666_667L,
    manualShutterMinNs: Long = 500_000L,
    manualShutterMaxNs: Long = 30_000_000_000L,
    onManualIsoChange: (Int) -> Unit = {},
    onManualShutterChange: (Long) -> Unit = {},
    onManualExposureToggle: (Boolean) -> Unit = {},
    onApplyManualExposure: () -> Unit = {},
    manualFocusSupported: Boolean = false,
    manualFocusEnabled: Boolean = false,
    manualFocusDistance: Float = 0f,
    minimumFocusDistance: Float = 0f,
    onManualFocusToggle: (Boolean) -> Unit = {},
    onManualFocusDistanceChange: (Float) -> Unit = {},
    onApplyManualFocus: () -> Unit = {},
    whiteBalancePresets: List<WhiteBalancePreset> = emptyList(),
    selectedWhiteBalancePreset: WhiteBalancePreset = WhiteBalancePreset.AUTO,
    onWhiteBalancePresetChange: (WhiteBalancePreset) -> Unit = {},
    exposureHistogram: List<Float> = emptyList(),
    exposureWarning: String = "노출 분석 준비 중",
    focusPeakingEnabled: Boolean = false,
    focusPeakingPoints: List<FocusPeakingPoint> = emptyList(),
    onFocusPeakingToggle: (Boolean) -> Unit = {},
    zebraExposureEnabled: Boolean = false,
    zebraMarks: List<ZebraMark> = emptyList(),
    onZebraExposureToggle: (Boolean) -> Unit = {},
    lowLightBoostSupported: Boolean = false,
    lowLightBoostEnabled: Boolean = false,
    onLowLightBoostToggle: (Boolean) -> Unit = {},
    horizonTiltDegrees: Float = 0f,
    compositionGuidance: String = "피사체를 찾는 중입니다.",
    shootingIntent: ShootingIntent = ShootingIntent.PORTRAIT,
    onShootingIntentChange: (ShootingIntent) -> Unit = {},
    adviceSummary: String = "",
    adviceLines: List<String> = emptyList(),
    suggestedZoomRatio: Float? = null,
    onApplySuggestedZoom: (Float) -> Unit = {},
    suggestedExposureIndex: Int? = null,
    onApplySuggestedExposure: (Int) -> Unit = {},
    photoQualitySummary: String = "",
    photoQualityLines: List<String> = emptyList(),
    cameraCapabilitySummary: String = "",
    sceneRecognitionSummary: String = "",
    recognizedShootingIntent: ShootingIntent? = null,
    onApplyRecognizedScene: (ShootingIntent) -> Unit = {},
    torchEnabled: Boolean = false,
    onTorchToggle: (Boolean) -> Unit = {},
    captureTimerSeconds: Int = 0,
    onCaptureTimerChange: (Int) -> Unit = {},
    captureBurstCount: Int = 1,
    onCaptureBurstCountChange: (Int) -> Unit = {},
    gridMode: String = "삼분할",
    onGridModeChange: (String) -> Unit = {},
    captureAspectRatio: String = "3:4",
    onCaptureAspectRatioChange: (String) -> Unit = {},
    aiGuideCenterX: Double = 0.5,
    aiGuideCenterY: Double = 0.5,
    aiGuideAreaRatio: Double = 0.0,
    aiGuideTargetX: Double = 0.66,
    aiGuideTargetY: Double = 0.54,
    aiGuideBoxLeft: Double = 0.35,
    aiGuideBoxTop: Double = 0.35,
    aiGuideBoxRight: Double = 0.65,
    aiGuideBoxBottom: Double = 0.65,
    focusPointX: Double = 0.5,
    focusPointY: Double = 0.5,
    focusPointVisible: Boolean = false,
    updateContent: @Composable () -> Unit = {}
) {
    var activeCategory by remember { mutableStateOf("") }
    val categories = listOf("AI 가이드", "렌즈·노출", "촬영 설정", "사진 결과", "업데이트")
    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = Background) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 3.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.size(38.dp).clip(RoundedCornerShape(13.dp)).background(Accent),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("L", color = Color(0xFF10170B), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                    }
                    Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
                        Text("LUMA CAMERA", color = TextMain, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("온디바이스 촬영 어시스턴트 · LOCAL AI", color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                    Button(
                        onClick = onToggleCamera,
                        modifier = Modifier.height(34.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 11.dp, vertical = 0.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PanelRaised, contentColor = Accent),
                        shape = CircleShape
                    ) { Text(if (isFrontCamera) "전면" else "후면", style = MaterialTheme.typography.labelSmall) }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    ShootingIntent.values().forEach { intent ->
                        val selected = shootingIntent == intent
                        Button(
                            onClick = { onShootingIntentChange(intent) },
                            modifier = Modifier.height(38.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 17.dp, vertical = 0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selected) Accent else Panel,
                                contentColor = if (selected) Color(0xFF10170B) else Muted
                            ),
                            shape = CircleShape
                        ) {
                            Text(intent.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                if (activeCategory == "촬영 설정") {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text("타이머", color = Muted, style = MaterialTheme.typography.labelSmall)
                    CaptureTimerOptions.seconds.forEach { seconds ->
                        val selected = captureTimerSeconds == seconds
                        Button(
                            onClick = { onCaptureTimerChange(seconds) },
                            modifier = Modifier.height(32.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selected) Accent else Panel,
                                contentColor = if (selected) Color(0xFF10170B) else Muted
                            ),
                            shape = CircleShape
                        ) { Text(if (seconds == 0) "끔" else "${seconds}초", style = MaterialTheme.typography.labelSmall) }
                    }
                    Text("연사", color = Muted, style = MaterialTheme.typography.labelSmall)
                    CaptureBurstOptions.counts.forEach { count ->
                        val selected = captureBurstCount == count
                        Button(
                            onClick = { onCaptureBurstCountChange(count) },
                            modifier = Modifier.height(32.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selected) Accent else Panel,
                                contentColor = if (selected) Color(0xFF10170B) else Muted
                            ),
                            shape = CircleShape
                        ) { Text(if (count == 1) "1장" else "${count}연사", style = MaterialTheme.typography.labelSmall) }
                    }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = { onFocusPeakingToggle(!focusPeakingEnabled) },
                        modifier = Modifier.height(32.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (focusPeakingEnabled) Accent else Panel,
                            contentColor = if (focusPeakingEnabled) Color(0xFF10170B) else Muted
                        ),
                        shape = CircleShape
                    ) { Text(if (focusPeakingEnabled) "초점 강조 ON" else "초점 강조 OFF", style = MaterialTheme.typography.labelSmall) }
                    Button(
                        onClick = { onZebraExposureToggle(!zebraExposureEnabled) },
                        modifier = Modifier.height(32.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (zebraExposureEnabled) Warning else Panel,
                            contentColor = if (zebraExposureEnabled) Color(0xFF10170B) else Muted
                        ),
                        shape = CircleShape
                    ) { Text(if (zebraExposureEnabled) "ZEBRA ON" else "ZEBRA OFF", style = MaterialTheme.typography.labelSmall) }
                    if (lowLightBoostSupported) {
                        Button(
                            onClick = { onLowLightBoostToggle(!lowLightBoostEnabled) },
                            enabled = !manualExposureEnabled || lowLightBoostEnabled,
                            modifier = Modifier.height(32.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (lowLightBoostEnabled) Color(0xFF9AD7FF) else Panel,
                                contentColor = if (lowLightBoostEnabled) Color(0xFF08131B) else Muted,
                                disabledContainerColor = Panel,
                                disabledContentColor = Muted.copy(alpha = 0.45f)
                            ),
                            shape = CircleShape
                        ) {
                            Text(
                                when {
                                    lowLightBoostEnabled -> "저조도 ON"
                                    manualExposureEnabled -> "저조도 · 자동노출 필요"
                                    else -> "저조도"
                                },
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    listOf("삼분할", "중앙", "끄기").forEach { mode ->
                        val selected = gridMode == mode
                        Button(
                            onClick = { onGridModeChange(mode) },
                            modifier = Modifier.height(32.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selected) PanelRaised else Panel,
                                contentColor = if (selected) Accent else Muted
                            ),
                            shape = CircleShape
                        ) { Text(mode, style = MaterialTheme.typography.labelSmall) }
                    }
                }
                }
                Box(
                    modifier = Modifier.fillMaxWidth().weight(2.3f)
                        .clip(RoundedCornerShape(15.dp)).background(PanelRaised)
                ) {
                    cameraPreview()
                    if (focusPeakingEnabled && focusPeakingPoints.isNotEmpty()) {
                        Canvas(Modifier.fillMaxSize()) {
                            focusPeakingPoints.forEach { point ->
                                drawCircle(
                                    color = Color(0xFF8DFF45).copy(alpha = 0.88f),
                                    radius = 2.1.dp.toPx(),
                                    center = Offset(point.x * size.width, point.y * size.height)
                                )
                            }
                        }
                    }
                    if (zebraExposureEnabled && zebraMarks.isNotEmpty()) {
                        Canvas(Modifier.fillMaxSize()) {
                            val half = 3.2.dp.toPx()
                            zebraMarks.forEach { mark ->
                                val center = Offset(mark.x * size.width, mark.y * size.height)
                                drawLine(
                                    color = Color(0xFFFFC34D).copy(alpha = 0.92f),
                                    start = Offset(center.x - half, center.y + half),
                                    end = Offset(center.x + half, center.y - half),
                                    strokeWidth = 1.7.dp.toPx(),
                                    cap = StrokeCap.Square
                                )
                            }
                        }
                    }
                    CompositionGrid(Modifier.fillMaxSize(), gridMode)
                    AiCompositionOverlay(
                        Modifier.fillMaxSize(),
                        aiGuideCenterX, aiGuideCenterY, aiGuideAreaRatio,
                        aiGuideTargetX, aiGuideTargetY,
                        aiGuideBoxLeft, aiGuideBoxTop, aiGuideBoxRight, aiGuideBoxBottom,
                        captureAspectRatio, shootingIntent
                    )
                    Column(
                        modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                            .clip(RoundedCornerShape(12.dp)).background(Color(0xCC080B0F))
                            .padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text("AI 실시간 가이드", color = Accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        Text(
                            adviceSummary.ifBlank { "장면과 피사체를 분석하고 있습니다." },
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2
                        )
                    }
                    if (suggestedZoomRatio != null || suggestedExposureIndex != null) {
                        Row(
                            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
                                .clip(RoundedCornerShape(14.dp)).background(Color(0xDD080B0F))
                                .padding(6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            suggestedZoomRatio?.let { target ->
                                Button(
                                    onClick = { onApplySuggestedZoom(target) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color(0xFF10170B)),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                                    shape = CircleShape
                                ) { Text("줌 " + "%.1f".format(target) + "× 적용", style = MaterialTheme.typography.labelSmall) }
                            }
                            suggestedExposureIndex?.let { target ->
                                Button(
                                    onClick = { onApplySuggestedExposure(target) },
                                    colors = ButtonDefaults.buttonColors(containerColor = PanelRaised, contentColor = Accent),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                                    shape = CircleShape
                                ) { Text("노출 적용", style = MaterialTheme.typography.labelSmall) }
                            }
                        }
                    }
                    if (focusPointVisible) {
                        Canvas(Modifier.fillMaxSize()) {
                            val ratioParts = captureAspectRatio.split(":").mapNotNull { it.toFloatOrNull() }
                            val frameRatio = if (ratioParts.size == 2 && ratioParts.all { it > 0f }) ratioParts[0] / ratioParts[1] else 3f / 4f
                            val frameWidth = if (size.height * frameRatio <= size.width) size.height * frameRatio else size.width
                            val frameHeight = frameWidth / frameRatio
                            val originX = (size.width - frameWidth) / 2f
                            val originY = (size.height - frameHeight) / 2f
                            val fx = originX + focusPointX.toFloat().coerceIn(0f, 1f) * frameWidth
                            val fy = originY + focusPointY.toFloat().coerceIn(0f, 1f) * frameHeight
                            drawCircle(Color(0xFFFFD84D), 34.dp.toPx(), Offset(fx, fy), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                            drawLine(Color(0xFFFFD84D), Offset(fx - 12.dp.toPx(), fy), Offset(fx + 12.dp.toPx(), fy), 1.5.dp.toPx())
                            drawLine(Color(0xFFFFD84D), Offset(fx, fy - 12.dp.toPx()), Offset(fx, fy + 12.dp.toPx()), 1.5.dp.toPx())
                        }
                    }
                    Column(
                        modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)
                            .clip(RoundedCornerShape(13.dp)).background(Color(0x99080B0F)).padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        val levelOk = abs(horizonTiltDegrees) < 1.5f
                        Text(if (levelOk) "수평 양호" else "수평 조정", color = if (levelOk) Accent else Warning, style = MaterialTheme.typography.labelSmall)
                        Text("${"%.1f".format(abs(horizonTiltDegrees))}°", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    categories.forEach { category ->
                        val selected = activeCategory == category
                        Button(
                            onClick = { activeCategory = if (selected) "" else category },
                            modifier = Modifier.height(44.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 15.dp, vertical = 0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selected) Accent else Panel,
                                contentColor = if (selected) Color(0xFF10170B) else Muted
                            ),
                            shape = CircleShape
                        ) { Text(category, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold) }
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth().weight(1.3f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    if (activeCategory == "AI 가이드") {
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("AI 구도 추천", color = TextMain, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(adviceSummary.ifBlank { "장면에 맞는 촬영 구도를 분석합니다." }, color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        if (suggestedZoomRatio != null) {
                            Button(
                                onClick = { onApplySuggestedZoom(suggestedZoomRatio) },
                                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color(0xFF10170B)),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                                shape = CircleShape
                            ) { Text("${"%.1f".format(suggestedZoomRatio)}× 적용", style = MaterialTheme.typography.labelSmall) }
                        }
                    }
                    adviceLines.take(4).forEach { line ->
                        Text("· $line", color = Muted, style = MaterialTheme.typography.bodySmall)
                    }

                    if (sceneRecognitionSummary.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                                .background(PanelRaised).padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("온디바이스 장면 인식", color = Accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                Text(sceneRecognitionSummary, color = TextMain, style = MaterialTheme.typography.bodySmall)
                            }
                            if (recognizedShootingIntent != null) {
                                Button(
                                    onClick = { onApplyRecognizedScene(recognizedShootingIntent) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color(0xFF10170B)),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 11.dp, vertical = 7.dp),
                                    shape = CircleShape
                                ) { Text("모드 적용", style = MaterialTheme.typography.labelSmall) }
                            }
                        }
                    }

                    }

                    if (activeCategory == "렌즈·노출") {
                    Column(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("렌즈 · 노출", color = TextMain, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.weight(1f))
                            Text("기기 지원 범위", color = Accent, style = MaterialTheme.typography.labelSmall)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("줌  ${"%.1f".format(zoomRatio)}×", color = TextMain, modifier = Modifier.weight(1f))
                            Text("${"%.1f".format(minZoomRatio)}× – ${"%.1f".format(maxZoomRatio)}×", color = Muted, style = MaterialTheme.typography.labelSmall)
                        }
                        Slider(
                            value = zoomRatio.coerceIn(minZoomRatio, maxZoomRatio.coerceAtLeast(minZoomRatio)),
                            onValueChange = onZoomChange,
                            valueRange = minZoomRatio..maxZoomRatio.coerceAtLeast(minZoomRatio + 0.01f),
                            enabled = maxZoomRatio > minZoomRatio + 0.01f
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("노출 보정", color = TextMain, modifier = Modifier.weight(1f))
                            Text(if (exposureIndex > 0) "+$exposureIndex" else exposureIndex.toString(), color = Accent, fontWeight = FontWeight.Bold)
                        }
                        if (maxExposureIndex > minExposureIndex) {
                            Slider(
                                value = exposureIndex.toFloat().coerceIn(minExposureIndex.toFloat(), maxExposureIndex.toFloat()),
                                onValueChange = { onExposureChange(it.toInt()) },
                                valueRange = minExposureIndex.toFloat()..maxExposureIndex.toFloat(),
                                steps = (maxExposureIndex - minExposureIndex - 1).coerceAtLeast(0),
                                enabled = !manualExposureEnabled
                            )
                        } else {
                            Text("이 기기에서 노출 보정 범위를 제공하지 않습니다.", color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        if (manualExposureSupported) {
                            Column(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(PanelRaised).padding(11.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("수동 노출", color = TextMain, fontWeight = FontWeight.SemiBold)
                                        Text(if (manualExposureEnabled) "ISO·셔터 수동 제어 중" else "자동 노출 사용 중", color = Muted, style = MaterialTheme.typography.labelSmall)
                                    }
                                    Button(
                                        onClick = { onManualExposureToggle(!manualExposureEnabled) },
                                        enabled = !lowLightBoostEnabled || manualExposureEnabled,
                                        colors = ButtonDefaults.buttonColors(containerColor = if (manualExposureEnabled) Accent else Panel, contentColor = if (manualExposureEnabled) Color(0xFF10170B) else TextMain),
                                        shape = CircleShape
                                    ) { Text(if (manualExposureEnabled) "자동 전환" else "수동 전환") }
                                }
                                if (manualExposureEnabled) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("ISO", color = TextMain, modifier = Modifier.weight(1f))
                                        Text(manualIso.toString(), color = Accent, fontWeight = FontWeight.Bold)
                                    }
                                    Slider(
                                        value = manualIso.toFloat().coerceIn(manualIsoMin.toFloat(), manualIsoMax.toFloat()),
                                        onValueChange = { onManualIsoChange(it.toInt().coerceIn(manualIsoMin, manualIsoMax)) },
                                        valueRange = manualIsoMin.toFloat()..manualIsoMax.coerceAtLeast(manualIsoMin + 1).toFloat()
                                    )
                                    val minShutterNs = manualShutterMinNs.coerceAtLeast(1L)
                                    val maxShutterNs = manualShutterMaxNs.coerceAtLeast(minShutterNs)
                                    val safeShutterNs = manualShutterNs.coerceIn(minShutterNs, maxShutterNs)
                                    val shutterProgress = (
                                        kotlin.math.ln(safeShutterNs.toDouble() / minShutterNs) /
                                            kotlin.math.ln(maxShutterNs.toDouble() / minShutterNs)
                                        ).toFloat().coerceIn(0f, 1f)
                                    val shutterLabel = if (safeShutterNs >= 1_000_000_000L) {
                                        "${"%.1f".format(safeShutterNs / 1_000_000_000.0)}초"
                                    } else {
                                        "1/${(1_000_000_000.0 / safeShutterNs).toInt()}"
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("셔터스피드", color = TextMain, modifier = Modifier.weight(1f))
                                        Text(shutterLabel, color = Accent, fontWeight = FontWeight.Bold)
                                    }
                                    Slider(
                                        value = shutterProgress,
                                        onValueChange = { progress ->
                                            val ns = kotlin.math.exp(
                                                kotlin.math.ln(minShutterNs.toDouble()) +
                                                    progress * kotlin.math.ln(maxShutterNs.toDouble() / minShutterNs)
                                            ).toLong().coerceIn(minShutterNs, maxShutterNs)
                                            onManualShutterChange(ns)
                                        },
                                        valueRange = 0f..1f
                                    )
                                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                        Text(if (minShutterNs >= 1_000_000_000L) "${"%.1f".format(minShutterNs / 1_000_000_000.0)}초" else "1/${(1_000_000_000.0 / minShutterNs).toInt()}", color = Muted, style = MaterialTheme.typography.labelSmall)
                                        Text(if (maxShutterNs >= 1_000_000_000L) "${"%.1f".format(maxShutterNs / 1_000_000_000.0)}초" else "1/${(1_000_000_000.0 / maxShutterNs).toInt()}", color = Muted, style = MaterialTheme.typography.labelSmall)
                                    }
                                    Text("ISO와 셔터스피드는 조절하는 즉시 실시간 반영됩니다.", color = Accent, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        if (exposureHistogram.isNotEmpty()) {
                            Column(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(PanelRaised).padding(11.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Text("실시간 노출 히스토그램", color = TextMain, fontWeight = FontWeight.SemiBold)
                                Canvas(modifier = Modifier.fillMaxWidth().height(64.dp)) {
                                    val maxBin = exposureHistogram.maxOrNull()?.coerceAtLeast(1f) ?: 1f
                                    val gap = 2.dp.toPx()
                                    val barWidth = ((size.width - gap * (exposureHistogram.size - 1)) / exposureHistogram.size).coerceAtLeast(1f)
                                    exposureHistogram.forEachIndexed { index, value ->
                                        val height = size.height * (value / maxBin).coerceIn(0f, 1f)
                                        drawRect(
                                            color = if (index <= 2 || index >= 13) Warning.copy(alpha = 0.9f) else Accent.copy(alpha = 0.85f),
                                            topLeft = Offset(index * (barWidth + gap), size.height - height),
                                            size = androidx.compose.ui.geometry.Size(barWidth, height)
                                        )
                                    }
                                }
                                Text(exposureWarning, color = if (exposureWarning.startsWith("주의")) Warning else Muted, style = MaterialTheme.typography.labelSmall)
                                Text("미리보기 밝기 샘플 기반 참고값 · 최종 사진의 RAW 노출 측정값은 아닙니다.", color = Muted, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        if (manualFocusSupported) {
                            Column(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(PanelRaised).padding(11.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("수동 초점", color = TextMain, fontWeight = FontWeight.SemiBold)
                                        Text(if (manualFocusEnabled) "렌즈 초점 위치 직접 제어" else "자동 초점 사용 중", color = Muted, style = MaterialTheme.typography.labelSmall)
                                    }
                                    Button(
                                        onClick = { onManualFocusToggle(!manualFocusEnabled) },
                                        colors = ButtonDefaults.buttonColors(containerColor = if (manualFocusEnabled) Accent else Panel, contentColor = if (manualFocusEnabled) Color(0xFF10170B) else TextMain),
                                        shape = CircleShape
                                    ) { Text(if (manualFocusEnabled) "자동 AF" else "수동 MF") }
                                }
                                if (manualFocusEnabled) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("초점 거리", color = TextMain, modifier = Modifier.weight(1f))
                                        Text(if (manualFocusDistance <= 0.001f) "∞" else "${"%.2f".format(manualFocusDistance)} D", color = Accent, fontWeight = FontWeight.Bold)
                                    }
                                    Slider(
                                        value = manualFocusDistance.coerceIn(0f, minimumFocusDistance),
                                        onValueChange = onManualFocusDistanceChange,
                                        valueRange = 0f..minimumFocusDistance
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Button(onClick = { onManualFocusDistanceChange(0f) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Panel, contentColor = TextMain)) { Text("무한대") }
                                        Button(onClick = onApplyManualFocus, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color(0xFF10170B))) { Text("초점 적용") }
                                    }
                                    Text("값이 클수록 가까운 피사체에 초점을 맞춥니다.", color = Muted, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        if (whiteBalancePresets.isNotEmpty()) {
                            Column(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(PanelRaised).padding(11.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("화이트밸런스", color = TextMain, fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.weight(1f))
                                    Text(selectedWhiteBalancePreset.label, color = Accent, style = MaterialTheme.typography.labelSmall)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    whiteBalancePresets.forEach { preset ->
                                        val selected = selectedWhiteBalancePreset == preset
                                        Button(
                                            onClick = { onWhiteBalancePresetChange(preset) },
                                            modifier = Modifier.height(32.dp),
                                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 11.dp, vertical = 0.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (selected) Accent else Panel,
                                                contentColor = if (selected) Color(0xFF10170B) else TextMain
                                            ),
                                            shape = CircleShape
                                        ) { Text(preset.label, style = MaterialTheme.typography.labelSmall) }
                                    }
                                }
                                Text("현재 렌즈가 지원한다고 보고한 프리셋만 표시합니다.", color = Muted, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("플래시", color = TextMain, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(if (torchEnabled) "켜짐" else "꺼짐", color = Muted, style = MaterialTheme.typography.labelSmall)
                            }
                            Button(
                                onClick = { onTorchToggle(!torchEnabled) },
                                enabled = cameraCapabilitySummary.contains("플래시 있음"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (torchEnabled) Accent else PanelRaised,
                                    contentColor = if (torchEnabled) Color(0xFF10170B) else TextMain
                                ),
                                shape = CircleShape
                            ) { Text(if (torchEnabled) "켜짐" else "끔") }
                        }

                    }

                    }

                    if (activeCategory == "업데이트") {
                        updateContent()
                    }

                    if (activeCategory == "사진 결과") {
                    if (cameraCapabilitySummary.isNotBlank()) {
                        InfoCard("기기 카메라 정보", cameraCapabilitySummary)
                    }
                    if (photoQualitySummary.isNotBlank()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel).padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Text("촬영 결과 분석", color = TextMain, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(photoQualitySummary, color = Accent, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                            photoQualityLines.forEach { Text("· $it", color = Muted, style = MaterialTheme.typography.bodySmall) }
                            Text("디테일 점수는 초점 정확도를 직접 측정한 값이 아닌 참고 지표입니다.", color = Muted, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    }
                    Text("사진과 AI 분석은 기본적으로 기기 안에서 처리됩니다.", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    listOf("4:3", "3:4", "1:1", "9:16").forEach { ratio ->
                        val selected = captureAspectRatio == ratio
                        Button(
                            onClick = { onCaptureAspectRatioChange(ratio) },
                            modifier = Modifier.weight(1f).height(34.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 2.dp, vertical = 0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selected) PanelRaised else Panel,
                                contentColor = if (selected) Accent else Muted
                            ),
                            shape = CircleShape
                        ) { Text(ratio, style = MaterialTheme.typography.labelSmall) }
                    }
                    Spacer(Modifier.size(5.dp))
                    Button(
                        onClick = onCaptureClick,
                        modifier = Modifier.size(64.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color(0xFF10170B)),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                    ) {
                        Box(Modifier.size(48.dp).border(3.dp, Color(0xFF10170B), CircleShape).padding(5.dp).background(Color(0xFF10170B), CircleShape))
                    }
                }
                Text(captureStatus, modifier = Modifier.fillMaxWidth(), color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}


@Composable
private fun AiCompositionOverlay(
    modifier: Modifier,
    centerX: Double,
    centerY: Double,
    areaRatio: Double,
    targetCenterX: Double,
    targetCenterY: Double,
    subjectLeft: Double,
    subjectTop: Double,
    subjectRight: Double,
    subjectBottom: Double,
    captureAspectRatio: String,
    shootingIntent: ShootingIntent
) {
    val hasDetectedSubject = areaRatio > 0.001
    val parts = captureAspectRatio.split(":").mapNotNull { it.toFloatOrNull() }
    val frameRatio = if (parts.size == 2 && parts.all { it > 0f }) parts[0] / parts[1] else 3f / 4f
    Canvas(modifier = modifier) {
        val frameWidth = if (size.height * frameRatio <= size.width) size.height * frameRatio else size.width
        val frameHeight = frameWidth / frameRatio
        val originX = (size.width - frameWidth) / 2f
        val originY = (size.height - frameHeight) / 2f
        val cx = originX + centerX.toFloat().coerceIn(0.05f, 0.95f) * frameWidth
        val cy = originY + centerY.toFloat().coerceIn(0.05f, 0.95f) * frameHeight
        val normalizedLeft = subjectLeft.toFloat().coerceIn(0f, 1f)
        val normalizedTop = subjectTop.toFloat().coerceIn(0f, 1f)
        val normalizedRight = subjectRight.toFloat().coerceIn(normalizedLeft + 0.01f, 1f)
        val normalizedBottom = subjectBottom.toFloat().coerceIn(normalizedTop + 0.01f, 1f)
        val boxW = if (hasDetectedSubject) {
            ((normalizedRight - normalizedLeft) * frameWidth).coerceIn(18.dp.toPx(), frameWidth * 0.96f)
        } else {
            (frameWidth * 0.30f).coerceIn(42.dp.toPx(), frameWidth * 0.72f)
        }
        val boxH = if (hasDetectedSubject) {
            ((normalizedBottom - normalizedTop) * frameHeight).coerceIn(18.dp.toPx(), frameHeight * 0.96f)
        } else {
            (frameHeight * 0.24f).coerceIn(48.dp.toPx(), frameHeight * 0.58f)
        }
        val left = (originX + normalizedLeft * frameWidth)
            .coerceIn(originX + 2.dp.toPx(), (originX + frameWidth - boxW - 2.dp.toPx()).coerceAtLeast(originX + 2.dp.toPx()))
        val top = (originY + normalizedTop * frameHeight)
            .coerceIn(originY + 2.dp.toPx(), (originY + frameHeight - boxH - 2.dp.toPx()).coerceAtLeast(originY + 2.dp.toPx()))
        val stroke = 2.dp.toPx()
        val corner = 14.dp.toPx()
        val guideColor = Color(0xFFB7F36B)
        if (hasDetectedSubject) {
            drawRoundRect(
                color = guideColor.copy(alpha = 0.16f),
                topLeft = Offset(left, top),
                size = androidx.compose.ui.geometry.Size(boxW, boxH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke)
            )
            val tick = 13.dp.toPx()
            listOf(
                Offset(left, top) to Offset(left + tick, top),
                Offset(left, top) to Offset(left, top + tick),
                Offset(left + boxW - tick, top) to Offset(left + boxW, top),
                Offset(left + boxW, top) to Offset(left + boxW, top + tick),
                Offset(left, top + boxH - tick) to Offset(left, top + boxH),
                Offset(left, top + boxH) to Offset(left + tick, top + boxH),
                Offset(left + boxW - tick, top + boxH) to Offset(left + boxW, top + boxH),
                Offset(left + boxW, top + boxH - tick) to Offset(left + boxW, top + boxH)
            ).forEach { (from, to) ->
                drawLine(guideColor, from, to, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
            }
        }
        // The recommendation is a separate, scene-sized destination. Its geometry never
        // inherits the live detector box, so object-box breathing cannot resize or shake it.
        val targetSize = when (shootingIntent) {
            ShootingIntent.PORTRAIT -> 0.28f to 0.34f
            ShootingIntent.FOOD -> 0.34f to 0.27f
            ShootingIntent.LANDSCAPE -> 0.34f to 0.23f
            ShootingIntent.ARCHITECTURE -> 0.28f to 0.38f
        }
        val targetBoxW = (frameWidth * targetSize.first).coerceIn(42.dp.toPx(), frameWidth * 0.72f)
        val targetBoxH = (frameHeight * targetSize.second).coerceIn(48.dp.toPx(), frameHeight * 0.72f)
        val targetX = originX + targetCenterX.toFloat().coerceIn(0.18f, 0.82f) * frameWidth
        val targetY = originY + targetCenterY.toFloat().coerceIn(0.18f, 0.82f) * frameHeight
        val targetLeft = (targetX - targetBoxW * 0.5f).coerceIn(originX + 4.dp.toPx(), (originX + frameWidth - targetBoxW - 4.dp.toPx()).coerceAtLeast(originX + 4.dp.toPx()))
        val targetTop = (targetY - targetBoxH * 0.5f).coerceIn(originY + 4.dp.toPx(), (originY + frameHeight - targetBoxH - 4.dp.toPx()).coerceAtLeast(originY + 4.dp.toPx()))
        drawRoundRect(
            color = guideColor.copy(alpha = 0.95f),
            topLeft = Offset(targetLeft, targetTop),
            size = androidx.compose.ui.geometry.Size(targetBoxW, targetBoxH),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner),
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = 1.6.dp.toPx(),
                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx()))
            )
        )
        drawCircle(guideColor.copy(alpha = 0.85f), radius = 3.dp.toPx(), center = Offset(targetX, targetY))
    }
}

@Composable
private fun InfoCard(title: String, content: String) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Text(title, color = TextMain, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(content, color = Muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun CompositionGrid(modifier: Modifier = Modifier, mode: String) {
    if (mode == "끄기") return
    Canvas(modifier = modifier) {
        val lineColor = Color.White.copy(alpha = 0.42f)
        val stroke = 1.dp.toPx()
        if (mode == "중앙") {
            drawLine(lineColor, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), stroke, cap = StrokeCap.Round)
            drawLine(lineColor, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), stroke, cap = StrokeCap.Round)
        } else {
            for (i in 1..2) {
                val x = size.width * i / 3f
                val y = size.height * i / 3f
                drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), stroke, cap = StrokeCap.Round)
                drawLine(lineColor, Offset(0f, y), Offset(size.width, y), stroke, cap = StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun PreviewPlaceholder() {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("카메라 미리보기", color = Color.White, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text("카메라 연결을 기다리고 있습니다.", color = Muted)
    }
}
