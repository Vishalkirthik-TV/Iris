# DEC-014: Increase scene refresh with a smaller decoder grid
- **Status:** Accepted (2026-12-17)
- **Decision:** Retarget the DeepLab graph to 225 square RGB input and a
  57 square output. Retain one background CPU thread and one in-flight frame.
  Minimum scan interval is 180 ms normally and 450 ms at light thermal load.
  Moderate heat or CPU fallback suspends the worker. Expire maps after 1.5 s.
  Retain the 0.5 score cutoff and require 1% connected image coverage.
  Only display possible features. No changes to speech, steering or distance.
- **Why:** Realme RMX3085 median scan intervals fell from 1217 to 323 ms
  across nine intervals with synthetic input and concurrent depth.
- **Rejected:** Two threads at 257 pixels contended with depth. A 193-pixel
  graph missed a staircase that remained visible at 225 in a small photo check.
- **Trade-off:** Additional CPU duty, slower depth samples and potential
  changes to class predictions. The short benchmark excludes camera and YOLO.
- **Revisit When:** Sustained device tests show thermal or reflex regressions,
  unacceptable label instability or missed features.
