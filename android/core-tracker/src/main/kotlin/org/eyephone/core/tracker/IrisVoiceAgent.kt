package org.eyephone.core.tracker

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Local user profile stored privately on-device for hands-free spoken access. */
data class UserProfile(
    val name: String = "",
    val mobilityAid: String = "White Cane",
    val bloodGroup: String = "",
    val emergencyContactName: String = "",
    val emergencyContactPhone: String = "",
    val homeAddress: String = "",
    val medicalNotes: String = "",
) {
    fun formatForSpeech(): String {
        val parts = ArrayList<String>(6)
        parts.add(
            if (name.isNotBlank()) "Your profile name is $name." else "Your profile name is not set yet.",
        )
        if (mobilityAid.isNotBlank()) parts.add("Mobility aid: $mobilityAid.")
        if (bloodGroup.isNotBlank()) parts.add("Blood group: $bloodGroup.")
        if (emergencyContactName.isNotBlank() || emergencyContactPhone.isNotBlank()) {
            val contact = listOf(emergencyContactName, emergencyContactPhone)
                .filter { it.isNotBlank() }
                .joinToString(", phone ")
            parts.add("Emergency contact: $contact.")
        } else {
            parts.add("No emergency contact saved yet.")
        }
        if (homeAddress.isNotBlank()) parts.add("Home address: $homeAddress.")
        if (medicalNotes.isNotBlank()) parts.add("Medical notes: $medicalNotes.")
        return parts.joinToString(" ")
    }

    fun formatEmergencyContactForSpeech(): String {
        return if (emergencyContactName.isBlank() && emergencyContactPhone.isBlank()) {
            "No emergency contact is saved in your profile yet."
        } else {
            val contact = listOf(emergencyContactName, emergencyContactPhone)
                .filter { it.isNotBlank() }
                .joinToString(", phone ")
            "Your emergency contact is $contact."
        }
    }

    fun formatBloodGroupForSpeech(): String {
        return if (bloodGroup.isBlank()) {
            "Your blood group is not saved yet. Say set my blood group to O positive."
        } else {
            "Your blood group is $bloodGroup."
        }
    }
}

/** Result of checking an offline speech transcript for the "Hey Iris" wake phrase. */
data class WakeWordMatch(
    val detected: Boolean,
    val trailingCommand: String = "",
)

/** Which list on screen a voice selection command targets. */
enum class ListTargetKind {
    AUTO,
    DESTINATION,
    ROUTE,
    PANEL,
}

/** Parsed offline voice command covering every Iris screen and supported action. */
sealed interface VoiceCommand {
    // Profile screen & data
    data object OpenProfile : VoiceCommand
    data object ReadProfile : VoiceCommand
    data object ReadEmergencyContact : VoiceCommand
    data object ReadBloodGroup : VoiceCommand
    data class UpdateName(val value: String) : VoiceCommand
    data class UpdateBloodGroup(val value: String) : VoiceCommand
    data class UpdateMobilityAid(val value: String) : VoiceCommand
    data class UpdateEmergencyContact(val value: String) : VoiceCommand
    data class UpdateHomeAddress(val value: String) : VoiceCommand

    // Screen navigation ("HOME", "ROUTES", "IRIS", "TOUCH", "SETTINGS")
    data class OpenScreen(val screen: String) : VoiceCommand
    data object ReadCurrentScreen : VoiceCommand

    // Iris Vision (live camera & obstacle reflex)
    data object StartReflex : VoiceCommand
    data object StopReflex : VoiceCommand
    data object ReadScene : VoiceCommand
    data class SetDebugHud(val visible: Boolean) : VoiceCommand

    // Safe Routes & Turn-by-Turn Navigation
    data class SearchPlace(val query: String) : VoiceCommand
    data class NavigateTo(val destination: String) : VoiceCommand
    data class SelectListItem(
        /** 1-based index (1 = first, 2 = second, 3 = third), or -1 for last. */
        val index: Int,
        val kind: ListTargetKind = ListTargetKind.AUTO,
        val startImmediately: Boolean = false,
    ) : VoiceCommand
    data object SelectSafestRoute : VoiceCommand
    data object ReadOptions : VoiceCommand
    data object StartSelectedRoute : VoiceCommand
    data object RefreshLocation : VoiceCommand
    data class TestDirectionHaptic(val direction: TurnDirection) : VoiceCommand
    data object StopNavigation : VoiceCommand
    data object ReadNextTurn : VoiceCommand
    data class SetNavGuidanceMode(val mode: NavGuidanceMode) : VoiceCommand

