# DEC-011: Run a separate offline relative depth monitor
- **Status:** Superseded by DEC-012
- **Decision:** Use MiDaS Small FP16 at 256 pixels with two CPU threads
  when the existing governor permits ML depth alongside accelerated YOLO.
  Run at background priority, accept at most one frame per 333 ms,
  and skip frames while busy. Never queue camera buffers.
  Display a relative heatmap and compare median values in three sectors.
  Hide readings older than 1.5 seconds. Reject nonfinite and low contrast maps.
  Keep DEC-004 metric estimates and urgent cues independent.
- **Why:** Evaluate surfaces without requiring a recognized class.
  The Realme trial showed 418 and 462 ms depth samples.
- **Rejected:** Treating relative inverse depth as meters or a safe path.
  Waiting for depth on the camera thread would violate reflex latency budgets.
- **Trade-off:** Additional CPU, memory and battery use. No ground removal.
  Flat walls, glass or a changing scene can produce misleading readings.
- **Revisit When:** Calibrated depth, scene tests and thermal measurements
  justify changing the model or using depth for alerts.
