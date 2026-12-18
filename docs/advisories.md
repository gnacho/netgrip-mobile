# The panel's security advisories

The panel grew two checks the app did not read. Both are computed on the
router, so the app adds no judgement of its own: it only splits what can be
stated from what cannot.

## Kernel CVEs

`GET /api/kernel-cve` returns the running kernel and the known flaws for it,
compared against a table the panel carries. Nothing is asked of the internet.

Each finding says whether a version with the fix exists for the branch in use
(`updatable`). That distinction is the whole point of the card:

- Findings exist and at least one is fixable: updating the firmware is worth
  doing today, and the card says so.
- Findings exist and none is fixable: the branch gets no more fixes, so the
  honest answer is that the series has to change, not that an update helps.
- No findings: nothing to report. The card does not render.
- No kernel reported: the app says nothing. "No findings" and "we could not
  ask" are not the same claim, and only the first one is safe to show.

Fixable findings are listed first (`AdvisoryRules.sortedFindings`), because
they are the ones that justify an action now.

## Release support

`GET /api/release-support` says whether the OpenWrt series the router runs is
still maintained upstream. The panel reads the upstream list once a day at
most and caches the answer.

A supported series is not news and does not earn space on a phone, so the
block only appears when the series is EOL, or when the state is unknown and
the router at least knows which series it runs. Unknown shows the reason the
panel gave, never a guess.

## An older panel

Both endpoints are recent. A panel that predates them answers 404, and the
Settings tab must not notice: the two reads are optional and the rest of the
tab loads the same. A host test covers exactly that (`unPanelViejoSinEsosAvisosNoRompeLaPestana`).

## Gates

```
./gradlew :shared:testAndroidHostTest :androidApp:assembleDebug :androidApp:lintDebug
```

`tools/mock-api.py` serves both endpoints with a kernel carrying one fixable
and one unfixable finding, and an EOL series, which is the case worth looking
at on screen.
