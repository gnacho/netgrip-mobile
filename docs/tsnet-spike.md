# Spike: embedding a Tailscale node with tsnet

Closes #59 as a measured verdict, not as code merged into the app.

## Question

The app recommends the user installs and configures Tailscale (or WireGuard)
to reach the router from outside the house (decision in #27). The alternative
is to embed a Tailscale node in the app with `tsnet`, compiled to an Android
library with `gomobile`, so the phone joins the tailnet itself: no separate
app, no VPN slot, nothing published to the internet.

## What was built

`spike/tsnet/` is a small Go package (`tsbridge`) with the exact API the app
would need:

| Function | What it does |
|---|---|
| `Start(authKey, dir, hostname, controlURL) error` | brings the node up, `tsnet.Server.Up` |
| `SetInterfaces(spec string)` | hands the phone's interfaces to Tailscale |
| `Get(url) (*Response, error)` | HTTP through the tailnet, `tsnet.Server.HTTPClient` |
| `Status() (string, error)` | the node's 100.x address |
| `Stop()` | shuts the node down |

The Android 11+ problem is handled the way Doorman solves it: the platform
forbids the netlink query Tailscale's monitor uses to learn whether the phone
is online, so Kotlin reads `NetworkInterface` and passes it to Go through
`SetInterfaces`, and Go registers a `netmon.InterfaceGetter`. Without that the
node comes up and never sees the network.

Built with Go 1.27.4, `tailscale.com v1.106.2`, Android NDK 27.2.12479018 and:

```sh
gomobile init
gomobile bind -target=android/arm64 -androidapi 26 -ldflags="-s -w" -o tsbridge.aar .
```

## Measurements

| Thing | Value |
|---|---|
| AAR size | 8.0 MB (contains `libgojni.so`, 22.2 MB uncompressed, arm64 only) |
| Bind time | 28 s (after `gomobile init`) |
| APK release without the AAR | 11.3 MB |
| APK release with the AAR | 33.5 MB (+22.2 MB) |
| APK debug without the AAR | 17.2 MB |
| APK debug with the AAR | 39.4 MB (+22.2 MB) |

The AAR binds and the app compiles and links against it. The native library is
stored uncompressed in the APK, so the cost is the full 22 MB, not the AAR's
8 MB.

## What was not validated, and why

No runtime test against a real tailnet. That needs a Tailscale auth key and a
router joined to the same tailnet, and the key is a credential that lives with
the user, not in this repository. With it, the test is:

1. `adb install`, `Start(key, filesDir, "netgrip-phone", "")`, `Status()`.
2. `Get("http://<router-100.x>:8090/api/whoami")` and expect the router's
   role answer.

Battery, cold start and behaviour with the screen off are also unmeasured, and
they are the half of the question the APK size does not answer: an always-on
node means a foreground service and a persistent connection.

## Verdict

Do not merge this into the app as it stands:

- **Cost**: a third of the app is a single-ABI native library, and adding
  x86_64/armv7 for the emulator and older phones multiplies it. For an app
  whose whole job is talking to one router, +22 MB is hard to justify.
- **Unmeasured risk**: idle battery and screen-off behaviour are unknown, and
  a VPN node that sleeps is worse than the Tailscale app, which is maintained
  for exactly that.
- **The problem is already solved**: the Tailscale app is FOSS, works with the
  tailnet the user already has, and #27 already recommends it.

If remote access without the Tailscale app becomes a requirement, the shape
that fits is a separate "remote" build flavor, or a later check of
`tsnet`-based On-Demand behaviour once battery numbers exist. This directory
keeps the working source so the next attempt starts from measurements instead
of from zero.

## Reproducing

```sh
cd spike/tsnet
export ANDROID_HOME=$HOME/Android/Sdk ANDROID_NDK_HOME=$HOME/Android/Sdk/ndk/27.2.12479018
gomobile init
gomobile bind -target=android/arm64 -androidapi 26 -ldflags="-s -w" -o tsbridge.aar .
```
