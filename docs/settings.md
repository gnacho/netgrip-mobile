# This device, networks and the fleet

Settings answers three questions that used to live only in the screens before
the shell: which router this phone is talking to, how it is reached, and what
else came with it.

## This device

- **Name and address**: the saved device and the base URL in use.
- **Permission**: the role the router resolved (`owner` or `viewer`). A viewer
  sees the banner and the app refuses to send writes; the router also refuses
  them.
- **Change the address**: the device moves (another port, another tunnel, an
  FRP mapping) without creating a second entry. The app connects to the new
  address in the same network and, because a device id is derived from its
  URL, removes the old entry and its stored credentials.
- **Forget this device**: removes it from the list and deletes its encrypted
  cookie or token. The router is untouched.

## Networks

A network is a group of routers you reach the same way. Each device stores its
own URL and its own session, so several networks with different routes (home
LAN, a friend's house over FRP, a VPN) coexist and switching between them does
not ask for credentials again.

Each network has a name and a free-text note for how it is reached (`LAN`,
`FRP`, `Tailscale`...). The note is for the person holding the phone: it does
not change how the app connects.

## The fleet comes along

When the app connects to a router, it reads that panel's fleet and adds the
routers it does not know yet to the same network, reporting how many it added.
They are saved with their name and address only: no fleet password is ever
stored, so opening one still asks to log in or pair.

The manual "import fleet" action stays for the case where the panel's fleet
changed while the app was already connected.

## Remote access

Each network can be reached its own way. Tailscale is the recommended path and
the app documents it; embedding a node in the app (tsnet) was measured and
rejected for now, see [tsnet-spike.md](tsnet-spike.md). FRP or any other tunnel
works the same: the network note records which one, and the device URL points
at the address that tunnel exposes.

## Alerts by email

Settings configures the SMTP channel next to Telegram and ntfy: host, port,
STARTTLS, implicit TLS or plain, sender and recipient. The password is
write-only: the router says whether one is stored and never returns it, and an
empty field keeps the stored one. The test button sends one message with what
is saved, which is the only honest test when the password cannot be read back.

## Gates

```
./gradlew :shared:testAndroidHostTest :shared:compileKotlinIosSimulatorArm64 :androidApp:assembleDebug
```

Host tests cover the network note surviving a reload, forgetting a device
deleting its token, changing the address replacing the old entry in the same
network, and connecting bringing the fleet into that network.
