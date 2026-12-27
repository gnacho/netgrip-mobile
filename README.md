# NetGrip Mobile

[Leer en castellano](README.es.md)

NetGrip Mobile is a native mobile client for [NetGrip](https://github.com/gnacho/netgrip), an OpenWrt management panel. It uses Kotlin Multiplatform and Compose Multiplatform. Android is the first target, with iOS targets already configured.

## Screenshot

<img src="docs/images/netgrip-mobile-dashboard.png" alt="NetGrip Mobile panel on Android with the health gauge, a 24 hour traffic chart and the router card" width="360">

*Simulated data for the screenshot.*

## Status

This is the read-only shell plus the first safe client actions. The client tab can rename a device, set its type, block or unblock it per band, pin or remove its current IP and send a Wake on LAN packet. Every write asks for confirmation, shows the server error and re-reads the router state. The rest of the app stays read-only.

The WiFi tab can rename a network, change its key and security, hide it or stop emitting it, set the channel, width and power of each radio, configure the guest and IoT networks and set a weekly schedule per band. Every change is confirmed, arms the router rollback window with a countdown, keeps the key write only and re-reads the state. See [docs/wifi-writes.md](docs/wifi-writes.md).

The Settings tab can reboot the router, waiting until it answers again, change the admin password, which closes every panel session and returns to the login, install router firmware when owut reports it is safe, update the NetGrip panel and schedule that update daily or weekly inside a two hour window. See [docs/system-actions.md](docs/system-actions.md).

A Snapshots tab stores copies of the router configuration, shows what restoring one would change (compared against a temporary copy of the live state) and restores it with a destructive confirmation. See [docs/config-snapshots.md](docs/config-snapshots.md).

Settings can configure Telegram and ntfy alerts with their test buttons, and the Diagnostics tab runs a router self test plus ping, traceroute, DNS and port probes, printing what the router measured. See [docs/notifications-diagnostics.md](docs/notifications-diagnostics.md).

A Remote access tab shows Tailscale, WireGuard, OpenVPN, DDNS and the WAN exposure toggles, recommends Tailscale and warns before publishing anything. See [docs/remote-access.md](docs/remote-access.md).

The app can also hold as many networks and routers as needed. The header has a network selector and a device selector, each with its own sheet, and every router keeps its own encrypted session. Devices can be added by URL with inline credentials, or imported from the router fleet. See [docs/multi-network.md](docs/multi-network.md).

An SQM tab shows the router's traffic shaping and runs its bufferbloat test, printing the grades and delays the router measured and applying rates with a confirmation. See [docs/sqm.md](docs/sqm.md).

A phone can now be paired with a per-device token instead of the router password: the router prints a `netgrip://pair` link, the app stores the token encrypted and a `viewer` token is read-only everywhere. See [docs/pairing.md](docs/pairing.md).

Settings now answers what used to live only in the screens before the shell: **This device** shows the router, the address and the role the router resolved, lets you change the address (the old entry and its credentials are removed, the device stays in its network) and forget the device. Each **network** carries a free-text note for how it is reached (LAN, FRP, Tailscale), so several networks with different routes coexist. And connecting to a router now brings that panel's **fleet** into the same network, with names and addresses only. Settings also configures email alerts over SMTP, with a write-only password and a test button. The Fleet tab reboots the whole fleet in one action and shows what each router answered. See [docs/settings.md](docs/settings.md).

Settings also writes the router's own preferences: the time zone and NTP server (picked from the catalogue the router carries, sending only what changed), mDNS, IPv6 and, from Diagnostics, turning all the lights off. IPv6 is the only risky one and the router reverts it by itself, so the app reports the verdict instead of claiming success. See [docs/preference-writes.md](docs/preference-writes.md).

Settings also surfaces the two security advisories the panel computes: known CVEs for the running kernel, telling apart the ones a firmware update actually fixes from the ones whose branch gets no more fixes, and whether the OpenWrt series is still maintained upstream. A clean kernel and a maintained series are not news, so the card only appears when there is something to say, and an older panel that answers 404 changes nothing. See [docs/advisories.md](docs/advisories.md).

Settings also shows the panel's **change journal**: the last risky applies, what each one wrote, and a button that puts back the configuration that was there before it. Undo is not a quiet restore, it goes through the same confirm window as the change it undoes, so the app opens that window instead of reporting success. The router arms one window at a time, and the app keeps one too, shared by WiFi and Settings. See [docs/change-journal.md](docs/change-journal.md).

Diagnostics also reads the router's temperature: the kernel's thermal zones and the hwmon chips, hottest first, with the fan duty cycle when a driver publishes one. Hot is whatever the sensor itself calls critical, so a reading without a declared threshold gets no opinion, and a passively cooled router with no probes simply has no card. Writing a fan curve stays in the panel. See [docs/thermal.md](docs/thermal.md).

A Traffic tab shows who moved the most bytes and which protocols and applications did it, taken from the router accounting (`nlbwmon`) and its DPI (`netifyd`). Counters are shown as the router measured them, never turned into rates. Each device can also carry a data quota, a bandwidth limit and a parental schedule, every change confirmed and re-read. See [docs/traffic.md](docs/traffic.md).

A Fleet tab lists the routers the panel manages together, checks one or all of them for version and reachability, shows which peers are announcing themselves on the LAN and adopts them with their password, which the panel verifies before storing anything; the adopted router is also added to the network chosen in the dialog. It also updates the ones with a new version in a batch, one after another, reporting per device what was updated, what could not be confirmed, what failed and what was skipped and why, and it can be stopped at the next poll. The same tab compares the WiFi of the whole fleet, because roaming needs the same SSID, the same encryption and the same password everywhere: a different SSID hides any other difference, and a comparison missing a node is reported as incomplete rather than as a match. See [docs/fleet.md](docs/fleet.md).

A Storage tab lists the disks the router sees and mounts or unmounts them: the mount dialog takes the mount point and a read-only switch, and only mounts created from the panel can be unmounted, so a hand-made one is shown without a button. It also shows what is filling the router's own flash, the query log, the snapshots and the logs the panel measures, and frees the ones the router marks as cleanable, rereading afterwards instead of subtracting the number it hoped to free. See [docs/storage.md](docs/storage.md).

The Android host tests, the debug APK and the release build with R8 pass in CI on every pull request. Emulator tests are done against a mock API, and the traffic, fleet and storage tabs have been checked against a real AX9000 through a local bridge that answered the login with a panel session: everything they show came from the router.

The shell is described in [docs/readonly-shell.md](docs/readonly-shell.md), the client writes in [docs/client-writes.md](docs/client-writes.md), the WiFi writes in [docs/wifi-writes.md](docs/wifi-writes.md), the traffic readings in [docs/traffic.md](docs/traffic.md), the system actions in [docs/system-actions.md](docs/system-actions.md), remote access in [docs/remote-access.md](docs/remote-access.md) and the network and device handling in [docs/multi-network.md](docs/multi-network.md).

## Navigation

The app follows the data model: the home screen is the list of networks, tapping one shows its devices, and opening a device shows its configuration. The system back button walks the same path in reverse. The device header still has network and device chips as shortcuts.

<p float="left">
  <img src="docs/images/netgrip-mobile-networks.png" alt="Networks list with the current network marked" width="240">
  <img src="docs/images/netgrip-mobile-devices.png" alt="Devices list of a network with role and connection state" width="240">
</p>

## Interface

The app reproduces the NetGrip web visual system instead of inventing a second one: the same light and dark palettes, spacing, radii, card borders, pills and typography scale, taken from `app/src/index.css` of the web panel. Navigation is a grouped side menu, a permanent drawer on wide screens, a rail on tablets and a modal drawer on phones. The three theme modes are stored on the device. The interface speaks the same fifteen languages as the router panel: English, German, Spanish, French, Indonesian, Italian, Portuguese (European), Turkish, Vietnamese, Russian, Chinese, Japanese, Korean, Hindi and Bengali. A new install starts in the phone's language when the app speaks it and in English otherwise; the language can be changed in Settings or on the welcome screen, is stored on the device and applies without restarting the app. See [CONTRIBUTING.md](CONTRIBUTING.md#translations) before adding a string.

Icons are the Lucide vectors the web panel uses, generated as Compose `ImageVector`s from the original SVG path data. No icon pack is bundled, so the look matches without adding tens of megabytes.

The Panel draws a real traffic chart from `GET /api/history`, which the router samples every five minutes and keeps for 24 hours. The chart shows rates derived from the accumulated counters, with a 1, 6 or 24 hour window and a touch crosshair. Client detail shows the traffic of the current connection as a split bar, because the API keeps no per-client series.

## Requirements

- JDK 17
- Android Studio with support for AGP 9.5
- Android SDK platform 37
- Gradle 9.7.0 through the wrapper

If `gradlew` is not executable, run `chmod +x gradlew`.

## Project structure

```text
shared/       shared API, session, encrypted storage, view models, and Compose UI
androidApp/   Android entry point, MainActivity and manifest
iosApp/       documented placeholder, requires a Mac
docs/         ADRs and phase 1 specification
```

The `shared` module uses the `com.android.kotlin.multiplatform.library` plugin from AGP 9. The Android app uses the Kotlin support built into AGP, so it does not apply `org.jetbrains.kotlin.android`.

## Main commands

```sh
./gradlew :shared:testAndroidHostTest
./gradlew :androidApp:assembleDebug
```

The first command runs the `commonTest` suite with Ktor MockEngine. The second builds the debug APK.

## Security

- Store the encrypted session token instead of the password by default. Android uses Android Keystore and iOS will use Keychain.
- A 401 response marks the session as expired and returns to the login screen. A 429 response respects `Retry-After`.
- The app does not accept every TLS certificate. A self-signed certificate is accepted only after you confirm its fingerprint, which is then pinned per router: a different certificate later blocks the connection instead of being trusted silently, and the app shows the old and new fingerprints so you can trust the new one explicitly.

See [ADR 0002](docs/adr/0002-sesiones-y-secretos.md) and [ADR 0003](docs/adr/0003-tls-huella-por-router.md) for details.

## License

AGPL-3.0. See [LICENSE](LICENSE). If code from luci-mobile is reused in the future, its GPL-3.0 notices will be retained. See [ADR 0001](docs/adr/0001-app-nativa-kmp.md).
