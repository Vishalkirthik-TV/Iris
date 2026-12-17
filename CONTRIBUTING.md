# Contributing to eyePhone

Thank you for helping build open-source assistive vision technology!

## Before Writing Code
1. Read [`AGENTS.md`](AGENTS.md) for module boundaries, latency budgets, and build commands.
2. Read [`docs/decisions/README.md`](docs/decisions/README.md) so you understand why current technical choices exist.
3. Check [`docs/blockers.md`](docs/blockers.md) for open problems where help is most needed (especially Android device testing and blind/low-vision hazard datasets).

## Pull Request Checklist
- [ ] Pure-Kotlin logic in `:core-tracker` / `:core-telemetry` has JUnit coverage and zero `android.*` imports.
- [ ] `./gradlew :core-tracker:test :core-telemetry:test :app:testDebugUnitTest :app:assembleDebug` passes cleanly.
- [ ] Hot loops (`core-tracker`, `core-audio`, `core-camera`) introduce no per-frame heap allocations or network/disk blocking.
- [ ] Graceful CPU-only fallback is preserved (never assume GPU/NPU/ARCore hardware exists).
- [ ] New UI controls include TalkBack `contentDescription` / accessibility semantics.
- [ ] Any architectural, library, model, or safety change adds a crisp Decision Memo in `docs/decisions/NNN-slug.md` (15–25 lines) and updates `docs/decisions/README.md`.
