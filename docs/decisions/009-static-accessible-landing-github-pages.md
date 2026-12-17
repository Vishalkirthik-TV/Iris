# DEC-009: Static Minimal Monochrome-Red Landing Page on GitHub Pages
- **Status:** Accepted (2026-12-14)
- **Decision:** Host a zero-dependency static HTML/CSS/JS landing page (`landing/`) on GitHub Pages using a minimal monochrome-red palette, an interactive 3D point-cloud eye canvas, and a Web Audio 3D spatial earcon preview.
- **Why:** Ships immediately at zero cost, loads fast on mobile and screen-reader browsers with clean ARIA/keyboard semantics, and avoids bloated framework bundles or off-theme multi-color templates.
- **Rejected:** Heavy React/Next.js or WebGL library bundles (unnecessary runtime overhead for a minimal single-page release site).
- **Trade-off:** Multi-page technical docs stay in GitHub Markdown (`README.md`, `docs/`) linked from the repository.
- **Revisit When:** Adding live web telemetry dashboards or multi-language localization in future releases.