    // Invisible Touchscreen (Touch Display)
    data object StartTouchCamera : VoiceCommand
    data object StopTouchCamera : VoiceCommand
    data object EnterTouchRegisterMode : VoiceCommand
    data object EnterTouchGuideMode : VoiceCommand
    data object ToggleTouchVoice : VoiceCommand
    data class CaptureTouchPanel(val panelName: String = "") : VoiceCommand
    data object LoadSampleTouchPanel : VoiceCommand
    data class FindTouchControl(val controlQuery: String) : VoiceCommand

    // Settings & Audio
    data object CycleAudioMode : VoiceCommand
    data class SetFusedAudio(val enabled: Boolean) : VoiceCommand
    data class SetTorch(val enabled: Boolean) : VoiceCommand
    data object PlaySpatialPing : VoiceCommand

    // Global
    data object Help : VoiceCommand
    data object StopListening : VoiceCommand
    data class OfflineAnswer(val answer: String) : VoiceCommand
    data class Unknown(val rawText: String) : VoiceCommand
}

/**
 * Pure-Kotlin offline semantic intent engine + phonetic wake-word matcher covering all
 * screens and actions in Iris. Tolerates synonyms, alternate phrasing, partial commands,
 * and common small-ASR recognition errors without requiring internet or extra RAM.
 */
object IrisVoiceAgent {
    private val wakeGreetings = setOf("hey", "hi", "ok", "okay", "hello", "he", "hay", "a", "eh", "oh")
    private val wakeIrisVariants = setOf(
        "iris", "irish", "eris", "aris", "harris", "ires", "irus", "irys",
        "eyes", "ideas", "virus", "is", "risk", "rise", "alice", "elvis",
    )

    // Screen & Action Semantic Concept Clusters (with common ASR error variants)
    private val conceptProfile = setOf("profile", "profail", "account", "personal", "details", "detail", "info", "information", "bio", "identity", "myself", "card")
    private val conceptRead = setOf("read", "reed", "tell", "speak", "say", "recite", "announce", "hear", "what", "who", "check", "give", "describe")
    private val conceptOpen = setOf("open", "show", "go", "view", "display", "launch", "switch", "enter", "see", "take", "bring", "screen", "tab", "page")
    private val conceptEmergency = setOf("emergency", "emargency", "sos", "contact", "family", "call", "number", "phone", "guardian", "ice")
    private val conceptBlood = setOf("blood", "group", "type", "donor")
    private val conceptHome = setOf("home", "main", "dashboard", "back", "overview")
    private val conceptRoutes = setOf("route", "routes", "root", "roots", "map", "maps", "direction", "directions", "path", "paths", "navigate", "navigation", "places", "place")
    private val conceptVision = setOf("vision", "camera", "reflex", "obstacle", "obstacles", "walking", "walk", "surroundings")
    private val conceptAhead = setOf("ahead", "front", "around", "scene", "near", "nearby", "obstacles", "obstacle")
    private val conceptTouch = setOf("touch", "tuch", "touchscreen", "touchpad", "appliance", "appliances", "microwave", "washer", "washing", "oven", "panel", "buttons", "button", "finger", "fingertip", "display")
    private val conceptSettings = setOf("setting", "settings", "preference", "preferences", "config", "configuration", "options", "option")
    private val conceptTorch = setOf("torch", "flashlight", "flash", "lamp", "light", "lights", "dark")
    private val conceptAudio = setOf("audio", "sound", "earcon", "earcons", "speech", "speaker")
    private val conceptFused = setOf("fused", "fusion", "shadow", "experimental", "stairs")
    private val conceptPing = setOf("ping", "stereo", "calibrate", "calibration", "spatial")
    private val conceptHud = setOf("hud", "preview", "telemetry", "debug", "sighted")
    private val conceptStart = setOf("start", "begin", "enable", "activate", "resume", "turn", "switch", "on")
    private val conceptStop = setOf("stop", "pause", "end", "cancel", "disable", "off", "close", "shut", "mute", "halt")
    private val conceptRegister = setOf("register", "scan", "add", "record", "new")
    private val conceptCapture = setOf("capture", "save", "store", "keep")
    private val conceptGuide = setOf("guide", "locate", "find", "where")
    private val conceptSample = setOf("sample", "demo", "example", "test")
    private val conceptHelp = setOf("help", "commands", "command", "tutorial", "instructions")
    private val conceptSleep = setOf("sleep", "quiet", "bye", "goodbye")

