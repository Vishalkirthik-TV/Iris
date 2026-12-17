# DEC-005: 3D Stereo Earcons + Haptics Over TTS for Collision Alerts
- **Status:** Accepted (2026-12-14)
- **Decision:** Deliver immediate obstacle bearing and proximity via stereo-panned acoustic earcons + distinct haptic waveforms; reserve short TTS speech strictly for critical hazards, tuned for open-ear / bone-conduction headphones.
- **Why:** Speaking *"Chair 1.2 meters left"* takes ~1.8 s (~2.5 m walked at 1.4 m/s), causing collisions and masking ambient traffic; directional beeps convey azimuth + distance in `<50 ms`.
- **Rejected:** Continuous TTS narration of all detected objects (cognitive overload, high latency, collides with TalkBack); noise-canceling in-ear guidance (blocks life-saving street audio).
- **Trade-off:** Users need a brief 30-second onboarding ping to learn pitch-to-distance and left/right stereo mapping.
- **Revisit When:** Adding user-customizable earcon profiles or head-tracked spatial audio in later milestones.
