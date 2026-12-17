# Security & Physical Safety Policy

## Physical Safety Notice
**eyePhone is an experimental Orientation & Mobility (O&M) companion tool.**
It is **NOT** certified as a medical device and **MUST NOT** be used as a primary navigation tool or replacement for a white cane, guide dog, or structured O&M training.

Computer vision, monocular depth estimation, and hardware sensors have known blind spots (clean glass, drop-offs, stairs in poor lighting, direct sunlight glare, network dropouts). Never rely solely on audio cues from this application in traffic or hazardous terrain.

## Reporting Security or Safety Vulnerabilities
If you discover a security flaw (such as API key leakage, unsafe permissions, or malicious model loading) or a reproducible physical-safety bug (such as silent crash of obstacle alerts, audio deadlocks masking TalkBack, or inverted stereo panning):

1. **Do not** open a public issue with exploit details for security vulnerabilities.
2. Report privately via GitHub Security Advisories (**Security → Advisories → New draft advisory**) or contact the repository maintainers directly.
3. Include device model, Android version, steps to reproduce, and whether TalkBack / bone-conduction audio was active.