    // Slot-extraction patterns
    private val setNameRegex = Regex(
        "^(?:please\\s+)?(?:set\\s+(?:my\\s+)?name\\s+to|change\\s+(?:my\\s+)?name\\s+to|update\\s+(?:my\\s+)?name\\s+to|my\\s+name\\s+is|call\\s+me)\\s+(.+)$",
        RegexOption.IGNORE_CASE,
    )
    private val setBloodRegex = Regex(
        "^(?:please\\s+)?(?:set\\s+(?:my\\s+)?blood\\s+(?:group|type)\\s+to|my\\s+blood\\s+(?:group|type)\\s+is)\\s+(.+)$",
        RegexOption.IGNORE_CASE,
    )
    private val setAidRegex = Regex(
        "^(?:please\\s+)?(?:set\\s+(?:my\\s+)?mobility\\s+aid\\s+to|i\\s+use\\s+(?:a\\s+)?)\\s*(.+)$",
        RegexOption.IGNORE_CASE,
    )
    private val setEmergencyRegex = Regex(
        "^(?:please\\s+)?(?:set\\s+(?:my\\s+)?emergency\\s+contact\\s+to|my\\s+emergency\\s+contact\\s+is)\\s+(.+)$",
        RegexOption.IGNORE_CASE,
    )
    private val setAddressRegex = Regex(
        "^(?:please\\s+)?(?:set\\s+(?:my\\s+)?(?:home\\s+)?address\\s+to|my\\s+(?:home\\s+)?address\\s+is|i\\s+live\\s+(?:at|in))\\s+(.+)$",
        RegexOption.IGNORE_CASE,
    )
    private val findControlRegex = Regex(
        "^(?:please\\s+)?(?:find|locate|where\\s+is|guide\\s+(?:me\\s+|my\\s+finger\\s+)?to)\\s+(?:the\\s+)?(.+?)\\s*(?:button|control|key)?$",
        RegexOption.IGNORE_CASE,
    )
    private val capturePanelAsRegex = Regex(
        "^(?:capture|save)\\s+(?:this\\s+)?(?:panel|appliance)(?:\\s+as\\s+(.+))?$",
        RegexOption.IGNORE_CASE,
    )
    private val searchPlaceRegex = Regex(
        "^(?:please\\s+)?(?:search\\s+for|search|find\\s+nearby|find\\s+nearest|find\\s+a|find|look\\s+for|nearest)\\s+(.+)$",
        RegexOption.IGNORE_CASE,
    )

    /** Returns only the 3-4 most important commands for the screen the user is currently on. */
    fun screenHintsFor(currentScreen: String): String = when (currentScreen.uppercase()) {
        "ROUTES" ->
            "On Safe Routes, you can say: search for bus stop, select the third destination, pick the safest route, read options, or start navigation."
        "PROFILE" ->
            "On Profile, you can say: read my profile, set my name, set blood group, or go back."
        "IRIS" ->
            "On Iris Vision, you can say: start detection, pause detection, what is ahead, or show preview."
        "TOUCH" ->
            "On Touch Display, you can say: start panel camera, load sample panel, register panel, or find start button."
        "SETTINGS" ->
            "On Settings, you can say: change audio mode, turn on fused audio, turn on flashlight, or test spatial ping."
        else ->
            "On Home, you can say: open routes, open touch display, open my profile, or start detection."
    }

