package com.luma.camera.analysis

import kotlin.math.exp
import kotlin.math.sqrt

data class DetectedSubjectInput(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
    val label: String? = null,
    val confidence: Double = 0.0
)

data class SubjectCompositionResult(
    val centerX: Double,
    val centerY: Double,
    val areaRatio: Double,
    val aspectRatio: Double = 1.0,
    val label: String?,
    val guidance: String,
    val edgeClearanceRatio: Double = 0.0,
    val secondarySubjectCount: Int = 0,
    val overlapWarning: Boolean = false,
    val left: Double = 0.0,
    val top: Double = 0.0,
    val right: Double = 1.0,
    val bottom: Double = 1.0,
    val detectionConfidence: Double = 0.0,
    val subjectReliability: Double = 0.0,
    val isGroupedComposition: Boolean = false,
    val backgroundDistractionCount: Int = 0,
    val backgroundDistractionWarning: Boolean = false,
    val recognitionUncertain: Boolean = false,
    val compositionScore: Int = 0,
    val compositionGrade: String = "분석 중",
    val aestheticGuidance: String = "",
    val selectedSubject: DetectedSubjectInput? = null
)

/**
 * Selects a likely foreground subject from ML Kit detections.
 * Semantic relevance, plausible subject size, continuity and confidence are combined
 * so broad background regions are less likely to steal the guide. Group bounds are
 * returned when nearby subjects form one coherent composition.
 */
object SubjectCompositionAnalyzer {
    private const val MIN_CONFIDENCE = 0.20
    private const val GROUP_DISTANCE = 0.34

    /** Maps a detector box into the centered crop used by the selected capture ratio. */
    fun mapToAspectCrop(
        subject: DetectedSubjectInput,
        sourceAspectRatio: Double,
        targetAspectRatio: Double
    ): DetectedSubjectInput {
        if (!sourceAspectRatio.isFinite() || sourceAspectRatio <= 0.0 ||
            !targetAspectRatio.isFinite() || targetAspectRatio <= 0.0
        ) return subject

        return if (sourceAspectRatio > targetAspectRatio) {
            val visibleWidth = (targetAspectRatio / sourceAspectRatio).coerceIn(0.01, 1.0)
            val cropLeft = (1.0 - visibleWidth) / 2.0
            subject.copy(
                left = ((subject.left - cropLeft) / visibleWidth).coerceIn(0.0, 1.0),
                right = ((subject.right - cropLeft) / visibleWidth).coerceIn(0.0, 1.0)
            )
        } else if (sourceAspectRatio < targetAspectRatio) {
            val visibleHeight = (sourceAspectRatio / targetAspectRatio).coerceIn(0.01, 1.0)
            val cropTop = (1.0 - visibleHeight) / 2.0
            subject.copy(
                top = ((subject.top - cropTop) / visibleHeight).coerceIn(0.0, 1.0),
                bottom = ((subject.bottom - cropTop) / visibleHeight).coerceIn(0.0, 1.0)
            )
        } else subject
    }

    /** Reverses the centered capture-ratio crop for sampling the original camera frame. */
    fun unmapFromAspectCrop(
        subject: DetectedSubjectInput,
        sourceAspectRatio: Double,
        targetAspectRatio: Double
    ): DetectedSubjectInput {
        if (!sourceAspectRatio.isFinite() || sourceAspectRatio <= 0.0 ||
            !targetAspectRatio.isFinite() || targetAspectRatio <= 0.0
        ) return subject

        return if (sourceAspectRatio > targetAspectRatio) {
            val visibleWidth = (targetAspectRatio / sourceAspectRatio).coerceIn(0.01, 1.0)
            val cropLeft = (1.0 - visibleWidth) / 2.0
            subject.copy(
                left = (cropLeft + subject.left * visibleWidth).coerceIn(0.0, 1.0),
                right = (cropLeft + subject.right * visibleWidth).coerceIn(0.0, 1.0)
            )
        } else if (sourceAspectRatio < targetAspectRatio) {
            val visibleHeight = (sourceAspectRatio / targetAspectRatio).coerceIn(0.01, 1.0)
            val cropTop = (1.0 - visibleHeight) / 2.0
            subject.copy(
                top = (cropTop + subject.top * visibleHeight).coerceIn(0.0, 1.0),
                bottom = (cropTop + subject.bottom * visibleHeight).coerceIn(0.0, 1.0)
            )
        } else subject
    }

