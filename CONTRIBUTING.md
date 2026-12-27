# Contributing to NetGrip Mobile

Changes go through an issue and a pull request that closes it. Run the host
tests and build the debug APK before opening the pull request:

```sh
./gradlew :shared:testAndroidHostTest
./gradlew :androidApp:assembleDebug
```

## Translations

The app speaks the same fifteen languages as the router panel, in the same
order: English, German, Spanish, French, Indonesian, Italian, Portuguese
(European), Turkish, Vietnamese, Russian, Chinese, Japanese, Korean, Hindi and
Bengali. The list lives in `Lang` (`shared/src/commonMain/.../i18n/I18n.kt`).

Source strings are written in Spanish in the code, wrapped in `tr("...")`.
Every other language is a map from that Spanish text to the translation, one
file per language in the same folder (`EnStrings.kt`, `DeStrings.kt`...), all
with the same keys in the same order. A translation that is missing falls back
to English and then to the Spanish source, so nothing renders empty, but a
German user who meets an English sentence has still been let down.

That is why the catalogs are a gate and not a guideline.
`CatalogGateTest` (host tests) reads the code, collects every `tr("...")`
literal and fails with the language, file and line when one is missing from
any catalog. It also fails when a catalog has keys the English one does not,
when the `{0}`, `{1}` placeholders differ from the source, when a catalog uses
long dashes, or when more than 15 % of a catalog is identical to English,
which is what a catalog copied as a placeholder looks like.

**Adding or changing a string:** write it in all fourteen catalogs in the same
pull request. If you do not speak one of them, translate it as well as you can
and say so in the pull request: a machine-translated string that reads badly
is fixable, a string that only exists in two languages ships English to
everybody else.

**Reuse the panel's wording.** The panel catalogs
(`gnacho/netgrip`, `app/src/locales/`) already fix the terms for fleet,
snapshot, guest network, reservation and so on in each language. Use the same
ones, so the app and the panel say the same thing.

**Do not translate** product and protocol names or technical identifiers
(NetGrip, OpenWrt, SSID, DHCP, WAN, WireGuard, MAC, units, paths, commands).

**Every release** checks that the fifteen catalogs are complete. The host tests
already make that a red build, so a release with missing translations cannot
be cut from a green `main`.
