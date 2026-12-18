# The panel's change journal, and undo

The panel records every risky apply it performs: when it ran, which UCI
configs it wrote, and the content those configs had *before* it ran. That last
part is what makes the entry undoable, and it is kept on the router, not in
the app.

`GET /api/changes` returns the journal, newest entry first, capped at one
hundred entries. The app shows the last five: the full list belongs in the web
panel, and what someone reaches for on a phone is the change from ten minutes
ago, the one that just broke something.

## Undo is a change like any other

`POST /api/changes/undo` does not quietly restore anything. The router hands
the old content back to its own apply path, which means the restore goes
through the same confirm window as the change that is being undone. If the
network does not come back, nobody presses "keep" and the router puts things
as they were. Pressing undo is as recoverable as pressing save was.

So the app does not report "undone" and move on. It reads the `confirm` block
in the response and opens the window, with a message that says the change is
undone *and* needs confirming. An undo without a window (an older panel, a
config that needs no reload) is reported as plainly applied.

## One window for the whole app

The router arms one confirm window at a time. The app used to keep it inside
the WiFi tab, which was fine while WiFi was the only thing that armed it.
Undo arms the same window from Settings, so the state moved to a single flow
(`ShellViewModel.confirmWindow`) with an `origin` that says which tab to
re-read when it closes. Any screen that renders `PendingConfirmCard` is
looking at the same window, and keeping or reverting it means the same thing
everywhere.

While a window is open, undo is refused in the app instead of being sent: the
router would reject the second one anyway, and an error that never leaves the
phone is faster to explain.

## What the card does not do

- An entry already undone shows a pill, not a button. The router rejects a
  second undo, so offering it would be a lie.
- An entry with no id is dropped: it can neither be identified nor undone.
- With no entries, the card does not render. A panel that predates the journal
  answers 404 and the Settings tab loads the same.
- The journal hitting its cap is only mentioned when there are entries to
  show, since the notice on its own helps nobody.

The rules live in `ChangeRules` so all of that is testable without a UI.

## Gates

```
./gradlew :shared:testAndroidHostTest :androidApp:assembleDebug :androidApp:lintDebug
```

`tools/mock-api.py` serves the journal with three entries, one of them already
undone, and its undo arms a real confirm window: reverting that window puts the
entry back to undoable, which is what the router does.
