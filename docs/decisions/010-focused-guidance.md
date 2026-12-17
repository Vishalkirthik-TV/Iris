# DEC-010: Hold focus across comparable detections
- **Status:** Accepted (2026-12-17)
- **Decision:** Adapt WVAB mobile guidance to Kotlin track IDs.
  Only current detections can trigger alerts. Unmatched tracks retain identity briefly.
  Hold focus for up to two seconds within one noncritical severity band
  when the held target is within 35 cm of the leader and its TTC is no longer.
  Critical alerts bypass the hold. Another critical cue may use a cooldown gap.
  Suppress repeated critical speech by label and direction across track loss.
  CameraX rotates analysis frames to align bearings with the portrait display.
  Keep the five most recent focused tracks in memory until restart of detection.
- **Why:** Reduce switching and duplicate speech without delaying escalation.
- **Rejected:** Repeating stale warnings or continuously reading the object list.
- **Trade-off:** A missed frame drops focus. Two similar nearby objects can
  share speech suppression. Camera rotation adds work on the device.
- **Revisit When:** Device tests show missed cues, unstable focus or latency regressions.