    /**
     * Extracts a 1-based list ordinal (1..10, or -1 for "last") from natural speech like
     * "select the third destination", "pick option 2", "choose number 3", or "take the last one".
     */
    fun extractOrdinalIndex(rawText: String): Int? {
        val tokens = rawText.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
        for (token in tokens) {
            when (token) {
                "1", "1st", "first", "one", "top" -> return 1
                "2", "2nd", "second", "two" -> return 2
                "3", "3rd", "third", "three" -> return 3
                "4", "4th", "fourth", "four" -> return 4
                "5", "5th", "fifth", "five" -> return 5
                "6", "6th", "sixth", "six" -> return 6
                "7", "7th", "seventh", "seven" -> return 7
                "8", "8th", "eighth", "eight" -> return 8
                "9", "9th", "ninth", "nine" -> return 9
                "10", "10th", "tenth", "ten" -> return 10
                "last", "bottom", "final" -> return -1
            }
        }
        return null
    }

    /** Determines whether a list-selection utterance explicitly targets destinations, routes, or panels. */
    fun detectListTargetKind(rawText: String): ListTargetKind {
        val lower = rawText.lowercase()
        return when {
            lower.contains("destination") || lower.contains("place") || lower.contains("result") || lower.contains("location") ->
                ListTargetKind.DESTINATION
            lower.contains("route") || lower.contains("path") || lower.contains("way") ->
                ListTargetKind.ROUTE
            lower.contains("panel") || lower.contains("appliance") || lower.contains("microwave") ->
                ListTargetKind.PANEL
            else -> ListTargetKind.AUTO
        }
    }

    fun detectWakeWord(transcript: String): WakeWordMatch {
        val cleaned = transcript.trim()
        if (cleaned.isEmpty()) return WakeWordMatch(false)
        val tokens = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return WakeWordMatch(false)

        for (i in tokens.indices) {
            val w = normalizeToken(tokens[i])
            if (w in wakeGreetings && i + 1 < tokens.size) {
                val next = normalizeToken(tokens[i + 1])
                if (isIrisLike(next)) {
                    val trailing = tokens.drop(i + 2).joinToString(" ").trim()
                    return WakeWordMatch(detected = true, trailingCommand = trailing)
                }
                if ((next == "i" || next == "high" || next == "a") && i + 2 < tokens.size) {
                    val third = normalizeToken(tokens[i + 2])
                    if (third == "risk" || third == "rise" || third == "is" || third == "rice" || third == "rest") {
                        val trailing = tokens.drop(i + 3).joinToString(" ").trim()
                        return WakeWordMatch(detected = true, trailingCommand = trailing)
                    }
                }
            }
            if (i == 0 && (w == "iris" || w == "irish" || w == "eris") && tokens.size >= 2) {
                val trailing = tokens.drop(1).joinToString(" ").trim()
                return WakeWordMatch(detected = true, trailingCommand = trailing)
            }
        }
        return WakeWordMatch(false)
    }

