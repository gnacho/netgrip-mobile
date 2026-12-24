# ADR 0003: Per-router TLS fingerprints

Date: 2026-11-22
Status: accepted, implemented on Android

## Context

NetGrip is often served on the LAN over HTTP or HTTPS with a self-signed certificate. Accepting any certificate removes TLS protection.

## Decision

- Never accept every certificate. The Android manifest explicitly and deliberately sets `usesCleartextTraffic="true"` for HTTP-only routers.
- Before sending credentials, Android probes HTTPS without a session cookie. It tries HTTP only when HTTPS does not respond. A certificate failure never triggers an HTTP downgrade.
- Certificates trusted by the system work without a prompt. An unknown certificate is rejected during the handshake and its SHA-256 fingerprint is shown for explicit confirmation. Only after confirmation is the fingerprint encrypted with the existing `SecureStorage` and used for that normalized host.
- A certificate with a valid public CA chain that does not name the host (for example a Let's Encrypt certificate for the router's domain reached by IP) is treated as unknown: the hostname verifier still rejects it, the probe reports its fingerprint for confirmation and, once pinned, that certificate is accepted for that host only. Hostname verification stays on for every other connection.
- A pinned host never falls back to HTTP. A different certificate is rejected before any HTTP request or credential is sent, including during login and session restoration. The app then shows the host with the saved and the new fingerprint and a warning; only an explicit "Trust the new one" replaces the pin and retries the same action. A change is never accepted automatically.
- iOS keeps supporting HTTP and system-trusted HTTPS. Self-signed certificate confirmation is explicitly unsupported there and no trust-all handler is installed.

## Consequences

Scheme selection and credential gating have common tests. Android host tests also start local TLS servers with temporary self-signed certificates whose CN does not match the host, verifying unknown, accepted and changed certificates without contacting a real router. A changed certificate (renewal or a regenerated self-signed certificate) is recovered through that explicit confirmation instead of removing the device.
