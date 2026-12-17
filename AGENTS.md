# AGENTS.md — eyePhone Engineering Contract

This repository is designed so any coding agent (Gemini/Antigravity, Claude Code, Codex, Cursor) or human contributor can pick up work cleanly without losing context, breaking safety rules, or regressing performance.

Read [`docs/decisions/README.md`](docs/decisions/README.md) and [`docs/architecture.md`](docs/architecture.md) before making architectural changes.

The [agent handoff](docs/agent-handoff.md) summarizes the phone trials, local model assets, and proposed decision layer.

---

## 1. Mission & Non-Negotiable Safety Boundary

**eyePhone** is an open-source, Android-first **Orientation & Mobility (O&M) companion** for blind and low-vision users.

- **NEVER** frame or tune eyePhone as a standalone replacement for a white cane, guide dog, or O&M training.
- **Brain 1 (Fast Reflex)** runs **100% on-device and offline**. Never place a network call, cloud API, or blocking disk I/O inside the frame-to-earcon loop.
- **Audio safety:** Design cues for open-ear / bone-conduction headphones (`AudioFocus` transient ducking). Never block TalkBack or ambient traffic sounds with continuous chatter.

---

## 2. Local Build Environment & Hardware Constraints

Target dev machine limits (keep Gradle builds lightweight):
- **OS:** Linux | **RAM:** 5.8 GB | **CPU:** 4 cores | **GPU:** None (do NOT launch Android emulators locally).
- **JDK 17:** `/home/krishna/.local/jdk/current` (symlink to `jdk-17.0.21.1+2`, not on default `PATH` — always export `JAVA_HOME`).
- **Android SDK:** `/home/krishna/Android/Sdk` (`compileSdk 35`, `minSdk 26`, NDK `27.2.12479018`).

### Standard Commands (run from `android/`)
```bash
export JAVA_HOME=/home/krishna/.local/jdk/current
export ANDROID_HOME=/home/krishna/Android/Sdk

# Pure-Kotlin unit tests (fast, <10s)
./gradlew :core-tracker:test :core-telemetry:test

# All unit tests + debug APK build
./gradlew :core-tracker:test :core-telemetry:test :app:testDebugUnitTest :app:assembleDebug
```

Memory caps in `android/gradle.properties` (`-Xmx2048m`, `org.gradle.workers.max=2`) MUST NOT be raised blindly or Gradle will OOM on 5.8 GB hosts. Never run concurrent Gradle commands.

---

## 3. Strict Module Dependency Graph

```text
:app  ──▶  :core-camera, :core-perception, :core-tracker, :core-audio, :core-telemetry
                │                │               │              │
                └────────────────┴───────────────┴──────────────┘
                                         ▼
                           :core-tracker & :core-telemetry
                          (PURE KOTLIN JVM — NO android.*)
```

Rules:
1. `:core-tracker` and `:core-telemetry` MUST remain pure Kotlin JVM modules with **zero `android.*` imports** so all geometry, TTC, severity ranking, cooldowns, and thermal/FPS logic run in sub-second JUnit tests.
2. Core libraries MUST NOT depend on `:app` or on each other horizontally unless explicitly documented in `docs/architecture.md`.
3. `:core-camera`, `:core-perception`, and `:core-audio` MUST degrade gracefully on **worst-case CPU-only phones** (no GPU delegate, no NPU, no ARCore Depth, missing `.tflite` asset, missing accelerometer).

---

## 4. Hard Performance & Reliability Budgets

| Metric | CPU-Only Baseline (`320x320` INT8 XNNPACK) | GPU/NPU Accelerated (`640x640`) |
| :--- | :--- | :--- |
| Frame-to-earcon latency (p95) | `< 60 ms` | `< 30 ms` |
| Depth estimation overhead | `< 0.1 ms` (Pinhole + IMU) | `< 15 ms` (ARCore / ML Depth) |
| Hot-loop heap allocations | `0` per frame in `core-tracker` & `core-audio` | `0` per frame in `core-tracker` & `core-audio` |
| Stationary FPS / Active FPS | `4 FPS` / `12–15 FPS` | `5 FPS` / `24–30 FPS` |

Reliability rules:
- Camera frames use `STRATEGY_KEEP_ONLY_LATEST` — never queue stale frames.
- Wrap every per-frame inference/audio/sensor callback in safe failure handling so one bad frame never kills the reflex loop.
- No blocking `Thread.sleep` or network calls on UI or camera threads.

---

## 5. Mandatory Decision Memo Rule

Every meaningful architectural, library, ML model, hardware-tier, or safety choice MUST have a crisp memo in `docs/decisions/NNN-short-slug.md` following `docs/decisions/000-template.md` (**15–25 lines max**) and an entry in `docs/decisions/README.md`.

If you change a decision later, update its status to `Superseded by DEC-XXX` — never silently rewrite history.

---

## 6. Accessibility & Code Hygiene Checklist

- Every interactive Compose node MUST declare clear `semantics { contentDescription = ... }` and appropriate state/live-region semantics for TalkBack.
- Keep functions small, single-purpose, and shallowly nested; preserve existing docstrings and comments unrelated to your change.
- Update `docs/blockers.md` and the **What We Solved** table in `README.md` whenever a milestone or blocker changes state.
