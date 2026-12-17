# DEC-001: Native Kotlin Android-First Over Flutter / React Native
- **Status:** Accepted (2026-12-14)
- **Decision:** Build eyePhone's first client natively in Kotlin (CameraX, LiteRT, Compose, AudioTrack, TalkBack).
- **Why:** Real-time camera-to-NPU buffer handling, low-latency stereo PCM synthesis, thermal listeners, and native TalkBack accessibility *are* the core product.
- **Rejected:** Flutter (platform-channel/FFI buffer copies + Dart GC micro-stutters under continuous 15–30 FPS CV); React Native VisionCamera (still requires native Kotlin/C++ plugins for LiteRT, ARCore, and low-latency audio).
- **Trade-off:** A future iOS client will be written natively in Swift (sharing the spec, audio cues, and ML weights rather than UI code).
- **Revisit When:** Starting the iOS Swift port or if non-camera UI screens expand substantially.
