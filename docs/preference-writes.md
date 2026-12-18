# Writing the router's preferences

The app used to show the router's own preferences and let the panel change
them. These four are written from the phone, because they are the ones a phone
is actually used for and none of them can drop the panel the app is talking to.

## Time and NTP

`GET /api/time` returns the zone, the POSIX string, the NTP server, whether the
clock is synced and the zone catalogue the router itself carries. The app shows
the catalogue instead of bundling a list that would age: the field filters over
it and only an identifier the router gave is ever sent.

`POST /api/time` takes `zone` and `ntp_server`, each one optional. The app sends
only the fields that differ from what it read, and a form with nothing to change
never leaves the phone (`PreferenceRules.timeForm`). An NTP server with spaces
or characters that are not part of a host name is refused locally too, which
keeps a typo from becoming a 500 from the router.

The panel applies both as allowlisted UCI writes and reloads the clock stack, so
there is no confirm window and no rollback to report.

## mDNS

`POST /api/mdns` with `{"enabled": bool}`. The card keeps showing whether umdns
is installed, enabled and running, and the switch only appears when it is
installed: offering it otherwise would promise something the router cannot do.

## IPv6

`POST /api/ipv6` with `{"enabled": bool}`. The router snapshots the config,
applies, checks and reverts by itself when the network does not come back. The
app reports that verdict: `rolled_back` or `failed` is shown as the error the
router gave, never as a success. The switch says so before it is touched, so
nobody flips it expecting a silent change.

## The lights

`GET /api/leds/edit` and `POST /api/leds/edit` with only `off`. The app does not
send per-LED patches: changing a trigger from a phone is how a port LED stops
indicating anything, and the panel editor is the right place for that. "All
lights off" is the request worth having on a phone, and it is reversible.

Whether the lights are already off comes from the brightness the router read.
A LED with brightness -1 could not be read, and if none of them can, the app
says so instead of claiming they are on.

## Role

Every write goes through the same check as the rest: a viewer session gets a
local refusal before the request is made, and the router refuses it as well.

## Gates

```
./gradlew :shared:testAndroidHostTest :androidApp:assembleDebug :androidApp:lintDebug
```

Host tests cover the form that sends only what changed, the form that sends
nothing, the invalid NTP server, the zone the router does not know, a rollback
reported as an error, and the lights inventory coming back from the router.
`tools/mock-api.py` serves the four endpoints so the emulator pass exercises
them end to end.
