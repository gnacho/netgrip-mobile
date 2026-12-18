# Temperature and the fan

`GET /api/thermal` is the router reading its own sysfs and handing back what
it found. On a passively cooled box that is often nothing at all, and on one
with a fan it is three lists: the kernel's thermal zones, the hwmon chips, and
the cooling devices. The app does not invent sensors, does not rename them and
does not normalise them into a tidy set: it decides what fits in a card and
what counts as actually hot.

## What the card shows

Readings come from two places and both end up in the same list, hottest first.
A kernel zone carries its name and, when it declares one, the lowest trip of
type `critical`. An hwmon chip carries the driver's label, which is what tells
the SoC apart from the radio, and either its `crit` or, failing that, its
`max`.

**Hot is decided by the sensor, not by the app.** `isHot` only fires when the
reading reached the threshold its own sensor declares. Without a threshold the
app says nothing: 70 °C is fine in one place and alarming in another, and
picking a number here would be making it up.

The fan is whatever hwmon chip publishes one, and a router can have several
chips with only one of them driving it. The duty cycle is shown as a
percentage of `pwm_max`, and stays blank when the driver does not publish the
value or does not say its maximum, because a raw zero would be a lie.

Cooling devices are listed only while the kernel is actually leaning on them,
with `state > 0`. At idle everything sits at zero and the list says nothing.

## When the card is not there

`hasData` is false when there is no reading and no fan, and then the card is
not drawn. A panel too old to know the endpoint answers 404, which lands in
the same place: the tab loads, the card is absent, nothing fails.

## Read only

The endpoint also exposes what would be needed to write a fan curve, and the
app does not touch it. Setting `pwm1` by hand on a phone, with no graph of
what the temperature did afterwards, is a good way to cook a router that was
cooling itself correctly. Temperature is a reading here.

## Tests

`ThermalRulesTest` covers the ordering, the two sources of thresholds, the
`crit` to `max` fallback, the percentage with and without `pwm_max`, the
cooling filter and the empty probe. `DiagnosticsViewModelTest` checks that the
read lands in the state and that a 404 leaves the rest of the tab working.
