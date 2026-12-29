# Security Policy

## Reporting a vulnerability

Do not publish access tokens, private classroom data, user records, device credentials, or exploit details in a public issue.

Use GitHub private vulnerability reporting / Security Advisories for this repository when available. Otherwise, contact the repository owner privately through the GitHub profile for `48ytw4q7zg-sudo`. Provide the affected commit, minimal reproduction, impact, and sanitized logs.

Reports are handled on a best-effort basis; no fixed response or remediation SLA is promised.

## Sensor and campus data

The project can process noise measurements, zone/location labels, timestamps, alert records, user accounts and device identifiers. Use synthetic records in tests and demos. Do not upload real campus/user information, credentials, raw sensor streams containing identifying material, or private database dumps to public issues.

Sensor calibration, measurement validity, alert thresholds, authentication, TLS, retention and privacy controls are safety-relevant. Changes to these areas require tests and documented measurement assumptions. Do not claim regulatory measurement compliance solely because CI passes.
