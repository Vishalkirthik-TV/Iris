# DEC-018: Side-Button Voice-Triggered Turn-by-Turn Walking Navigation
- **Status:** Accepted (2026-12-18)
- **Decision:** Wire physical `KEYCODE_VOLUME_UP` to trigger hands-free voice destination capture (`SpeechRecognizer`), parse natural phrases via pure-Kotlin `VoiceDestinationParser`, route via `AccessibleRoutePlanner`, and drive live GPS + compass turn-by-turn guidance (`ActiveNavigationEngine`) using distinct left/right haptic waveforms and/or voice per user preference.
- **Why:** Blind users holding a white cane cannot safely type destinations or read maps while walking. A physical side-button voice trigger plus distinct directional vibrations (2 quick ticks = Left, long-short = Right, 1 soft tick = Straight) enables eyes-free outdoor navigation alongside Brain 1's offline obstacle reflex.
- **Rejected:** Requiring on-screen typing to start navigation (impractical one-handed); placing GPS/network routing inside Brain 1's camera reflex loop (breaks `<60 ms` offline safety boundary); using identical vibrations for all turns (ambiguous without speech).
- **Trade-off:** Live GPS accuracy is ~5–15 m outdoors and degrades indoors; voice recognition depends on Android's installed speech service and microphone permission.
- **Revisit When:** Offline speech recognition or indoor breadcrumb/ARCore pose navigation is added for indoor campus corridors.
