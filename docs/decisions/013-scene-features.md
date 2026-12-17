# DEC-013: Show experimental surface labels independently of reflex alerts
- **Status:** Superseded by DEC-014
- **Decision:** Convert TensorFlow DeepLabv3 MobileNetV2 ADE20K to FP16
  LiteRT with 257 square input and a 65 square class and score map.
  Run one background CPU thread at most once per 1.2 seconds with
  no queue when the thermal governor permits accelerated operation.
  Display 14 groups using four-connected regions of at least 42 cells
  and a minimum per-cell softmax score of 0.5. Expire after 2.5 seconds.
  Report the horizontal center of the largest component in each group.
- **Why:** Identify scene features outside COCO without delaying alerts
  for a second model or treating relative depth as a class label.
- **Rejected:** Routing predictions into guidance without field validation.
- **Trade-off:** Small steps can disappear. Bleachers can resemble stairs.
  A wall prediction does not establish distance or a safe direction.
  Synthetic scans took about 337 ms alongside depth on Realme RMX3085.
- **Revisit When:** Controlled indoor and street tests quantify errors,
  battery drain, and reflex latency under load.
