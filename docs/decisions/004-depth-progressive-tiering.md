# DEC-004: Progressive 3-Tier Depth (ARCore -> ML Depth -> Pinhole+IMU)
- **Status:** Accepted (2026-12-14)
- **Decision:** Abstract distance behind a `DepthProvider` interface with Tier 1 ARCore Depth API, Tier 2 Depth Anything V2 Small (Metric), and Tier 3 calibrated pinhole + IMU geometry (`<0.1 ms` CPU baseline).
- **Why:** Budget CPU-only Android phones lack ARCore Depth support and cannot run transformer depth models at 15+ FPS alongside YOLO; pinhole height geometry gives zero-overhead baseline distances immediately.
- **Rejected:** Requiring ARCore Depth API (locks out budget devices); running Depth Anything V2 unconditionally on CPU (~725 ms unaccelerated kills real-time safety).
- **Trade-off:** Pinhole geometry assumes known typical object heights and degrades on unfamiliar classes or occluded objects until Tier 1/2 are active.
- **Revisit When:** Integrating ARCore Depth API and GPU/NPU-compiled Depth Anything V2 Metric in Milestone 2.
