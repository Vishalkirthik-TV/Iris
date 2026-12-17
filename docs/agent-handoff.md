# eyePhone agent handoff

Updated 2026-12-17 · [Repository](https://github.com/kr812345/eyePhone) · Local branch `main` at `d8b7caf` plus uncommitted work.

**Where we stopped** — Three offline models run on the user's Realme RMX3085. Only the YOLO tracker currently drives alerts. The user wants the three streams combined into useful guidance and asked for an explanation before coding. We discussed a decision layer. Implementation has not been approved or started. Resume with the design unless the user asks to build it.

Read [AGENTS.md](../AGENTS.md), [architecture](architecture.md), [decisions](decisions/README.md) and [blockers](blockers.md). Check `git status` before editing. Several model scripts, Kotlin files, tests and memos were untracked at handoff. Preserve this work. A fresh clone will lack local edits and ignored model binaries.

## User goals and phone feedback

The user is building an Android orientation and mobility companion for blind and low-vision people. They test each iteration on their own phone. Keep feedback short, preserve TalkBack and ambient sound, and keep the reflex loop offline. The app supplements a cane, guide dog and O&M training.

1. The original APK did not work for the user. This checkout lacked detector weights. We generated and packaged a working detector. The user reported a chair called an umbrella and missed walls. Chair and umbrella IDs were correct. The cause of the misclassification remains unconfirmed. COCO has no wall class.
2. After portrait rotation correction and WVAB-inspired focus and cooldown changes, the user reported improvement. They wanted awareness beyond the 80 COCO classes.
3. The first depth map felt slow and blocky. After optimization the user could distinguish their hand, laptop and other objects. Plain walls remained difficult.
4. The user found the first surface model somewhat accurate but laggy. They said the faster version was better and asked how to turn these observations into directions or navigation.

## What is running

| Stream | Current implementation | What reaches the user |
| --- | --- | --- |
| Object detection | YOLO11n INT8, 320×320, 80 COCO classes. Pinhole geometry uses the detected box, class assumptions and IMU pitch. | HazardTracker ranks risk, estimates time to collision and emits earcons, haptics and optional critical speech. Focus and five recent tracks appear on screen. |
| Relative depth | MiDaS Small FP16, 128×128. Two background CPU threads. 16×16 tile statistics scale the full map. | Orange means relatively nearer and blue farther in this frame. Three sector summaries. Low-detail scenes can return uncertain. No metric distance or depth-triggered warning. |
| Scene features | DeepLabV3 MobileNetV2 ADE20K FP16, 225×225 input, 57×57 output. One background CPU thread. | Experimental mask and left/center/right labels for 14 groups. No automatic speech or steering from segmentation. |

The feature groups are stairs (including steps and stairways), escalators, doors, railings, columns, poles, fences, walls, windows, sidewalks, paths, roads, floors and buildings. A region needs a score of at least 0.5 per cell and at least 1% connected coverage. Direction uses the largest component's horizontal center. A door label does not establish an opening. Stairs have no reliable up/down classification.

The auxiliary workers each accept one frame at a time and skip frames while busy. Both depend on the governor's accelerated, thermally eligible mode. Their displays expire after 1.5 seconds. The separate pinhole estimator still supplies tracking distances. No spatial map, localization, route planning, validated free-space detection or destination guidance exists.

### Code entry points

- [ReflexCoordinator](../android/app/src/main/kotlin/org/eyephone/app/ReflexCoordinator.kt) dispatches the shared RGB frame, computes per-object estimates and routes cues. [EyePhoneScreen](../android/app/src/main/kotlin/org/eyephone/app/ui/EyePhoneScreen.kt) displays both experimental monitors.
- [Perception](../android/core-perception/src/main/kotlin/org/eyephone/core/perception/) contains `Yolo11LiteRtDetector`, `DepthProvider`, `SceneDepth` and `SurfaceDetector`.
- [Pure Kotlin tracking](../android/core-tracker/src/main/kotlin/org/eyephone/core/tracker/) contains `HazardTracker`, `RelativeDepth`, `SurfaceRegions`, `HazardCatalog` and the data models.
- Current decisions are [DEC-010](decisions/010-focused-guidance.md), [DEC-012](decisions/012-faster-relative-depth.md) and [DEC-014](decisions/014-surface-cadence.md). DEC-011 and DEC-013 describe earlier versions.

## Decision layer proposal for discussion

The first useful output could be “Chair ahead. Possible doorway right.” Answer what is present and where. Avoid “turn right” or “path clear” until clearance and localization have been validated.

1. **Align observations.** Assign one monotonic capture timestamp and frame ID before dispatch. CameraPipeline currently uses wall-clock milliseconds while the auxiliary workers use elapsed realtime. Never subtract those clocks. Account for phone rotation, movement, coordinate transforms and dropped frames. Never wait for a slow model before issuing a reflex cue.
2. **Expose spatial evidence.** Current UI strings and colored bitmaps discard information. Define bounded, timestamped numerical observations for boxes, inverse depth, segmented regions and uncertainty. Preserve region extents and coverage. Do not infer meters from MiDaS colors or equate a box center with the user's walking corridor.
3. **Fuse conservatively.** Start with left, center and right. Seven horizontal sectors and three vertical bands were discussed as a later experiment. Ground, body and head heights require camera pose and calibration. Track agreement, persistence and freshness. Mark missing, conflicting and stale evidence unknown.
4. **Choose one message.** Give immediate hazards priority. Debounce repeated observations, discard stale memory on turns or pause, and preserve the current audio modes. Start with a diagnostic display showing evidence and why a cue was selected or withheld. Keep experimental decisions silent during comparison with real scenes.
5. **Test before enabling guidance.** Replay mismatched timestamps, fast pans, blank walls, glass, door images, stairs, drop-offs, people crossing and thermal fallback. Measure false alarms, misses, cue latency and heat. Include blind users and O&M specialists in controlled validation.

A deterministic pure Kotlin policy was proposed. Evaluate placement in `:core-tracker` first. A separate module was discussed but requires an architecture decision and dependency review. Follow the memo rule before changing safety behavior.

Later work could investigate calibrated metric depth, ground-plane estimation, visual-inertial pose tracking and a local occupancy grid. Destination navigation additionally requires localization, maps, route planning and rerouting. Google Play Services for AR was present on this phone. ARCore Depth capability and reliability remain unverified.

## Build and model recovery

The session used Windows PowerShell, JDK 17 via `JAVA_HOME`, the Android SDK via `ANDROID_HOME` and a physical Android 13 Realme RMX3085. The package is `org.eyephone.app`. Run one Gradle command at a time from `android/`.

```powershell
.\gradlew.bat :core-tracker:test :core-telemetry:test :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
```

The local APK is `android/app/build/outputs/apk/debug/app-debug.apk`. Verify all three models are packaged uncompressed and match the assets before deployment. Check the target with `adb devices -l`. Instrumentation interrupts a live camera session.

The following files are ignored under `android/app/src/main/assets/models/`. These SHA-256 values identify the tested local binaries.

| Asset | SHA-256 |
| --- | --- |
| `yolo11n_int8.tflite` | `A76E477341B42BACB0A8497ED479E7DC3F3C5D506C30778E9FDA3E2A5C30AF4F` |
| `midas_small_128_fp16.tflite` | `74BDC051B5EAE6567AA1446CC83E6CDC80835FC864F091CB24087AB9423D899D` |
| `ade225.tflite` | `901D48649AF5EB1701BE3634BB98E2351461DD40A1B5452F07C8F6BB18D177FE` |

See [ML setup](../ml/README.md) for the MiDaS and DeepLab scripts. Keep older 256 and 257 variants outside assets. **Preserve the working YOLO binary.** The original [export script](../ml/export_yolo11n.py) failed locally and its intermediate built-in NMS output was implausible. The successful workaround used normalized box coordinates, ONNX conversion and TFLite quantization with float input/output. The app parses `[1,84,2100]` and applies Kotlin NMS. Local scratch scripts `.export/norm.py` and `.export/convert.py` document parts of that workaround. A portable, verified replacement export script remains outstanding.

## Evidence and limitations

- Latest build passed 20 JVM tests and three [Android instrumentation tests](../android/app/src/androidTest/kotlin/org/eyephone/app/). The latter used synthetic frames without the camera or YOLO. They verify execution and lifecycle handling, not navigation accuracy.
- Warm depth samples fell from 439–472 ms to 108–129 ms in a depth-only benchmark. In the later paired test the median surface scan interval fell from 1,217 to 323 ms, and median surface processing from 394 to 290 ms. Concurrent depth sometimes slowed. These are short device trials, not sustained live FPS or end-to-end alert latency.
- The 193-pixel surface candidate missed a staircase in a small photo comparison. The chosen 225-pixel version retained that example. This was not a representative accuracy evaluation. Small stairs can be missed, and bleachers can resemble steps.
- The final build was installed and launched. The phone slept before the camera session could be restored. The user subsequently reported improvement. Recheck the current device state instead of assuming detection is running.

## Related work

The sibling checkout `../wireless-Vision-Aid-for-the-blind` (WVAB) inspired focus retention and repeat suppression. Its YOLOv8n baseline also has 80 COCO classes. Python depth and mapping code was not ported wholesale. The separate [Visual Assistant](https://github.com/NanYi-A/visual-assistant-navigation) checkout at `../visual-assistant-navigation` was installed as `cn.visualassistant.app`. Its Chinese UI, AMap configuration and AR features remain separate. English translation was discussed and deferred. [Project Guideline](https://github.com/google-research/project-guideline) and [Soundscape Android](https://github.com/Scottish-Tech-Army/Soundscape-Android) were research references only.
