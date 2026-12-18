# NetStar Adapt

Turn your phone into a USB network adapter.

NetStar Adapt is a small, dark, one-screen Android helper for the system's USB tethering feature. It shows the state of the phone's internet, the USB link, and the computer side, and opens the phone's USB tethering settings page in one tap.

## Download

- Latest release: <https://github.com/theskysanctum/netstar-adapt/releases/latest>
- Latest APK: <https://github.com/theskysanctum/netstar-adapt/releases/latest/download/netstar-adapt.apk>
- Website: <https://theskysanctum.com/netstar-adapt/>

Android 8 (API 26) or newer. Dark theme only. No account and no ads.

## What it does

- **Phone internet card:** shows Wi-Fi, mobile data, or Ethernet, with working internet checked on the active network. Amber when there is no internet.
- **USB link card:** "No cable", "Cable connected", or "Tethering is on".
- **Computer side card:** advice about what the computer should show. The app cannot see the computer.
- **One button:** opens the system tethering page. Android does not let normal apps turn tethering on, so the user turns on "USB tethering" there.
- The screen refreshes by itself every 1.5 seconds and when you come back from settings.

## Tethering check

Tethering counts as on when an interface is up, is not Wi-Fi, mobile data, or VPN, and either:

- its name starts with `rndis`, `usb`, or `ncm`, or
- it has an IPv4 address in the 192.168.42.x range that Android uses for USB tethering.

The `INTERNET` permission is a normal permission granted at install with no prompt. Android needs it to list network interfaces. The app opens no network connections.

## Good to know

- Windows and Linux usually show the new USB network adapter right away. A Mac may not work: macOS has no driver for Android's RNDIS USB tethering.
- Use a data cable. A charge-only cable does not carry network traffic.
- The phone needs Wi-Fi or mobile data first.

## Build

The GitHub Actions workflow in `.github/workflows/apk.yml` builds the release APK on each published release and attaches it to the release as `netstar-adapt.apk`. It can also be run by hand with a release tag. The workflow stops if the release signing secrets are missing.

Every build needs the release signing key. Set these values in environment variables or `local.properties`:

- `NETSTAR_ADAPT_KEYSTORE` — path to the release keystore file
- `NETSTAR_ADAPT_KEYSTORE_PASSWORD` — keystore password
- `NETSTAR_ADAPT_KEY_ALIAS` — key alias
- `NETSTAR_ADAPT_KEY_PASSWORD` — key password

The keystore stays outside the repository. A build stops if any signing value is missing and
never falls back to a debug key.

Locally, use Gradle 8.9 with JDK 17 and Android SDK platform 34 (build-tools 34.0.0):

```
gradle assembleRelease
```

`gradle.properties` names a JDK 17 path on the development computer. On other machines, override it with `-Dorg.gradle.java.home=<path to JDK 17>`.

## Project layout

- `app/` — Android app (one WebView that loads the dark local page in `app/src/main/assets/index.html`, with a small Kotlin bridge for status and settings)
- `docs/` — project website, served by GitHub Pages from `main` / `docs`
- `.github/workflows/` — release APK workflow
