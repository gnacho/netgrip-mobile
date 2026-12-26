# Pairing a phone with a per-device token

The app used to log in with the router password and store the session cookie.
That makes every paired phone the owner of the router. A paired phone can now
hold a token instead, with its own role, revocable on its own.

## On the router

```sh
netgrip pair --url http://192.168.1.1:8090 --name phone --role viewer
```

It prints one link:

```
netgrip://pair?u=http%3A%2F%2F192.168.1.1%3A8090&t=ngt_...&n=casa
```

The link carries the token, so it is a secret: it is shown once, it is not
stored and it is not logged. The same token can be managed with
`netgrip token list|del`, and the panel can mint one with `POST /api/pair`
(owner only).

## In the app

- The link opens the app (intent filter `netgrip://pair`) or can be pasted
  with "Ya tengo un enlace de emparejamiento" on the welcome screen.
- A link that arrives by intent never pairs on its own: any web page or app
  can open `netgrip://pair`, so the app first shows the name and address it
  carries and waits for the user to accept. A pasted link is already the
  user's choice and goes straight to the probe. The prompt warns when the
  address is public and plain HTTP, since the token would travel in clear.
- The certificate prompt and the errors of a link pairing are shown over any
  screen, not only the access screen, so a link opened from the network list
  or from inside a router does not stall silently.
- The app probes the URL like any other connection, honours the certificate
  pin flow, then asks the router who it is (`/api/whoami`).
- Over HTTPS the link carries `f`, the SHA-256 of the router's certificate. If
  the router shows that certificate, the app pins it without asking. If it
  shows another one, the app stops and does not send the token. A link never
  replaces a fingerprint that is already saved: that change is always asked.
- Fleet import does the same with the link the manager returns for each node:
  when it carries `f` and the app connects to that same host over HTTPS, the
  fingerprint is pinned, so the node does not ask for its certificate. It is
  not pinned on a DDNS or WireGuard external address, which may serve another
  certificate; an FRP tunnel serves the LAN one and inherits it (see
  [remote-access.md](remote-access.md)).
- The token and the URL are stored encrypted, keyed by device. The link
  itself is not stored.
- `viewer` sessions show a permanent banner and the client refuses to send
  any write locally, with the router also refusing it with 403.

## Roles

| Role | What it can do |
|---|---|
| `owner` | Everything the panel allows. The password login is still owner. |
| `viewer` | Read only. Every non-GET is refused by the router middleware, and the reads that hand out credentials (executor token, MCP and push tokens, config exports) are owner only. |

Password changes do not revoke tokens, and a token can be deleted without
touching the others (`netgrip token del phone`). That is the point of the
feature.

## Gates

```
./gradlew :shared:testAndroidHostTest :shared:compileKotlinIosSimulatorArm64 :androidApp:assembleDebug
```

Host tests cover link parsing (valid, decoded, reordered, malformed), a viewer
pairing that ends read-only and never sends a write, an owner pairing that
does, and text that is not a link being rejected without touching the network.
