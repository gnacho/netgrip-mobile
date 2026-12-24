# Networks and devices

The app keeps any number of networks, each with any number of routers, and switches between them without losing the sessions.

## Model

`SavedSites` (in `domain/sites/SavedSites.kt`) is the persisted state:

- `SavedNetwork(id, name, devices)`.
- `SavedDevice(id, url, name, model, role, lastSeenAt)`.
- `currentNetworkId` and `currentDeviceId`.

Device ids are derived from the URL (`SiteRules.deviceId`), so adding the same router twice updates it instead of duplicating it. Network ids come from the name plus a numeric suffix when it already exists. The whole list lives under `sites.v1` in the same encrypted storage the session uses. Session cookies are not inside it: each device keeps its cookie under `session.device.<deviceId>`, so switching devices restores its own session.

## Migration

On the first run after upgrading, `SiteStore.load()` reads the previous single `last.url` and converts it into one network called "Mi red" with one device. The old cookie (`session.default`) is moved to the device profile by `SessionManager.moveCookie`, and the previous key stops being used.

## Flows

- **Networks list** (home): every saved network with its device count and the current one marked. Create, rename and delete from here.
- **Devices list**: the routers of the selected network with their URL, role and connection state. Tap to connect, add a device by URL, import the fleet or remove a device.
- **Adopting from the Fleet tab**: a peer adopted in Flota is added to the network chosen in its dialog (the current one by default). It does not switch the current device, so the session stays where it was.
- **Device configuration**: the tabs of the selected device. System back returns to the device list, and again to the networks list.
- **Header**: two chips, the current network and the current device. Tapping one opens its sheet, as a shortcut to the same lists.
- **Networks sheet**: lists every network with its device count, marks the current one, and allows renaming, deleting and creating. Selecting an empty network closes the session and shows the login screen, because there is nothing to connect to.
- **Devices sheet**: lists the routers of the current network with their URL, role and connection state. Tapping a device restores its cookie silently. If there is no valid session it opens a credentials dialog, including the self-signed certificate confirmation when the fingerprint is new.
- **Add device**: URL, user and password in one dialog, without leaving the app. The password is never stored, only the resulting cookie. A device added from a network is stored in that network, not in whichever one happened to be connected.
- **Import fleet**: reads `GET /api/fleet` from the connected router and adds its nodes as devices of the current network. Only name and address are used; the fleet passwords are never read or stored. The app then asks the panel for a token per node with `POST /api/fleet/pair`, so the imported routers connect without typing anything.
- **Pairing failures**: the panel answers `200` even when a node could not be paired, and puts the reason in that node. The app keeps the device and shows the reason under its address, in both the devices list and the devices sheet: no stored fleet password, unreachable node, rejected password, name already taken, node no longer in the fleet, read-only session, or a panel too old to pair. A node that failed is not asked again for 15 minutes; connecting by hand, importing the fleet or switching device retries it right away.
- **Fleet reconciliation**: every fleet read is matched against the saved routers by the node id the panel reports, which is the only identity that survives a DHCP lease. A node that answers from a different address moves the device that already exists, keeping its id and therefore its token and cookie, instead of entering again as a new router. A saved router whose node is no longer in the fleet keeps its place in the list with the "no longer in the fleet" warning; nothing is deleted, because a retired router can still be reached by hand. Routers saved before this field, and routers added by hand that later show up in the fleet, adopt the node id the first time they are seen at the same address.
- **Login screen**: networks and devices already saved appear under "Tus redes". Tapping one restores the session or opens the login prefilled with its URL.
- **Logout**: revokes and deletes only the current device cookie, keeps the device in the list and tries another saved device before asking for credentials again.

## Rules

- A device always belongs to the network that contains it. Connecting from the login screen selects that network, not the one that happened to be active.
- The first network is called "Mi red" and is not renamed automatically. The device chip shows the router hostname, so the two labels stay distinct.
- Deleting a network removes its devices from the app only. The routers are untouched.
- A device with a changed certificate is never contacted again automatically; a dialog shows the saved and the new fingerprint and only "Trust the new one" replaces the pin and retries.
- An empty fleet accuses nobody. A panel with no fleet configured and a fleet that has just been emptied read the same, so no saved router is marked as gone from an empty answer.
- A node is never moved onto an address that another saved router already occupies. Two devices on the same host is worse than one stale address, and that case needs a person to look at it.
- A router with no node id that the fleet does not mention is never touched: it was added by hand and is not this sync's business.
- A pairing error belongs to the node, not to the import. The nodes that did pair are kept and usable; only the failed one carries the warning, and the warning disappears as soon as a later attempt works or the node leaves the fleet.

## Limits

- Switching devices reloads the app data for the selected router; the previous screen state is not kept in memory.
- The fleet import does not probe the nodes, so an unreachable or wrong address only fails when the device is selected.
- Discovery (mDNS and fleet beacons) still feeds the login screen. A saved router follows its address only while the panel lists it in the fleet; a router added by hand that changes its IP is still the user's to fix.
