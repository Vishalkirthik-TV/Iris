# DEC-002: Two-Brain Hybrid Architecture (Fast Reflex + Slow Cortex)
- **Status:** Accepted (2026-12-14)
- **Decision:** Split perception into Brain 1 (100% on-device `<60 ms` obstacle reflex) and Brain 2 (on-demand `<1 s` conversational VLM).
- **Why:** Cloud round-trips take 300–1,500+ ms and fail completely in elevators, subways, or cellular dead zones—unsafe for collision avoidance.
- **Rejected:** Cloud-only vision streaming (too slow, high bandwidth/battery/API cost, offline failure); purely local VLM-only (too slow for millisecond walking alerts on budget CPUs).
- **Trade-off:** Two coordinated pipelines must share a unified audio mixer and context state.
- **Revisit When:** Edge phones routinely run full omni-modal VLMs at 20+ FPS under `<30 ms` TTFT on budget hardware.
