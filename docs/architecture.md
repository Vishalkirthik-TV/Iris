# eyePhone Architecture

## 1. Two-Brain Hybrid System

eyePhone splits visual intelligence into two decoupled loops so **safety-critical reflex speed** never depends on internet latency, while **distant semantic reasoning** stays affordable and natural.

```mermaid
flowchart TD
    Cam["Phone Camera + IMU"] --> Brain1["Brain 1: Fast Reflex (100% On-Device, Offline)"]
    Cam -- "On-Demand / Wake-Word (1 FPS)" --> Brain2["Brain 2: Slow Cortex (Milestone 3, <1s)"]

    subgraph Local ["Brain 1: Fast Reflex Loop (<60ms CPU / <30ms GPU)"]
        Brain1 --> Pool["Pre-allocated RGB ByteBuffer Pool"]
        Pool --> Det["YOLO11n INT8 (LiteRT: XNNPACK -> GPU/NPU)"]
        Det --> Depth["DepthProvider (ARCore -> ML Depth -> Pinhole+IMU)"]
        Depth --> Tracker["core-tracker: IoU + EMA + TTC + Severity + Cooldowns"]
        Tracker --> Earcon["3D Stereo Earcons (AudioTrack, Ducking)"]
        Tracker --> Haptic["VibrationEffect Waveforms"]
        Tracker --> CriticalTTS["2-Word Critical Voice Override"]
    end

    subgraph Cloud ["Brain 2: Slow Cortex (On-Demand Cloud)"]
        Brain2 --> Live["Gemini Live API (WebSocket S2S + 1 FPS Vision)"]
        Tracker -. "Inject Exact Meter Telemetry" .-> Live
        Live --> ConversationalVoice["Natural Speech (Barge-In Enabled)"]
    end

    Earcon --> Mixer["Open-Ear / Bone-Conduction Audio Output"]
    CriticalTTS --> Mixer
    ConversationalVoice --> Mixer
```

---

## 2. Progressive Hardware Capability Ladder (CPU-First)

Every subsystem probes hardware safely and falls back without throwing exceptions:

| Subsystem | Tier 3 (Guaranteed CPU Baseline) | Tier 2 (Mid-Range Hardware) | Tier 1 (Flagship Hardware) |
| :--- | :--- | :--- | :--- |
| **Inference Delegate** | LiteRT **XNNPACK** (up to 4 CPU threads, INT8) | LiteRT **GPU Delegate** (OpenCL/OpenGL) | Qualcomm/MediaTek **NPU Delegate** |
| **Input Resolution** | `320 × 320` RGB | `320 × 320` or `640 × 640` | `640 × 640` |
| **Depth Source** | **Calibrated Pinhole + IMU Pitch** (`<0.1 ms`) | **Depth Anything V2 Small** (Metric INT8) | **ARCore Depth API** (hardware ToF + motion) |
| **Target FPS (Walking)** | `12 FPS` | `20–24 FPS` | `30 FPS` |

---

## 3. Threading, Backpressure & Zero-Allocation Contract

1. **Camera Thread (`CameraX` single-thread executor):**
   - Uses `ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST` so inference stalls never build frame queues.
   - Respects `AdaptiveFpsGovernor` min-frame interval before copying into a pre-allocated `RgbFramePool` (`2` rotating `ByteBuffer`s).
2. **Perception / Tracker Loop:**
   - Runs synchronously on the camera analysis executor (no unbounded coroutine fan-out).
   - `core-tracker` maintains fixed-capacity arrays/maps and updates active tracks via IoU matching (`>= 0.30`) and EMA distance/bearing smoothing.
3. **Audio & Haptic Output:**
   - `SpatialEarconEngine` synthesizes short (55 ms) cosine-enveloped stereo PCM chimes using pre-allocated `ShortArray` buffers on a dedicated audio thread with `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`.
4. **Watchdog & Thermal Governor:**
   - Every frame is wrapped in `try/catch` so malformed frames or transient delegate failures log telemetry and continue cleanly.
   - `ImuMotionMonitor` reduces FPS to `4–5 FPS` when standing still; `PowerManager.ThermalStatusListener` automatically steps down resolution (`640 -> 320`) and FPS under thermal pressure.

## Experimental scene depth (DEC-012)

When the governor permits, SceneDepth copies the packed RGB image before detection.
A single background worker runs MiDaS and publishes a 128 by 128 bitmap directly to the UI. A 16 by 16 grid supplies robust statistics.
The UI compares the middle half of each vertical third using median inverse depth
relative to the current frame. These comparisons do not indicate free space.
This branch never supplies distance, severity, or guidance to the reflex tracker.

## Scene features (DEC-014)

SurfaceDetector copies selected RGB frames into a single worker-owned buffer.
DeepLab runs independently of MiDaS and YOLO. SurfaceRegions merges related
classes and groups adjacent cells. The display combines the resulting mask
with text positions. No camera images are stored or sent to a server.
