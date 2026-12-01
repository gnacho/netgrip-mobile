# SQM and lag under load

The router exposes `GET /api/sqm`, `POST /api/sqm`, `POST /api/sqm/test` and
`GET /api/sqm/history`. The app turns them into an SQM tab.

## What the app shows

- **State**: whether `sqm-scripts` is installed, whether SQM is active and
  running, the interface, the shaped rates, the qdisc and the script, all as
  the router reports them.
- **Rates**: download and upload in kbit/s, plus an optional profile. The
  fields start with the stored values and are sent as typed text, the same
  way the router stores them.
- **Apply**: a confirmation dialog naming the rates and the 120 s rollback
  window, then `POST /api/sqm`, then the state the router returns. A router
  that undoes the change answers with `rolled_back` and its reason: the app
  shows the reason verbatim and re-reads the state.
- **Bufferbloat test**: `POST /api/sqm/test` fills the line for about 30 s and
  returns baseline, loaded and delta in milliseconds plus a grade. The app
  prints them and never recomputes a grade. The request uses the long write
  timeout (100 s) because the default 20 s is not enough.
- **History**: the last measurements the router keeps, newest first.

## Why the numbers are not reinterpreted

The router is the only thing that can measure its own queue. Showing a grade
the app calculated from samples would be a second opinion with less data, and
two numbers that disagree is worse than one that is right. The app only
formats what arrives.

## Gates

```
./gradlew :shared:testAndroidHostTest :shared:compileKotlinIosSimulatorArm64 :androidApp:assembleDebug
```

Host tests cover loading state and history, running the test, applying the
rates with the exact body, a rollback with its reason (and the re-read), and a
failed test.

## Limitations

- SQM is not installed by the app; the router's package page is the place.
- A router in dumb AP mode has no WAN to shape and says so (`has_wan` false).
