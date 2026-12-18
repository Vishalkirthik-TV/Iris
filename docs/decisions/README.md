# Decision Memos Index

Every significant architectural, library, ML model, hardware, or safety decision in **eyePhone** is recorded as a crisp 15–25 line memo so future contributors and coding agents know *what* was chosen and *why*.

Use [`000-template.md`](000-template.md) when adding a new memo.

| ID | Decision | Status | Memo |
| :--- | :--- | :--- | :--- |
| **DEC-001** | Native Kotlin Android-first over Flutter / React Native | Accepted | [`001-native-kotlin-android-first.md`](001-native-kotlin-android-first.md) |
| **DEC-002** | Two-Brain Hybrid Architecture (Local Reflex + On-Demand Cortex) | Accepted | [`002-two-brain-hybrid-architecture.md`](002-two-brain-hybrid-architecture.md) |
| **DEC-003** | YOLO11n INT8 via Google LiteRT on-device | Accepted | [`003-yolo11n-litert-on-device.md`](003-yolo11n-litert-on-device.md) |
| **DEC-004** | Progressive 3-tier depth (ARCore -> ML Depth -> Pinhole+IMU) | Accepted | [`004-depth-progressive-tiering.md`](004-depth-progressive-tiering.md) |
| **DEC-005** | 3D stereo earcons + haptics over TTS for collision alerts | Accepted | [`005-spatial-earcons-over-tts.md`](005-spatial-earcons-over-tts.md) |
| **DEC-006** | On-demand Gemini Live API over self-hosted GPU VPS | Accepted | [`006-gemini-live-over-gpu-vps.md`](006-gemini-live-over-gpu-vps.md) |
| **DEC-007** | Apache-2.0 license and O&M companion safety boundary | Accepted | [`007-apache2-license-and-safety-boundary.md`](007-apache2-license-and-safety-boundary.md) |
| **DEC-008** | CPU-first worst-case baseline with progressive GPU/NPU probing | Accepted | [`008-cpu-first-progressive-acceleration.md`](008-cpu-first-progressive-acceleration.md) |
| **DEC-009** | Static WCAG-accessible landing page on GitHub Pages | Accepted | [`009-static-accessible-landing-github-pages.md`](009-static-accessible-landing-github-pages.md) |
| **DEC-010** | Focused guidance and repeat suppression | Accepted | [`010-focused-guidance.md`](010-focused-guidance.md) |
| **DEC-011** | Offline relative depth monitor | Superseded by DEC-012 | [`011-relative-depth-monitor.md`](011-relative-depth-monitor.md) |
| **DEC-012** | Faster relative depth display | Accepted | [`012-faster-relative-depth.md`](012-faster-relative-depth.md) |
| **DEC-013** | Experimental scene features | Superseded by DEC-014 | [`013-scene-features.md`](013-scene-features.md) |
| **DEC-014** | Surface scan cadence and resolution | Accepted | [`014-surface-cadence.md`](014-surface-cadence.md) |
| **DEC-015** | Conservative pure-Kotlin navigation decision layer | Accepted | [`015-navigation-decision-layer.md`](015-navigation-decision-layer.md) |
| **DEC-016** | Decoupled place search and low-obstacle route planner | Accepted | [`016-accessible-route-planner.md`](016-accessible-route-planner.md) |
| **DEC-017** | Invisible Touchscreen with ML Kit OCR, MediaPipe Hands & pure-Kotlin homography | Accepted | [`017-invisible-touchscreen.md`](017-invisible-touchscreen.md) |
| **DEC-018** | Side-button voice-triggered turn-by-turn walking navigation | Accepted | [`018-voice-turn-by-turn-navigation.md`](018-voice-turn-by-turn-navigation.md) |
| **DEC-019** | Offline "Hey Iris" voice agent and Profile screen | Accepted | [`019-offline-voice-agent-profile.md`](019-offline-voice-agent-profile.md) |
