# DEC-012: Publish full relative depth maps directly from the worker
- **Status:** Accepted (2026-12-17)
- **Decision:** Retarget the pinned MiDaS Small graph to 128 by 128.
  Keep two CPU threads, thermal gating and one in-flight frame.
  Accept frames at least 100 ms apart or 180 ms when stationary.
  Publish a bitmap independently of YOLO via StateFlow. Retain 16 by 16
  tile statistics for normalization and three directional comparisons.
  Withhold the map if fewer than 0.5% of sampled pixels show an adjacent
  luminance difference of 16 or more. This heuristic cannot identify walls.
  Expire maps after 1.5 seconds. Keep this display separate from alerts.
- **Why:** On Realme RMX3085 the four warm synthetic samples took
  108–129 ms compared with 439–472 ms before. No camera or YOLO ran.
- **Rejected:** Interpolating extra frames could disguise outdated estimates.
- **Trade-off:** Lower model resolution can change relative rankings.
  Low texture, glass and floor geometry remain unreliable.
- **Revisit When:** Live frame timing, accuracy or thermal tests warrant tuning.
