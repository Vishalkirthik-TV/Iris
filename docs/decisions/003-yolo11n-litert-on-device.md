# DEC-003: YOLO11n INT8 via Google LiteRT On-Device
- **Status:** Accepted (2026-12-14)
- **Decision:** Use Ultralytics YOLO11n quantized to INT8 running on Google LiteRT (`com.google.ai.edge.litert`) with XNNPACK CPU baseline and optional GPU delegate.
- **Why:** YOLO11n improves accuracy-per-FLOP over YOLOv8n (~12–25 ms on mobile delegates; viable at `320x320` on XNNPACK CPU), and LiteRT bundles XNNPACK natively with zero extra dependencies.
- **Rejected:** Larger models like YOLO11s/m (miss latency/thermal budgets on budget CPUs); cloud-hosted YOLO (adds unacceptable network RTT); PyTorch Mobile (heavier APK footprint and weaker Android NPU/XNNPACK story).
- **Trade-off:** COCO-80 pretrained weights miss blind-specific hazards (stairs, curbs, potholes, branches), requiring Milestone 2 fine-tuning (`YOLO11n-Hazard`).
- **Revisit When:** A newer ultra-light detector beats YOLO11n on mobile INT8 latency/mAP or when fine-tuning `YOLO11n-Hazard` in Milestone 2.
