# Changelog

All notable changes to the Campus Noise Decibel Warning System are documented here.

## [Unreleased]

### Fixed
- Keep dashboard area ordering deterministic instead of deriving it from Set iteration order.

### Security
- Restrict anonymous noise ingestion to unauthenticated POST requests on `/api/noise/records`; restore authentication for GET queries and all other methods on that path.
- Reject invalid/ordinary-user bearer requests from the sensor-ingest path instead of silently downgrading them to sensor mode; only a request without Authorization is treated as sensor traffic.

### Tests
- Add regression coverage for anonymous sensor POST, authenticated GET, invalid bearer tokens, ordinary-user tokens and administrator manual entry.

### Added
- Repository security disclosure, code ownership and changelog entry point.
- CI coverage for the Java backend, Vue frontend, Python companion service and repository governance checks.

### Safety and evidence
- Use synthetic sensor readings, classroom zones and user records in tests.
- Keep calibration assumptions, measurement accuracy limits and privacy claims separate from CI results.
