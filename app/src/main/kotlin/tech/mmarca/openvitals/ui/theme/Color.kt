package tech.mmarca.openvitals.ui.theme

import androidx.compose.ui.graphics.Color

// Primary brand: the deep green-blue of sheltered water. Lantern amber is the rare counterpoint.
val HarbourDeep = Color(0xFF00594F)
val HarbourLight = Color(0xFF7FD6C6)
val LanternDeep = Color(0xFF805300)
val LanternLight = Color(0xFFF2BE6E)

/**
 * Metric accent colours, contrast-audited: every one clears WCAG 3:1
 * on the page ground and on a card, light and dark, worst case 3.13. Never
 * brighten one without re-measuring. Data only, never interactive chrome.
 */
val StepsColor = Color(0xFF3C955F)
val DistanceColor = Color(0xFF3B7DD8)
val SleepColor = Color(0xFF6C5CD6)
val HeartColor = Color(0xFFD2497B)
val VitalsColor = Color(0xFFC4453E)
val WeightColor = Color(0xFFB77425)
val CaloriesColor = Color(0xFFDD5F3E)
val HydrationColor = Color(0xFF2A8DBB)
val NutritionColor = Color(0xFF549245)
val WorkoutColor = Color(0xFF249090)
val BodyFatColor = Color(0xFF8A6A55)
val FloorsColor = Color(0xFF9F8018)
val ActiveCaloriesColor = Color(0xFFD9642F)
val ElevationColor = Color(0xFF6E9440)
val WheelchairPushesColor = Color(0xFF2E8C7F)
val MindfulnessColor = Color(0xFF8A6E9C)
val CycleColor = Color(0xFFBE5C85)

// Cycle phases reuse audited accents, so they clear 3:1 on both surfaces. Menstrual is CycleColor.
val FollicularPhaseColor = StepsColor
val OvulatoryPhaseColor = FloorsColor
val LutealPhaseColor = SleepColor

/** Medical records borrow the distance blue: a calm, clinical accent with its contrast already checked. */
val MedicalRecordsColor = DistanceColor

// The page ground and the cards on it
val GroundLight = Color(0xFFEEF4F3)
val CardLight = Color(0xFFFFFFFF)
val GroundDark = Color(0xFF0F1716)
val CardDark = Color(0xFF1A2423)

// Activity recording outdoor (sunlight) readability
val RecordingOutdoorAccent = Color(0xFFFFB300)
val RecordingOutdoorLightAccent = Color(0xFFE65100)
val RecordingOutdoorAccentMuted = Color(0xFFFF8F00)
val RecordingOutdoorBackground = Color(0xFF000000)
val RecordingOutdoorSurface = Color(0xFF121212)
