package org.eyephone.core.tracker

/**
 * Metadata describing typical physical size and risk weighting for a detected class.
 */
data class HazardSpec(
    val label: String,
    val typicalHeightMeters: Float,
    val baseRiskWeight: Float = 1.0f,
    val isHeadHeightHazard: Boolean = false,
    val isDropOffHazard: Boolean = false,
)

/**
 * Catalog covering both Milestone 1 COCO-80 classes and Milestone 2 BVI hazard classes.
 */
object HazardCatalog {
    private val defaultSpec = HazardSpec(
        label = "obstacle",
        typicalHeightMeters = 0.90f,
        baseRiskWeight = 1.0f,
    )

    private val specs: Map<String, HazardSpec> = listOf(
        // Milestone 2 priority blind-safety hazards
        HazardSpec("stairs_down", typicalHeightMeters = 1.20f, baseRiskWeight = 1.8f, isDropOffHazard = true),
        HazardSpec("stairs_up", typicalHeightMeters = 1.20f, baseRiskWeight = 1.5f),
        HazardSpec("curb", typicalHeightMeters = 0.20f, baseRiskWeight = 1.6f, isDropOffHazard = true),
        HazardSpec("pothole", typicalHeightMeters = 0.25f, baseRiskWeight = 1.6f, isDropOffHazard = true),
        HazardSpec("open_manhole", typicalHeightMeters = 0.30f, baseRiskWeight = 2.0f, isDropOffHazard = true),
        HazardSpec("overhanging_branch", typicalHeightMeters = 0.70f, baseRiskWeight = 1.7f, isHeadHeightHazard = true),
        HazardSpec("low_sign", typicalHeightMeters = 0.60f, baseRiskWeight = 1.6f, isHeadHeightHazard = true),
        HazardSpec("glass_door", typicalHeightMeters = 2.05f, baseRiskWeight = 1.6f),
        HazardSpec("bollard", typicalHeightMeters = 0.90f, baseRiskWeight = 1.4f),
        HazardSpec("wet_floor_sign", typicalHeightMeters = 0.65f, baseRiskWeight = 1.3f),

        // COCO-80 urban & indoor obstacles
        HazardSpec("person", typicalHeightMeters = 1.68f, baseRiskWeight = 1.3f),
        HazardSpec("bicycle", typicalHeightMeters = 1.05f, baseRiskWeight = 1.5f),
        HazardSpec("car", typicalHeightMeters = 1.50f, baseRiskWeight = 1.8f),
        HazardSpec("motorcycle", typicalHeightMeters = 1.15f, baseRiskWeight = 1.7f),
        HazardSpec("bus", typicalHeightMeters = 3.00f, baseRiskWeight = 1.8f),
        HazardSpec("train", typicalHeightMeters = 3.60f, baseRiskWeight = 2.0f),
        HazardSpec("truck", typicalHeightMeters = 2.70f, baseRiskWeight = 1.8f),
        HazardSpec("traffic light", typicalHeightMeters = 0.75f, baseRiskWeight = 1.0f),
        HazardSpec("fire hydrant", typicalHeightMeters = 0.75f, baseRiskWeight = 1.4f),
        HazardSpec("stop sign", typicalHeightMeters = 0.75f, baseRiskWeight = 1.1f, isHeadHeightHazard = true),
        HazardSpec("parking meter", typicalHeightMeters = 1.25f, baseRiskWeight = 1.3f),
        HazardSpec("bench", typicalHeightMeters = 0.80f, baseRiskWeight = 1.3f),
        HazardSpec("dog", typicalHeightMeters = 0.55f, baseRiskWeight = 1.2f),
        HazardSpec("chair", typicalHeightMeters = 0.85f, baseRiskWeight = 1.2f),
        HazardSpec("couch", typicalHeightMeters = 0.85f, baseRiskWeight = 1.2f),
        HazardSpec("potted plant", typicalHeightMeters = 0.80f, baseRiskWeight = 1.1f),
        HazardSpec("dining table", typicalHeightMeters = 0.75f, baseRiskWeight = 1.2f),
        HazardSpec("suitcase", typicalHeightMeters = 0.65f, baseRiskWeight = 1.2f),
        HazardSpec("backpack", typicalHeightMeters = 0.50f, baseRiskWeight = 1.0f),
        HazardSpec("umbrella", typicalHeightMeters = 0.95f, baseRiskWeight = 1.1f, isHeadHeightHazard = true),
        HazardSpec("refrigerator", typicalHeightMeters = 1.75f, baseRiskWeight = 1.1f),
        HazardSpec("bed", typicalHeightMeters = 0.65f, baseRiskWeight = 1.1f),
        HazardSpec("toilet", typicalHeightMeters = 0.75f, baseRiskWeight = 1.1f),
    ).associateBy { it.label }

    /** Looks up a normalized hazard spec by [label], falling back to a generic obstacle spec. */
    fun lookup(label: String): HazardSpec {
        val key = label.trim().lowercase()
        return specs[key] ?: defaultSpec.copy(label = key.ifEmpty { "obstacle" })
    }
}
