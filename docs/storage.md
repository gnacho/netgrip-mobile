# Storage

Closes #47: the router can mount a detected USB disk and the app can do the
same from a phone.

## Readings

`GET /api/storage` returns `StorageProbe`:

- `applicable`, `supported` (the board has USB buses, even with nothing plugged),
  `usb_present` and `usb_storage_loaded`.
- `devices[]`: `name`, `path`, `fs_type`, `size_bytes`, `used_bytes`,
  `free_bytes`, `mount_point` (absent when not mounted) and `managed`.
- `services[]`: read here and not shown; sharing services and their folders stay
  in the panel for now.

The three flags answer different questions and the app keeps them apart: no USB
ports, nothing plugged in, and a kernel without `usb-storage` are three different
sentences. The last one cannot be fixed from the app and says so.

**Usage is only painted when the router measured it.** A disk mounted by hand
arrives with its size but `used_bytes` and `free_bytes` at zero, and the app says
"El router no informa del uso de este disco" instead of printing `0 B` and
"quedan 0 B", which would state something nobody measured.

## Mounting

`POST /api/storage/mount` takes `device`, `target` and `read_only`.

- The dialog suggests `/mnt/<device>` and validates the same pattern the router
  uses (`internal/modules/storage_mount.go`: `^/mnt/[A-Za-z0-9._-]+$`), so a bad
  mount point is explained before sending anything.
- The read-only switch sends `read_only: true`, which mounts with `MS_RDONLY`.
- The router leaves an fstab entry and, if the mount fails, removes it again. The
  dialog says that instead of promising a clean failure.
- The response is the re-read probe: the app paints that, not what it expected.

## Unmounting

`POST /api/storage/unmount` takes `target`, and the router only accepts mounts it
created (`managed: true`). A disk mounted by hand is shown as
"Montado en /mnt/x · a mano" with no button: the app does not offer an action the
panel would reject.

## What is filling the overlay

`GET /api/disk` answers a different question from the one above: not what is
plugged in, but what is eating the router's own flash. The panel measures the
three places that fill it (the AdGuard query log, the configuration snapshots,
the logs) and returns a consumer per entry with its size, its file count and
whether it can be cleaned.

The app orders them from largest to smallest and hides the ones that are at
zero *and* cannot be cleaned: they take no space and there is nothing to do
with them. **It never decides on its own that something is rubbish.** The
`Liberar` button appears because the router marked that consumer `cleanable`,
and a consumer that is still being written to is labelled as such, because
cleaning it buys time rather than space.

`POST /api/disk/clean` takes the consumer `id`. On success the app rereads the
probe instead of subtracting the number it hoped to free, and the card is
repainted with what the router measured afterwards. A rejection (a consumer
that is not cleanable, a panel that failed to delete) comes back as the
router's own message, next to the card and not at the bottom of the tab. The
card itself disappears on a panel too old to know the endpoint.

What `Liberar` deletes are files the router generated: logs and snapshots.
Configuration and network data are never involved, and the card says so under
the list.

## What the app does not do

- **No service switches**. Starting Samba or minidlna, installing them and
  editing their shared folders (`POST /api/storage`, `/install`, `/paths`) stays
  in the panel.
- **No formatting, no fstab editing** by hand. Mount and unmount only.
- **No assumed success**. The device card shows the state that came back in the
  probe; a rejected mount keeps the old state and the router message.

## Tests

`StorageRulesTest` covers the suggested target, the validation (out of `/mnt`,
nested paths, spaces), the managed versus manual distinction and the usage
percentage. `StorageDtoParsingTest` parses the probe with and without
`mount_point`, the services and the mount body. `StorageViewModelTest` checks the
read, that a mount posts the body and paints the probe the router returned, that
a rejected mount keeps the previous state with the message, the unmount target,
the 401 and the `ensure` guard.

`DiskRulesTest` covers the ordering, the consumer that is hidden for being at
zero and uncleanable, the total, the cleanable flag and the empty probe.
`DiskViewModelTest` checks the read, the clean body, the reread after a
successful clean, the rejection message that leaves the previous sizes
untouched and the 404 that hides the card.
