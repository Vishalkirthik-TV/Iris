# DEC-006: On-Demand Gemini Live API Over Self-Hosted GPU VPS
- **Status:** Accepted (2026-12-14)
- **Decision:** Power Brain 2 (Slow Cortex) using the pay-per-use Gemini Live API activated on demand (with 45 s idle disconnect), rather than a self-hosted GPU VPS running Qwen2.5-Omni or MiniCPM-o.
- **Why:** A 24/7 GPU VPS (24–48 GB VRAM) costs ~$1,000–$2,500/month regardless of traffic and requires custom WebRTC/VAD plumbing; Gemini Live costs ~$0.02–$0.03 per active minute, $0 when idle, and delivers sub-second global streaming with barge-in.
- **Rejected:** Standard cheap CPU VPS for AI inference (multi-second lag per frame); always-on GPU VPS for MVP (unsustainable fixed burn for an open-source project).
- **Trade-off:** Requires network connectivity for Brain 2 and Google API key management (mitigated later by optional local VLM fallback in Milestone 4).
- **Revisit When:** Sustained 24/7 user concurrency makes dedicated GPU inference cheaper than token billing, or a lightweight backend proxy is needed.