    fun parseCommand(rawCommand: String): VoiceCommand {
        val text = rawCommand.trim().trimEnd('.', '?', '!')
        if (text.isEmpty()) return VoiceCommand.Unknown("")
        val lower = text.lowercase()

        // 1. Slot-extraction commands (Profile updates, Destination Navigation, Control Search, Panel Capture)
        setNameRegex.find(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let {
            return VoiceCommand.UpdateName(titleCase(it))
        }
        setBloodRegex.find(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let {
            return VoiceCommand.UpdateBloodGroup(it.uppercase())
        }
        setAidRegex.find(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let {
            return VoiceCommand.UpdateMobilityAid(titleCase(it))
        }
        setEmergencyRegex.find(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let {
            return VoiceCommand.UpdateEmergencyContact(titleCase(it))
        }
        setAddressRegex.find(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let {
            return VoiceCommand.UpdateHomeAddress(titleCase(it))
        }

        capturePanelAsRegex.find(text)?.let { match ->
            val name = match.groupValues.getOrNull(1)?.trim().orEmpty()
            return VoiceCommand.CaptureTouchPanel(titleCase(name))
        }

        // Destination navigation phrases ("I want to go to Friends Colony in Nagpur")
        // Exclude screen-navigation phrases like "go to touch display" or "go to settings".
        if ((lower.startsWith("i want to go to ") ||
                lower.startsWith("i wanna go to ") ||
                lower.startsWith("take me to ") ||
                lower.startsWith("navigate to ") ||
                lower.startsWith("directions to ") ||
                lower.startsWith("walk to ")) &&
            !isLikelyScreenName(lower)
        ) {
            val dest = VoiceDestinationParser.extractDestination(text)
            if (dest.isNotBlank()) return VoiceCommand.NavigateTo(dest)
        }

        // Specific button-finding intent on Invisible Touchscreen ("find start button", "where is temperature")
        if (lower.contains("button") || lower.contains("temperature") || lower.contains("defrost") ||
            lower.contains("timer") || lower.contains("power") || lower.contains("start button") ||
            lower.contains("stop button")
        ) {
            findControlRegex.find(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf {
                it.isNotEmpty() && !it.contains("screen") && !it.contains("panel") && !it.contains("microwave")
            }?.let { target ->
                return VoiceCommand.FindTouchControl(target)
            }
        }

        // Place search phrases ("search for bus stop", "search pharmacy", "find nearest hospital")
        searchPlaceRegex.find(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf {
            it.isNotEmpty() && !isLikelyScreenName(it.lowercase()) && !it.lowercase().contains("button")
        }?.let { placeQuery ->
            return VoiceCommand.SearchPlace(placeQuery)
        }

        // Dynamic list selection & route options ("select the third destination", "pick option 2", "pick safest route", "read options")
        if ((lower.contains("safest") || lower.contains("lowest risk") || lower.contains("best") || lower.contains("recommended")) &&
            (lower.contains("route") || lower.contains("path") || lower.contains("option") || lower.contains("one") || lower.contains("way"))
        ) {
            return VoiceCommand.SelectSafestRoute
        }
        val ordinal = extractOrdinalIndex(lower)
        val hasSelectionCue = lower.contains("select") || lower.contains("pick") || lower.contains("choose") ||
            lower.contains("take") || lower.contains("option") || lower.contains("destination") ||
            lower.contains("route") || lower.contains("place") || lower.contains("panel") ||
            lower.contains("number") || lower.contains("go with") || lower.contains("open")
        if (ordinal != null && hasSelectionCue) {
            val startNow = lower.contains("start") || lower.contains("go with") || lower.contains("navigate") || lower.contains("walk")
            return VoiceCommand.SelectListItem(
                index = ordinal,
                kind = detectListTargetKind(lower),
                startImmediately = startNow,
            )
        }
        if ((lower.contains("read") || lower.contains("list") || lower.contains("what are") || lower.contains("tell me")) &&
            (lower.contains("option") || lower.contains("destination") || lower.contains("route") || lower.contains("choice") || lower.contains("result") || lower.contains("panel"))
        ) {
            return VoiceCommand.ReadOptions
        }
        if ((lower.contains("start") || lower.contains("begin") || lower.contains("let's go") || lower.contains("lets go")) &&
            (lower.contains("navigation") || lower.contains("turn by turn") || lower.contains("this route") || lower.contains("route") || lower.contains("guidance") || lower == "let's go" || lower == "lets go")
        ) {
            return VoiceCommand.StartSelectedRoute
        }

        // Location refresh & directional vibration tests on Routes
        if (lower.contains("refresh location") || lower.contains("refresh gps") ||
            lower.contains("update location") || lower == "where am i"
        ) {
            return VoiceCommand.RefreshLocation
        }
        if (lower.contains("test") && (lower.contains("vibration") || lower.contains("haptic") || lower.contains("left") || lower.contains("right"))) {
            when {
                lower.contains("left") -> return VoiceCommand.TestDirectionHaptic(TurnDirection.LEFT)
                lower.contains("right") -> return VoiceCommand.TestDirectionHaptic(TurnDirection.RIGHT)
                lower.contains("straight") -> return VoiceCommand.TestDirectionHaptic(TurnDirection.STRAIGHT)
            }
        }
        if ((lower.contains("mute") || lower.contains("unmute") || lower.contains("toggle")) && lower.contains("touch")) {
            return VoiceCommand.ToggleTouchVoice
        }

        val tokens = lower.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return VoiceCommand.Unknown(text)

        // 2. Direct screen-awareness & navigation mode preferences
        if (lower.contains("what screen") || lower.contains("which screen") || lower.contains("where am i in")) {
            return VoiceCommand.ReadCurrentScreen
        }
        if ((lower.contains("vibration") || lower.contains("haptic")) && lower.contains("only")) {
            return VoiceCommand.SetNavGuidanceMode(NavGuidanceMode.HAPTICS_ONLY)
        }
        if (lower.contains("voice only")) {
            return VoiceCommand.SetNavGuidanceMode(NavGuidanceMode.VOICE_ONLY)
        }
        if ((lower.contains("voice") && (lower.contains("vibration") || lower.contains("haptic")))) {
            return VoiceCommand.SetNavGuidanceMode(NavGuidanceMode.VOICE_AND_HAPTICS)
        }

        // Direct offline Q&A
        if (tokens.any { fuzzyMatch(it, "internet") || fuzzyMatch(it, "offline") || fuzzyMatch(it, "wifi") }) {
            return VoiceCommand.OfflineAnswer(
                "Walking obstacle detection, Invisible Touchscreen, your profile, and Hey Iris voice control all work 100 percent offline.",
            )
        }
        if (lower.contains("what is iris") || lower.contains("who are you")) {
            return VoiceCommand.OfflineAnswer(
                "I am Iris, your offline orientation and mobility companion. Always use me alongside your white cane or guide dog.",
            )
        }
        if (lower.contains("how") && (lower.contains("vibration") || lower.contains("haptic"))) {
            return VoiceCommand.OfflineAnswer(
                "Two quick taps mean turn left. One long and one short tap mean turn right. One soft tap means keep straight.",
            )
        }

        // 3. Compute semantic concept scores across all screens and actions
        val sProfile = conceptScore(tokens, conceptProfile)
        val sRead = conceptScore(tokens, conceptRead)
        val sOpen = conceptScore(tokens, conceptOpen)
        val sEmergency = conceptScore(tokens, conceptEmergency)
        val sBlood = conceptScore(tokens, conceptBlood)
        val sHome = conceptScore(tokens, conceptHome)
        val sRoutes = conceptScore(tokens, conceptRoutes)
        val sVision = conceptScore(tokens, conceptVision)
        val sAhead = conceptScore(tokens, conceptAhead)
        val sTouch = conceptScore(tokens, conceptTouch)
        val sSettings = conceptScore(tokens, conceptSettings)
        val sTorch = conceptScore(tokens, conceptTorch)
        val sAudio = conceptScore(tokens, conceptAudio)
        val sFused = conceptScore(tokens, conceptFused)
        val sPing = conceptScore(tokens, conceptPing)
        val sHud = conceptScore(tokens, conceptHud)
        val sStart = conceptScore(tokens, conceptStart)
        val sStop = conceptScore(tokens, conceptStop)
        val sRegister = conceptScore(tokens, conceptRegister)
        val sCapture = conceptScore(tokens, conceptCapture)
        val sGuide = conceptScore(tokens, conceptGuide)
        val sSample = conceptScore(tokens, conceptSample)
        val sHelp = conceptScore(tokens, conceptHelp)
        val sSleep = conceptScore(tokens, conceptSleep)

        // Disambiguate "touch" vs "torch": if explicit "touch"/"display"/"panel"/"microwave" is present, down-weight torch.
        val hasExplicitTouch = tokens.any {
            it == "touch" || it == "tuch" || it == "touchscreen" || it == "panel" ||
                it == "microwave" || it == "appliance" || it == "display"
        }
        val effectiveTorch = if (hasExplicitTouch && !tokens.any { it == "flashlight" || it == "torch" }) 0f else sTorch

        var bestCommand: VoiceCommand = VoiceCommand.Unknown(text)
        var bestScore = 0.72f

        fun consider(cmd: VoiceCommand, score: Float) {
            if (score > bestScore) {
                bestScore = score
                bestCommand = cmd
            }
        }

        // --- Profile Screen ---
        if (sEmergency > 0f) {
            consider(VoiceCommand.ReadEmergencyContact, sEmergency * 1.45f + sRead * 0.6f + sProfile * 0.4f)
        }
        if (sBlood > 0f) {
            consider(VoiceCommand.ReadBloodGroup, sBlood * 1.45f + sRead * 0.6f)
        }
        if (sProfile > 0f || lower == "who am i") {
            val readScore = if (lower == "who am i") 2.2f else sProfile * 1.15f + sRead * 1.15f
            val openScore = sProfile * 1.15f + sOpen * 1.0f + if (sRead == 0f) 0.25f else 0f
            consider(VoiceCommand.ReadProfile, readScore)
            consider(VoiceCommand.OpenProfile, openScore)
        }

        // --- Invisible Touchscreen (Touch Display) ---
        if (sSample > 0f && (sTouch > 0f || lower.contains("sample") || lower.contains("demo"))) {
            consider(VoiceCommand.LoadSampleTouchPanel, sSample * 1.3f + sTouch * 0.9f)
        }
        if (sRegister > 0f && sTouch > 0f) {
            consider(VoiceCommand.EnterTouchRegisterMode, sRegister * 1.3f + sTouch * 1.0f)
        }
        if (sCapture > 0f && sTouch > 0f) {
            consider(VoiceCommand.CaptureTouchPanel(), sCapture * 1.3f + sTouch * 1.0f)
        }
        if (sGuide > 0f && (lower.contains("finger") || lower.contains("panel") || lower.contains("guide mode"))) {
            consider(VoiceCommand.EnterTouchGuideMode, sGuide * 1.2f + sTouch * 0.9f)
        }
        if (sTouch > 0f) {
            if (sStart > 0f && lower.contains("camera")) {
                consider(VoiceCommand.StartTouchCamera, sTouch * 1.1f + sStart * 1.1f + 0.6f)
            } else if (sStop > 0f && lower.contains("camera")) {
                consider(VoiceCommand.StopTouchCamera, sTouch * 1.1f + sStop * 1.1f + 0.6f)
            } else {
                // Covers "Open touch display screen", "Open touch screen", "Go to touch display", "Touch display"
                consider(VoiceCommand.OpenScreen("TOUCH"), sTouch * 1.25f + sOpen * 0.7f)
            }
        }

        // --- Iris Vision (Live Camera & Reflex) ---
        if (sHud > 0f) {
            val hide = sStop > 0f || lower.contains("hide")
            consider(VoiceCommand.SetDebugHud(!hide), sHud * 1.4f + (if (hide) 0.7f else 0.5f))
        }
        if (sAhead > 0f && (sRead > 0f || lower.contains("ahead") || lower.contains("in front") || lower.contains("scene"))) {
            consider(VoiceCommand.ReadScene, sAhead * 1.3f + sRead * 0.8f)
        }
        if (sVision > 0f || lower.contains("detection")) {
            val hasDetectionWord = lower.contains("detection") || lower.contains("reflex") || lower.contains("walking") || lower.contains("camera")
            if (sStop > 0f && hasDetectionWord && sTouch == 0f) {
                consider(VoiceCommand.StopReflex, sVision * 1.1f + sStop * 1.2f + 0.5f)
            } else if (sStart > 0f && hasDetectionWord && sTouch == 0f) {
                consider(VoiceCommand.StartReflex, sVision * 1.1f + sStart * 1.2f + 0.5f)
            } else {
                consider(VoiceCommand.OpenScreen("IRIS"), sVision * 1.15f + sOpen * 0.65f)
            }
        }

        // --- Safe Routes & Active Navigation ---
        if (sRoutes > 0f) {
            if (sStop > 0f) {
                consider(VoiceCommand.StopNavigation, sRoutes * 1.15f + sStop * 1.3f)
            } else if (sRead > 0f || lower.contains("next turn") || lower.contains("how far") || lower.contains("remaining")) {
                consider(VoiceCommand.ReadNextTurn, sRoutes * 1.1f + sRead * 0.9f + 0.4f)
            } else {
                consider(VoiceCommand.OpenScreen("ROUTES"), sRoutes * 1.2f + sOpen * 0.65f)
            }
        } else if (lower.contains("next turn") || lower.contains("where do i turn") || lower.contains("how far")) {
            consider(VoiceCommand.ReadNextTurn, 1.8f)
        }

        // --- Settings, Audio, Ping & Torch ---
        if (sPing > 0f) {
            consider(VoiceCommand.PlaySpatialPing, sPing * 1.45f + sSample * 0.5f)
        }
        if (sFused > 0f) {
            val disable = sStop > 0f || lower.contains("shadow")
            consider(VoiceCommand.SetFusedAudio(!disable), sFused * 1.35f + (if (disable) 0.7f else 0.6f))
        }
        if (effectiveTorch > 0f) {
            val off = sStop > 0f
            consider(VoiceCommand.SetTorch(!off), effectiveTorch * 1.3f + (if (off) sStop * 0.9f else sStart * 0.7f + 0.2f))
        }
        if (sAudio > 0f && (lower.contains("mode") || lower.contains("cycle") || lower.contains("change") || lower.contains("switch"))) {
            consider(VoiceCommand.CycleAudioMode, sAudio * 1.3f + 0.7f)
        }
        if (sSettings > 0f) {
            consider(VoiceCommand.OpenScreen("SETTINGS"), sSettings * 1.25f + sOpen * 0.65f)
        }

        // --- Home & Back ---
        if (sHome > 0f && sProfile == 0f && sTouch == 0f) {
            consider(VoiceCommand.OpenScreen("HOME"), sHome * 1.1f + sOpen * 0.55f)
        }

        // --- Global Help & Sleep ---
        if (sHelp > 0f && sProfile == 0f && sEmergency == 0f && sTouch == 0f) {
            consider(VoiceCommand.Help, sHelp * 1.05f)
        }
        if (sSleep > 0f || lower.contains("stop listening")) {
            consider(VoiceCommand.StopListening, sSleep * 1.15f + if (lower.contains("stop listening")) 1.6f else 0f)
        }

        return bestCommand
    }

    private fun isLikelyScreenName(lower: String): Boolean {
        val screenHints = listOf(
            "touch", "display", "profile", "setting", "home", "route",
            "camera", "vision", "iris", "appliance", "panel",
        )
        return screenHints.any { lower.contains(it) } && !lower.contains(" in ")
    }

    private fun conceptScore(tokens: List<String>, vocab: Set<String>): Float {
        var total = 0f
        for (token in tokens) {
            var bestForToken = 0f
            for (word in vocab) {
                val sim = tokenSimilarity(token, word)
                if (sim > bestForToken) bestForToken = sim
            }
            if (bestForToken >= 0.78f) {
                total += bestForToken
            }
        }
        return total
    }

    private fun isIrisLike(word: String): Boolean {
        if (word in wakeIrisVariants) return true
        return tokenSimilarity(word, "iris") >= 0.72f
    }

    private fun fuzzyMatch(a: String, b: String): Boolean = tokenSimilarity(a, b) >= 0.80f

    private fun tokenSimilarity(a: String, b: String): Float {
        if (a == b) return 1f
        if (a.length < 3 || b.length < 3) return 0f
        val maxLen = max(a.length, b.length)
        if (abs(a.length - b.length) > 2) return 0f
        val dist = levenshtein(a, b)
        val allowed = if (maxLen <= 5) 1 else 2
        return if (dist <= allowed) 1f - (dist.toFloat() / maxLen.toFloat()) else 0f
    }

    private fun levenshtein(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        val prev = IntArray(n + 1) { it }
        val curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            curr.copyInto(prev)
        }
        return prev[n]
    }

    private fun normalizeToken(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (c in raw) {
            if (c.isLetterOrDigit()) sb.append(c.lowercaseChar())
        }
        return sb.toString()
    }

    private fun titleCase(input: String): String {
        return input.split(" ")
            .filter { it.isNotBlank() }
            .joinToString(" ") { word ->
                word.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
    }
}
