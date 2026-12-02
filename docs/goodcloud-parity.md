# GoodCloud parity

What GL.iNet GoodCloud offers, what NetGrip has today, and the gaps that are
left. Two surfaces count: the router panel (`gnacho/netgrip`, 300+ API routes)
and this Android app.

## Sources

- GL.iNet Router Docs 4, GoodCloud: <https://docs.gl-inet.com/router/en/4/interface_guide/cloud/> (December 2026)
- GoodCloud Site to Site: <https://docs.gl-inet.com/router/en/4/tutorials/goodcloud_site_to_site/>
- NetGrip route table: `internal/server/server.go`
- NetGrip Mobile tabs and tests, this repository

## What GoodCloud offers

Status and online monitoring, RAM and load, email alarms for online, offline,
new clients and blocks, remote web GUI and remote SSH through the cloud,
configuration of wireless, Ethernet, security, port forwarding, LAN and system
on one device or many, batch reboot and scheduled batch firmware upgrades,
Site to Site tunnels, sharing a device with another account, logs (activity,
device, upgrade, alert, settings), and the business layer (organizations,
inventory, white label, multi-account).

## The architectural difference

GoodCloud is an account plus a relay: the router opens an outbound tunnel to a
GL.iNet server and the account reaches it there. NetGrip is a router panel with
an HTTP API; remote access is transport, and NetGrip ships three (Tailscale,
WireGuard/OpenVPN and DDNS). Building a branded relay is a separate product
with servers, identity and a privacy model, and it is not in scope.

## Comparison

| Area | GoodCloud | NetGrip panel | App | Left |
|---|---|---|---|---|
| Status, RAM, load, uptime, model, firmware, MAC, IP | Yes | Yes | Yes | Nothing |
| Clients, real-time traffic, block | Yes | Yes, plus reservations, type and Wake-on-LAN | Yes | Real-time is sampled (nlbwmon windows), not instant |
| WiFi | SSID and key | SSIDs, guest, IoT, radios, channels, schedules | Yes | Nothing |
| Network settings | Wireless, Ethernet, security, port forwarding, LAN, system | Same and more (VLANs, MultiWAN, mDNS, UPnP) | Almost all | VLAN editor in the app |
| Quotas, QoS, parental | No | Yes | Yes | Nothing, we are ahead |
| SQM and bufferbloat | Yes | Yes | Yes, own tab | Nothing |
| Firmware update | Single and batch, scheduled, queued while offline | Single and scheduled; fleet batch | Single and fleet batch | Queue upgrades for routers that are off |
| Reboot | Single and batch | Single and fleet batch (per-node verdict) | Single and fleet batch | Nothing |
| Factory reset | Yes | No, on purpose | No | Nothing |
| Remote GUI | Router web panel through the cloud | The panel is the GUI, reached over a tunnel | No embedded web | A relay, which is out of scope |
| Remote SSH | Terminal through the cloud | Dropbear settings only | No | SSH terminal in the panel or the app |
| Alerts | Email: online, offline, new client, block | Telegram, ntfy and email (SMTP): WAN, new client, quota, self-update, fleet node offline | Telegram, ntfy and email with test | Fleet-wide alert history |
| Fleet monitoring | Continuous online/offline | TCP probe every 5 minutes, edge-triggered alerts | Reads the state | Nothing material |
| Batch configuration | Any setting to many devices | SQM, WiFi and usteer across the fleet, with a per-node verdict | SQM and reboot | Templates for firewall and LAN |
| Logs | Activity, device, upgrade, alert, settings | Device log and change audit (who, what, status) | Reads the device log | Audit view in the app |
| LEDs | No | Read only | Read only | Writing them (GoodCloud cannot either) |
| Sharing access | Another account, expiry | Per-device tokens with owner/viewer roles, revoked one at a time, minted from the panel with a QR | Pairs, shows the role | Person accounts and expiring shares |
| Site to Site | Tunnel orchestrated for 2 to 10 routers | WireGuard server and peers, not orchestrated | No | A site-to-site assistant |
| First-run setup from the phone | The GL app configures a new router | Wizard in the panel | No, needs a working panel | Setup wizard in the app |
| Multi-tenant | Organizations, inventory, white label | No | No | Out of scope |

## What not to port, and why

- **Cloud relay**: servers, identity and a privacy model. Tailscale already
  solves the reach, and `docs/tsnet-spike.md` measured embedding it and
  rejected it for now.
- **Organizations, inventory, white label, bulk import by spreadsheet**: they
  exist so a reseller can manage customers, and they put an account layer in
  front of router credentials.
- **LTE, SMS, BLE, mesh**: tied to GL hardware and firmware. NetGrip covers
  roaming with usteer instead.
- **Factory reset from the panel**: a wrong click that cannot be undone from
  the phone.

## What is left, in order

1. **Templates for firewall and LAN**: SQM and WiFi already share the same
   per-node row, rollback and keep. Firewall and LAN are the next two, and
   both touch connectivity, so they need the confirm window the node arms.
2. **SSH terminal** in the panel with an explicit, logged session.
3. **Person accounts and expiring shares**: today a token is a device, not a
   person, and it does not expire.
4. **Site to Site assistant** over the existing WireGuard server.
5. **Setup wizard in the app** for a freshly flashed router.
6. **Audit view in the app** (the panel already records it).
