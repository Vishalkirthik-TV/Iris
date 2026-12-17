# DEC-017: Invisible Touchscreen with ML Kit OCR, MediaPipe Hands & Pure-Kotlin Homography
- **Status:** Accepted (2026-12-17)
- **Decision:** Implement the Invisible Touchscreen feature as a dedicated `Touch` screen using bundled on-device ML Kit Text Recognition v2, MediaPipe Hands (`hand_landmarker.task`, index fingertip landmark #8), and a pure-Kotlin 3×3 planar homography + guidance engine in `:core-tracker`.
- **Why:** Blind users cannot feel flat capacitive appliance panels (microwaves, washers, ovens). Bundled ML Kit OCR + MediaPipe Hands run 100% offline on-device, while pure-Kotlin DLT homography provides accurate perspective correction without adding ~50 MB of OpenCV native `.so` binaries.
- **Rejected:** Bundling full OpenCV Android SDK (huge APK bloat and build overhead); cloud OCR (adds latency and breaks offline reliability); running hand/OCR models concurrently inside Brain 1's walking reflex loop (would starve CPU and thermals).
- **Trade-off:** Perspective homography requires at least 4 matched OCR labels (gracefully falling back to similarity/translation when 1–3 labels match), and the `Touch` tab exclusively owns the camera while active.
- **Revisit When:** Unlabeled tactile icon panels require a custom icon detector beyond text OCR.
