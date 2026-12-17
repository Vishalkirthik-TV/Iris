# DEC-008: CPU-First Worst-Case Baseline with Progressive Acceleration
- **Status:** Accepted (2026-12-14)
- **Decision:** Optimize the default pipeline for worst-case CPU-only Android devices (`320x320` INT8 YOLO11n on LiteRT XNNPACK, 4–15 adaptive FPS, `<0.1 ms` pinhole+IMU depth) while probing at runtime to unlock GPU/NPU delegates and `640x640` / ARCore Depth when supported.
- **Why:** Many blind/low-vision users rely on budget or mid-range Android phones without flagship NPUs or ARCore Depth; designing for the worst case guarantees reliability everywhere without crashing on unsupported GPU drivers.
- **Rejected:** Assuming flagship Snapdragon NPU + ARCore Depth everywhere (causes native crashes, OOM, or multi-second lag on budget phones).
- **Trade-off:** Lower resolution (`320x320`) on CPU-only devices reduces detection range on small distant objects beyond ~6–8 m (handled on-demand by Brain 2).
- **Revisit When:** Collecting real telemetry across low-end Android devices in Milestone 2.
