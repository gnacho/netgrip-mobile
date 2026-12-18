# Fleet

Closes #26: see the routers the panel manages together, check them, adopt the
ones announcing themselves on the LAN and update them in a batch, one after
another, with a result per device.

The panel is the one that logs into each router: it has their passwords, the
phone does not. Everything on this tab is a request to the panel or the last
state it recorded.

## Readings

| Action | Endpoint | Notes |
|---|---|---|
| List the fleet | `GET /api/fleet` | Last known status, the one left by the previous check |
| Check one | `POST /api/fleet/check` with `{"id":...}` | The panel enters that router and returns a fresh status |
| Check all | `POST /api/fleet/check-all` | The panel runs them in parallel and returns the same shape |
| Discovered peers | `GET /api/fleet/discovered` | Announced peers that are not in the fleet yet |
| Discovery switch | `GET|POST /api/fleet/discovery-config` | `{"enabled":bool}` |

`FleetNodeDto` is the same shape for the list and for a single check: `id`,
`name`, `address`, `reachable`, `current_version`, `latest_version`,
`update_available` and `error`. A node the panel has never checked arrives with
`reachable: false` and no `error`, which the app paints as "Sin datos", not as
"no responde": an unchecked router is not a broken one.

That cache lives in the panel's memory, so after it restarts every node comes
back without a state. The tab then runs one `check-all` by itself, the same way
the panel page does, and the header counts those nodes as "sin comprobar"
instead of "no responden" while it waits.

## Adopting a peer

`POST /api/fleet/adopt` takes `id`, `name`, `address` and `password`. The panel
verifies it can log in before saving anything, so a wrong password leaves its
message in the card and the peer stays in the discovered list.

- The address is composed from the beacon: `address` alone when the port is 0,
  `host:port` otherwise, with brackets for IPv6. `FleetRules.hostPort` does it
  and is tested, including the case of an address that already carries a port.
- The password is the admin password of that router. It is typed in the dialog,
  sent once and never stored by the app.
- The name is prefilled from the beacon and can be changed before adopting.
- **The adopted router also joins the app's networks**: the dialog lets the user
  pick which network gets it (the current one by default) and, once the panel
  confirms the adoption, `addAdoptedDevice` stores it as a device there. That
  keeps the multi-network model coherent: a router adopted from the panel is a
  router you can connect to from the app. The current device is not switched, so
  adopting never throws the user out of the session they are in.

## What the app does not do

- **No probing from the phone**. Checking means asking the panel, which is the
  only one with credentials. Coming back empty-handed from that request is an
  error to show, never a "no update" conclusion.
- **No fleet edits**. Adding by hand, removing or renaming nodes stays in the
  panel; the app reads and adopts what the LAN announced.
- **No reboot**. The panel has no per-node reboot endpoint in the fleet API, so
  the issue line about rebooting selected devices is not something the app can
  do today. It would need a server endpoint first.

## Updating a batch

`POST /api/fleet/update` with `{"id":...}` only tells the peer to update its own
panel; the peer restarts and the panel loses contact for a while. So the app
treats that 200 as "order sent", never as "updated":

1. The batch starts with `check-all`, because skipping or updating on a stale
   status would be guessing. Every node gets its reason: no answer, already on
   its version, or no identifier.
2. The candidates are updated **sequentially**, one request per device.
3. After each order, the app polls `POST /api/fleet/check` every 10 seconds for
   up to 5 minutes. A node counts as updated only when a check sees a different,
   non-empty `current_version` and it is reachable.
4. Anything else is reported as it is: `Sin confirmar` when it never came back
   with a new version, `Error` when the order itself failed, `Omitido` with the
   reason when it never entered the batch.
5. `Detener el lote` stops at the next poll. The device being updated stays
   `Sin confirmar` ("detenido antes de confirmar") and whatever had not started
   is `No ejecutado`. Nothing that had been ordered is rolled back: the app says
   so instead of pretending.

## WiFi drift across the fleet

Roaming only works if every node announces the same network: same SSID, same
encryption, same password. `GET /api/fleet/wifi-drift` is the panel asking
each router for its WiFi and comparing them, keys included, by hashing them
rather than moving them around.

The app picks which verdict to tell first, worst to mildest. **A different
SSID hides everything else**: until it is the same network, comparing keys
leads nowhere. Then a different key with matching SSIDs, then the incomplete
comparison. "All equal" computed without half of the nodes is not all equal,
so a fleet with any unreachable node is reported as incomplete even when
everything that was compared matched. The same goes for keys the panel could
not hash: without every node's signature, differing hashes prove nothing about
the passwords, and the card says the keys were not compared instead of
implying they differ.

With fewer than two nodes there is nothing to compare and the card is not
drawn, which is also what happens with a panel that answers 404.

The card lists each node with the networks it serves, the unreachable ones
last, so the odd one out is visible by eye. Fixing it is a job for the panel:
the app does not rewrite another router's WiFi from here.

## What stays in the panel

`GET /api/fleet/topology` is deliberately not used. Its weight is in drawing a
graph, which is a bad fit for a phone screen and would cost a poll of the
whole fleet to render something nobody reads standing up. The tab answers
"what is wrong and where" with the status list and the drift card instead.

## Tests

`WifiDriftRulesTest` covers the verdict priority, the fleet that is complete
only on paper, the uncompared keys, the node ordering and the card that is not
drawn below two nodes. `FleetViewModelTest` checks the read, the state and the
404.

`FleetRulesTest` covers the address composition, the header summary and the skip
reasons. `FleetDtoParsingTest` parses the panel bodies: a checked node, one with
only the essentials, the discovered peers with `seen_at`, and the adopt body
(the fields are sent even when empty, because the DTO has no defaults).
`FleetViewModelTest` checks the three reads, the single check replacing only its
node, the summary after checking all, the adopt body with the composed address
and the reload, the rejection from the panel, the discovery switch and the 401.
`FleetBatchTest` covers the batch: only the candidates get an order, the skips
carry their reason, a 200 followed by the same version ends as `Sin confirmar`,
a rejected order is `Error` without polling, cancelling leaves the current one
unconfirmed and the rest unexecuted, and a failed `check-all` starts nothing.
`SessionSitesTest` covers the bridge: the adopted router lands in the chosen
network, the current network and device are left untouched, it is persisted and
an address that already exists is not duplicated.
