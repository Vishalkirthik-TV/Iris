# DEC-015: Conservative Pure-Kotlin Navigation Decision Layer
- **Status:** Accepted (2026-12-17)
- **Decision:** Add a deterministic, pure-Kotlin `NavigationDecisionEngine` in `:core-tracker` that fuses YOLO tracks, MiDaS relative depth, and DeepLabV3 scene features using a single monotonic `elapsedRealtime` clock, defaulting to silent shadow mode with an opt-in experimental audio toggle.
- **Why:** Combining three asynchronous models without clock alignment, turn invalidation, or persistence filters risks stale warnings and false confidence. Keeping the policy in `:core-tracker` preserves zero `android.*` dependencies, fast JUnit coverage, and non-blocking `<60 ms` YOLO reflex alerts.
- **Rejected:** Waiting for slow auxiliary workers before issuing YOLO cues (breaks reflex latency); treating MiDaS relative values as meters or announcing "path clear" / "turn right" (unsafe on blank walls, glass, and closed doors); adding a separate Gradle module before validating fusion behavior.
- **Trade-off:** Persistence gating (2 surface scans / 3 depth updates) adds ~300–600 ms latency to auxiliary cues, and orientation landmarks (doors, railings) remain visual-only initially to avoid audio clutter.
- **Revisit When:** Controlled RMX3085 and BVI/O&M validation confirms low false-alarm rates, or ARCore metric depth and pose tracking become available on target devices.
