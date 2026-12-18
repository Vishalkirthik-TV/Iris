# DEC-019: Offline "Hey Iris" Voice Agent and Profile Screen
- **Status:** Accepted (2026-12-18)
- **Decision:** Add a 100% offline voice agent powered by Vosk (`vosk-android` + `vosk-model-small-en-in-0.4`) with a pure-Kotlin `IrisVoiceAgent` wake-word and command router in `:core-tracker`, validated first on a new local `ProfileScreen` ("Hey Iris, open my profile", "Read my profile", and voice profile updates).
- **Why:** Blind and low-vision users need hands-free, offline screen control and spoken screen reading without cloud latency or privacy leaks. Vosk runs continuous wake-word spotting and speech-to-text offline on CPU-only Android phones while keeping command parsing deterministic and unit-testable.
- **Rejected:** Cloud-only speech APIs (fail offline); running a 2B+ on-device LLM alongside 3 vision models on a mid-range phone (OOM and thermal risk); proprietary wake-word SDKs with license restrictions.
- **Trade-off:** Bundling the ~36 MB offline Vosk model increases APK size and requires microphone permission when the user enables "Hey Iris" listening; open-ended general Q&A remains scoped to offline Iris knowledge until an on-demand small LLM is added later.
- **Revisit When:** Voice screen control is validated on Profile and ready to expand to every tab, or when Sherpa-ONNX / on-demand small LLM Q&A is evaluated.