    private data class Candidate(
        val subject: DetectedSubjectInput,
        val centerX: Double,
        val centerY: Double,
        val area: Double,
        val width: Double,
        val height: Double,
        val confidence: Double
    )

    fun analyze(
        subjects: List<DetectedSubjectInput>,
        previousCenterX: Double? = null,
        previousCenterY: Double? = null,
        previousLabel: String? = null,
        intent: ShootingIntent? = null
    ): SubjectCompositionResult? {
        val valid = subjects.mapNotNull { raw ->
            val left = raw.left.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: return@mapNotNull null
            val top = raw.top.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: return@mapNotNull null
            val right = raw.right.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: return@mapNotNull null
            val bottom = raw.bottom.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: return@mapNotNull null
            val width = right - left
            val height = bottom - top
            if (width <= 0.015 || height <= 0.015) return@mapNotNull null
            val confidence = raw.confidence.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
            if (confidence < MIN_CONFIDENCE) return@mapNotNull null
            val subject = raw.copy(
                left = left, top = top, right = right, bottom = bottom,
                label = raw.label?.trim()?.takeIf { it.isNotEmpty() },
                confidence = confidence
            )
            Candidate(subject, (left + right) / 2.0, (top + bottom) / 2.0,
                (width * height).coerceIn(0.0, 1.0), width, height, confidence)
        }
        if (valid.isEmpty()) return null

        val px = previousCenterX?.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0)
        val py = previousCenterY?.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0)
        val priorLabel = previousLabel?.trim()?.takeIf { it.isNotEmpty() }

        fun candidateScore(candidate: Candidate): Double {
            val sizeScore = sqrt(candidate.area)
            val confidenceScore = 0.55 + candidate.confidence * 0.45
            val centrality = 1.0 - (kotlin.math.hypot(candidate.centerX - 0.5, candidate.centerY - 0.5) / 0.707)
                .coerceIn(0.0, 1.0) * 0.16
            val areaPenalty = when {
                candidate.area > 0.68 -> 0.16
                candidate.area > 0.48 -> 0.48
                candidate.area < 0.008 -> 0.42
                candidate.area < 0.025 -> 0.72
                else -> 1.0
            }
            val distance = if (px == null || py == null) 0.0
                else kotlin.math.hypot(candidate.centerX - px, candidate.centerY - py)
            // Continuity is deliberately stronger than a simple nearest-box bonus:
            // a larger background detection must not steal the guide on one noisy frame.
            val continuity = if (px == null || py == null) 1.0
                else 0.12 + 0.88 * exp(-distance * 8.0)
            val labelAffinity = when {
                priorLabel == null || candidate.subject.label == null -> 1.0
                candidate.subject.label.equals(priorLabel, ignoreCase = true) -> 1.55
                labelsShareSceneFamily(candidate.subject.label, priorLabel, intent) -> 1.30
                else -> 0.58
            }
            return sizeScore * confidenceScore * centrality * areaPenalty *
                continuity * labelAffinity * semanticRelevance(candidate.subject.label, intent) *
                framingShapePrior(candidate, intent)
        }

        val ranked = valid.map { it to candidateScore(it) }
        val best = ranked.maxByOrNull { it.second } ?: return null
        // Hysteresis: retain a nearby, reasonably reliable incumbent unless a challenger
        // is substantially better. This prevents one-frame target flips between a subject
        // and a larger wall/table/sky detection while still allowing a real reframing.
        val incumbent = if (px != null && py != null) {
            ranked.filter { (candidate, _) ->
                kotlin.math.hypot(candidate.centerX - px, candidate.centerY - py) <= 0.22 &&
                    (priorLabel == null || candidate.subject.label == null ||
                        candidate.subject.label.equals(priorLabel, ignoreCase = true) ||
                        labelsShareSceneFamily(candidate.subject.label, priorLabel, intent))
            }.maxByOrNull { it.second }
        } else null
        val chosen = if (incumbent != null && incumbent.first !== best.first &&
            incumbent.first.confidence >= 0.45 && best.second < incumbent.second * 1.55
        ) incumbent.first else best.first

        // Nearby detections form one composition only when both spatially coherent
        // and semantically compatible with the active scene. A lamp near a coffee cup,
        // for example, is background context rather than a second food subject.
        val groupMembers = valid.filter { candidate ->
            candidate === chosen || kotlin.math.hypot(
                candidate.centerX - chosen.centerX,
                candidate.centerY - chosen.centerY
            ) <= GROUP_DISTANCE
        }.filter { candidate ->
            candidate === chosen || (
                candidate.confidence >= 0.45 &&
                    candidate.area <= 0.55 &&
                    (
                        semanticRelevance(candidate.subject.label, intent) >=
                            (if (intent == ShootingIntent.FOOD) 1.30 else 1.20) ||
                            (intent == ShootingIntent.FOOD && isFoodAccessory(candidate.subject.label))
                    )
                )
        }
        val groupLeft = groupMembers.minOf { it.subject.left }
        val groupTop = groupMembers.minOf { it.subject.top }
        val groupRight = groupMembers.maxOf { it.subject.right }
        val groupBottom = groupMembers.maxOf { it.subject.bottom }
        val groupWidth = (groupRight - groupLeft).coerceAtLeast(0.0)
        val groupHeight = (groupBottom - groupTop).coerceAtLeast(0.0)
        val groupArea = (groupWidth * groupHeight).coerceIn(0.0, 1.0)
        val groupCenterX = (groupLeft + groupRight) / 2.0
        val groupCenterY = (groupTop + groupBottom) / 2.0
        val secondary = groupMembers.filter { it !== chosen }
        val overlapWarning = secondary.any { intersectionOverUnion(chosen, it) >= 0.10 }
        // A small, ungrouped detection that nearly touches the main subject can create a
        // distracting tangent (for example, a wall edge appearing to grow from a cup).
        // This is a 2D bounding-box cue only; it does not claim depth or segmentation.
        val backgroundDistractors = valid.filter { candidate ->
            candidate !== chosen && candidate !in groupMembers && candidate.confidence >= 0.45 && candidate.area <= 0.55 &&
                isEdgeTangent(chosen, candidate)
        }
        val edgeClearance = minOf(groupLeft, 1.0 - groupRight, groupTop, 1.0 - groupBottom)
            .coerceAtLeast(0.0)

        val position = when {
            groupLeft < 0.035 -> "왼쪽 가장자리 여백이 부족해요 · 피사체를 화면 안쪽으로 옮겨 잘림을 방지하세요."
            groupRight > 0.965 -> "오른쪽 가장자리 여백이 부족해요 · 피사체를 화면 안쪽으로 옮겨 잘림을 방지하세요."
            groupTop < 0.035 -> "위쪽 가장자리 여백이 부족해요 · 머리나 윗부분이 잘리지 않도록 여백을 확보하세요."
            groupBottom > 0.965 -> "아래쪽 가장자리 여백이 부족해요 · 하단이 잘리지 않도록 프레임을 조정하세요."
            edgeClearance < 0.035 -> "피사체가 프레임 가장자리에 너무 가까워요 · 잘림을 막을 여백을 확보하세요."
            groupCenterX in 0.42..0.58 -> "피사체가 중앙에 있어요 · 좌우 삼분할 구도와 비교해 보세요."
            else -> "피사체가 삼분할 영역에 가까워요 · 시선이나 진행 방향 쪽 여백을 남겨보세요."
        }
        // Framing tolerance depends on the photographic intent: a landscape subject
        // can intentionally occupy less frame area than a portrait or a food detail.
        // These are relative 2D framing cues, not estimates of physical distance.
        val (smallFrameLimit, tightFrameLimit) = when (intent) {
            ShootingIntent.PORTRAIT -> 0.055 to 0.48
            ShootingIntent.FOOD -> 0.045 to 0.42
            ShootingIntent.LANDSCAPE -> 0.018 to 0.62
            ShootingIntent.ARCHITECTURE -> 0.025 to 0.62
            null -> 0.025 to 0.55
        }
        val scale = when {
            groupArea < smallFrameLimit ->
                "주 피사체가 프레임에서 작게 보여요 · 안전한 위치에서 한두 걸음 가까이 가거나 배율을 조금 높여보세요."
            groupArea > tightFrameLimit ->
                "주 피사체가 프레임을 너무 많이 차지해요 · 한두 걸음 뒤로 이동하거나 배율을 낮춰 주변 여백을 확보하세요."
            else ->
                "피사체 크기가 장면에 잘 맞아요 · 주변 배경과 가장자리 여백을 다듬어보세요."
        }
        val vertical = when {
            groupCenterY < 0.18 -> "위쪽 여백이 부족할 수 있어요."
            groupCenterY > 0.82 -> "아래쪽 여백이 부족할 수 있어요."
            else -> null
        }
        val relationships = mutableListOf<String>().apply {
            if (overlapWarning) {
                add("주 피사체와 보조 대상이 겹쳐요 · 카메라를 좌우로 조금 이동해 윤곽을 분리해 보세요.")
            } else if (secondary.isNotEmpty()) {
                val nearest = secondary.minByOrNull {
                    kotlin.math.hypot(it.centerX - chosen.centerX, it.centerY - chosen.centerY)
                }
                if (nearest != null) {
                    val dx = nearest.centerX - chosen.centerX
                    val dy = nearest.centerY - chosen.centerY
                    val horizontal = when {
                        dx > 0.06 -> "오른쪽"
                        dx < -0.06 -> "왼쪽"
                        else -> "중앙"
                    }
                    val vertical = when {
                        dy > 0.06 -> "아래쪽"
                        dy < -0.06 -> "위쪽"
                        else -> "높이"
                    }
                    add("보조 대상이 주 피사체의 " + vertical + " " + horizontal + "에 있어요 · 두 대상이 모두 읽히도록 간격과 여백을 정리하세요.")
                }
                add("주요 피사체 " + groupMembers.size + "개가 한 구도에 있어요 · 보조 대상이 프레임 끝에서 잘리지 않는지 확인하세요.")
            }
        }
        if (backgroundDistractors.isNotEmpty()) {
            val tangentGuidance = backgroundDistractors.mapNotNull { candidate ->
                edgeTangentSide(chosen, candidate)?.let { side ->
                    "배경 물체가 주 피사체의 " + side + " 윤곽에 붙어 보여요 · 프레이밍을 조금 바꿔 두 윤곽 사이에 여백을 만들어 보세요."
                }
            }.distinct()
            relationships.add(
                tangentGuidance.takeIf { it.isNotEmpty() }?.joinToString(" ")
                    ?: "주 피사체 가장자리에 배경 물체가 붙어 보일 수 있어요 · 프레이밍을 조금 바꿔 윤곽을 분리해 보세요."
            )
        }
        // Avoid issuing precise composition instructions from a weak detector result.
        // Keep the tracked box available, but ask for a steadier/larger view instead.
        val recognitionUncertain = chosen.confidence < 0.45
        val aesthetic = AestheticCompositionAdvisor.evaluate(
            intent = intent,
            centerX = groupCenterX,
            centerY = groupCenterY,
            areaRatio = groupArea,
            edgeClearanceRatio = edgeClearance,
            confidence = chosen.confidence,
            backgroundDistractionCount = backgroundDistractors.size,
            overlapWarning = overlapWarning,
            grouped = secondary.isNotEmpty(),
            frameMargins = CompositionFrameMargins(
                left = groupLeft,
                top = groupTop,
                right = 1.0 - groupRight,
                bottom = 1.0 - groupBottom
            )
        )
        val baseGuidance = if (recognitionUncertain) {
            "피사체 인식 신뢰도가 낮아요 · 카메라를 잠시 고정하고 대상을 더 크게 비춰 다시 분석해 보세요."
        } else {
            listOfNotNull(position, scale, vertical).plus(relationships).joinToString(" ")
        }
        val guidance = listOf(baseGuidance, aesthetic.guidance).filter { it.isNotBlank() }.distinct().joinToString(" ")
        val reliability = (
            chosen.confidence * 0.55 +
                semanticRelevance(chosen.subject.label, intent).coerceIn(0.5, 1.25) / 1.25 * 0.25 +
                (1.0 - if (chosen.area > 0.68) 0.8 else 0.0) * 0.20
            ).coerceIn(0.0, 1.0)

        return SubjectCompositionResult(
            centerX = groupCenterX,
            centerY = groupCenterY,
            areaRatio = groupArea,
            aspectRatio = if (groupHeight > 0.0) (groupWidth / groupHeight).coerceIn(0.2, 5.0) else 1.0,
            label = chosen.subject.label,
            guidance = guidance,
            edgeClearanceRatio = edgeClearance,
            secondarySubjectCount = secondary.size,
            overlapWarning = overlapWarning,
            left = groupLeft,
            top = groupTop,
            right = groupRight,
            bottom = groupBottom,
            detectionConfidence = chosen.confidence,
            subjectReliability = reliability,
            isGroupedComposition = secondary.isNotEmpty(),
            backgroundDistractionCount = backgroundDistractors.size,
            backgroundDistractionWarning = backgroundDistractors.isNotEmpty(),
            recognitionUncertain = recognitionUncertain,
            compositionScore = aesthetic.score,
            compositionGrade = aesthetic.grade,
            aestheticGuidance = aesthetic.guidance,
            selectedSubject = chosen.subject
        )
    }

    /**
     * A light scene-specific shape prior helps rank equally plausible detections.
     * It never overrides semantic relevance, confidence or temporal continuity.
     */
    private fun framingShapePrior(candidate: Candidate, intent: ShootingIntent?): Double {
        val aspect = candidate.width / candidate.height.coerceAtLeast(0.005)
        return when (intent) {
            ShootingIntent.PORTRAIT -> when {
                aspect in 0.28..1.25 -> 1.08
                aspect in 0.20..1.70 -> 0.96
                aspect > 2.40 -> 0.78
                else -> 0.88
            }
            ShootingIntent.FOOD -> when {
                aspect in 0.55..1.85 -> 1.06
                aspect > 3.0 || aspect < 0.22 -> 0.84
                else -> 0.96
            }
            ShootingIntent.LANDSCAPE -> when {
                aspect in 0.70..3.80 -> 1.07
                aspect < 0.30 -> 0.82
                else -> 0.94
            }
            ShootingIntent.ARCHITECTURE -> when {
                aspect in 0.35..2.40 -> 1.05
                else -> 0.94
            }
            null -> 1.0
        }
    }

    /**
     * ML Kit may alternate between closely related labels for the same visible object
     * (for example "Coffee cup" and "Beverage"). Treat labels with strong affinity to
     * the active scene as compatible for temporal tracking, without equating unrelated
     * background labels with the selected subject.
     */
    private fun isFoodAccessory(label: String?): Boolean {
        val normalized = label?.lowercase()?.trim()?.replace('_', ' ') ?: return false
        val words = normalized.split(" ").filter { it.isNotBlank() }.toSet()
        return words.any { it in setOf("spoon", "fork", "knife", "cutlery") }
    }

    private fun labelsShareSceneFamily(a: String?, b: String, intent: ShootingIntent?): Boolean {
        if (a.isNullOrBlank() || b.isBlank()) return false
        val affinityA = semanticRelevance(a, intent)
        val affinityB = semanticRelevance(b, intent)
        return affinityA >= 1.30 && affinityB >= 1.30
    }

    /**
     * Scene-aware semantic prior. ML Kit labels are generic, so this is deliberately
     * a ranking prior rather than a claim of deep semantic understanding. Geometry,
     * confidence and temporal continuity still contribute to the final score.
     */
    private fun semanticRelevance(label: String?, intent: ShootingIntent?): Double {
        val normalized = label?.lowercase()?.trim()?.replace('_', ' ') ?: return 1.0
        val words = normalized.split(" ").filter { it.isNotBlank() }.toSet()
        // ML Kit can return multi-word labels (for example "ice cream" or
        // "hot dog"). Match complete phrases as well as individual tokens.
        fun matches(vararg terms: String): Boolean {
            val padded = " $normalized "
            return terms.any { term ->
                if (' ' in term) padded.contains(" $term ") else term in words
            }
        }
        val background = matches(
            "wall", "floor", "ceiling", "table", "road", "sky", "building",
            "window", "door", "furniture", "room", "curtain", "cabinet",
            "counter", "shelf", "ground", "grass", "cloud"
        )
        val people = matches("person", "face", "people", "human", "man", "woman", "child")
        val foodHero = matches(
            "food", "dish", "coffee", "drink", "beverage", "cake", "pizza",
            "sandwich", "fruit", "meal", "dessert", "bread", "pastry", "sushi",
            "salad", "ice cream", "hot dog", "baked goods", "espresso", "latte",
            "cappuccino", "tea", "croissant", "donut", "cookie", "waffle",
            "pancake", "pasta", "noodle", "rice", "soup", "steak", "hamburger",
            "hotdog", "taco", "burrito", "french fries", "potato", "cheese",
            "egg", "meat", "seafood", "shrimp", "lobster", "crab", "fish",
            "chicken", "pork", "beef", "sausage", "dumpling", "ramen", "kebab",
            "curry", "toast", "chocolate", "candy", "juice", "smoothie", "milk"
        )
        val foodSupport = matches(
            "plate", "bowl", "cup", "bottle", "cutlery", "spoon", "fork",
            "tableware", "drinkware", "mug", "glass", "teapot", "wine glass"
        )
        val food = foodHero || foodSupport
        val landscapeHero = matches(
            "mountain", "tree", "plant", "forest", "lake", "water", "river",
            "sea", "ocean", "flower", "field", "waterfall", "coast", "coastline",
            "beach", "terrain", "rock", "rock formation", "cliff", "island",
            "desert", "valley", "hill", "meadow", "snow", "volcano", "glacier",
            "canyon", "bay", "pond", "stream", "grassland", "wetland", "reef",
            "dune", "cave", "sunset", "sunrise"
        )
        // Sky, clouds and horizon are useful environmental context, but broad
        // detections should not displace the actual landscape feature or join its
        // subject bounds as if they were a second foreground subject.
        val landscapeContext = matches("sky", "cloud", "clouds", "horizon", "sun", "sunlight")
        val landscape = landscapeHero || landscapeContext
        val architecture = matches(
            "building", "house", "bridge", "tower", "church", "architecture",
            "facade", "column", "arch", "staircase", "window", "door", "roof",
            "skyscraper", "monument", "landmark", "dome", "structure",
            "interior", "interior design", "balcony", "stair", "staircase",
            "railing", "pillar", "beam", "archway", "corridor", "hallway",
            "ceiling", "roof", "brick", "masonry", "statue", "fountain"
        )
        val portrait = people || matches("clothing", "hair", "eye")
        val sceneAffinity = when (intent) {
            ShootingIntent.FOOD -> when {
                foodHero -> 1.52
                foodSupport -> 1.22
                people -> 0.72
                background -> 0.42
                else -> 0.88
            }
            ShootingIntent.PORTRAIT -> when {
                portrait -> 1.48
                background -> 0.52
                food || landscape || architecture -> 0.72
                else -> 0.92
            }
            ShootingIntent.LANDSCAPE -> when {
                landscapeHero -> 1.48
                landscapeContext -> 0.78
                architecture -> 0.92
                people -> 0.68
                background -> 0.82
                else -> 0.94
            }
            ShootingIntent.ARCHITECTURE -> when {
                architecture -> 1.85
                // Natural scenery labels (especially broad sky regions) should not
                // outrank an actual facade just because their boxes are larger.
                landscape -> 0.35
                people -> 0.58
                background -> 0.42
                else -> 0.90
            }
            null -> when {
                background -> 0.48
                people || food || landscape || architecture -> 1.24
                else -> 1.0
            }
        }
        return sceneAffinity.coerceIn(0.35, 1.5)
    }

    private fun edgeTangentSide(a: Candidate, b: Candidate): String? {
        val horizontalOverlap = (minOf(a.subject.right, b.subject.right) - maxOf(a.subject.left, b.subject.left))
            .coerceAtLeast(0.0)
        val verticalOverlap = (minOf(a.subject.bottom, b.subject.bottom) - maxOf(a.subject.top, b.subject.top))
            .coerceAtLeast(0.0)
        val horizontalRatio = horizontalOverlap / minOf(a.width, b.width).coerceAtLeast(0.001)
        val verticalRatio = verticalOverlap / minOf(a.height, b.height).coerceAtLeast(0.001)
        val verticalGap = maxOf(0.0, maxOf(a.subject.top, b.subject.top) - minOf(a.subject.bottom, b.subject.bottom))
        val horizontalGap = maxOf(0.0, maxOf(a.subject.left, b.subject.left) - minOf(a.subject.right, b.subject.right))
        val verticalTangent = horizontalRatio >= 0.45 && verticalGap <= 0.045
        val horizontalTangent = verticalRatio >= 0.45 && horizontalGap <= 0.045
        return when {
            verticalTangent && horizontalTangent -> if (verticalGap <= horizontalGap) {
                if (b.centerY < a.centerY) "위쪽" else "아래쪽"
            } else {
                if (b.centerX < a.centerX) "왼쪽" else "오른쪽"
            }
            verticalTangent -> if (b.centerY < a.centerY) "위쪽" else "아래쪽"
            horizontalTangent -> if (b.centerX < a.centerX) "왼쪽" else "오른쪽"
            else -> null
        }
    }

    private fun isEdgeTangent(a: Candidate, b: Candidate): Boolean =
        edgeTangentSide(a, b) != null

    private fun intersectionOverUnion(a: Candidate, b: Candidate): Double {
        val left = maxOf(a.subject.left, b.subject.left)
        val top = maxOf(a.subject.top, b.subject.top)
        val right = minOf(a.subject.right, b.subject.right)
        val bottom = minOf(a.subject.bottom, b.subject.bottom)
        val intersection = (right - left).coerceAtLeast(0.0) * (bottom - top).coerceAtLeast(0.0)
        val union = a.area + b.area - intersection
        return if (union <= 0.0) 0.0 else intersection / union
    }
}
