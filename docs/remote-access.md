# Remote access

The app can now explain and, where the router allows it, set up how to reach the
panel from outside the home. Closes #22 and applies the transport decision from
#27.

## What it shows

| Transport | Read | Write |
|---|---|---|
| Tailscale | `GET /api/tailscale` | `POST /api/tailscale` (`{"enabled":bool}`) |
| WireGuard | `GET /api/wireguard` | none |
| OpenVPN | `GET /api/openvpn` | none |
| DDNS | `GET /api/ddns` | `POST /api/ddns/force` |
| WAN exposure | `GET /api/remoteaccess` | `POST /api/remoteaccess` (one field at a time) |

Every read is independent: a router that lacks a package answers 502 for that
transport and the rest of the screen still works.

## The recommendation

Tailscale is presented first, as the recommended path: a private network
between the user's devices and the router, no port opened, nothing published.
WireGuard is described as the alternative for those who already run it and have
a fixed address or port forwarding. Exposing the panel or SSH to the internet is
labelled as the last resort.

When Tailscale is installed but waiting for authorisation, the card shows the
`auth_url` and opens it in the browser. No credentials or account data are
stored by the app.

## Writes

- **Tailscale**: start or stop the node. Confirmed with a re-read.
- **DDNS**: forces an update of every entry (`{"section":""}`, which the server
  reads as all). Uses a long timeout because the router talks to the provider.
  If the registered IP differs from the WAN IP, the card says so.
- **WAN exposure**: each toggle opens its own dialog that states what it
  exposes, and the app sends only that field. Turning something on is painted as
  a destructive action; nothing is enabled without that confirmation.
  Since gnacho/netgrip#973 the router applies it through its confirm window:
  the answer carries `confirm: {id, expires}` and the firewall change is
  reverted unless it is kept within 30 s. The app opens the shared pending
  confirm card on this screen (origin `REMOTE`), says the permission is applied
  but unconfirmed, keeps with `POST /api/config/confirm`, undoes with
  `POST /api/config/confirm/rollback`, and re-reads `/api/remoteaccess` after
  keep, undo or expiry. While the window is open the exposure toggles are
  disabled. An answer without `confirm` (older routers) keeps the old flow.

## The FRP tunnel and the fleet manager's relay

Since gnacho/netgrip#1548 a router can be reached through an FRP tunnel
(`GET /api/external-access` answers `source: "tunnel"`). TLS passes through
the tunnel untouched, so the app pins the LAN fingerprint on the tunnel host as
well (#142). It does this only for `tunnel`, only when the LAN pin is already
saved, and never over a pin that exists.

Access points in the same fleet have no public address. When a saved device
fails on its LAN and external addresses, the app tries the manager of its
network as a last resort (#144, server side gnacho/netgrip#1557):

- base `<manager external>/api/fleet/relay/<fleet node id>`, only when the
  manager's external address is HTTPS and the node id is a plain identifier;
- `Authorization: Bearer <manager token>` for the manager's remote door,
  `X-NetGrip-Node-Token: <node token>` and, when the app has it,
  `X-NetGrip-Node-Pin: <node fingerprint>`, which the manager checks against
  the node's certificate. No cookie goes through the relay;
- TLS is checked against the manager's pin, the one the tunnel inherited;
- an answer without `X-NetGrip-Relay: 1` was written by the manager, not the
  node. It counts as unreachable and never as the node's 401, so the node's
  token is not deleted because the manager refused its own. `node_outdated`
  tells the user to update that router.

The LAN address is always tried first, so with WireGuard, Tailscale or
Headscale the app keeps going straight to each router.

## Gates

```
./gradlew :shared:testAndroidHostTest :shared:compileKotlinIosSimulatorArm64 :androidApp:assembleDebug
```

Host tests cover loading the five transports with one of them missing, the
Tailscale body, one-field exposure changes, forcing DDNS, a rolled-back
exposure, and the confirm window (opened with origin `REMOTE`, kept, undone,
blocking a second change, absent on older routers).

## Limitations

- Creating WireGuard peers, OpenVPN clients or new DDNS entries stays in the web
  panel: this screen is for reaching the router, not for provisioning accounts.
- The app cannot verify from outside whether the port is actually reachable;
  it reports the router configuration only.
