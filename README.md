# Luma

Pick a tool for brightness, weather, driving or photos.

**[Get started](#getting-started)** · [Español](docs/README.es.md) · [Contact](https://github.com/Santiagoc57/LumaBright/issues/new?title=Contact%20%7C%20Luma) · [![CI](https://github.com/Santiagoc57/LumaBright/actions/workflows/apk.yml/badge.svg)](https://github.com/Santiagoc57/LumaBright/actions/workflows/apk.yml)

**Try it.** Choose one module from the table. For a weather-only trial, build `:clima:assembleDebug` with Gradle and install the debug APK on a test phone.

<img src="docs/assets/social-preview.png" width="480" alt="Luma · Android · Four apps">

Luma is a family of Android apps written by hand in plain Java, with the whole interface built in code: no
frameworks, no ads, no accounts, no trackers. Each app does one job and tries to do it better than the phone's
built-in version. They are built and signed in GitHub Actions on every push and installed straight on the phone.

| App | What it does | Module |
| --- | --- | --- |
| ☀️ **Luma Control** | Adaptive brightness with your own lux curve, plus **Luma Panel**: a notification shade of its own | `app/` ([own repo](https://github.com/Santiagoc57/LumaPanel)) |
| 🌤 **Luma Clima** | Weather, rain radar, earthquakes, a clock-and-alarm widget and YouTube alarms | `clima/` ([own repo](https://github.com/Santiagoc57/LumaWeather)) |
| 🚗 **Luma Vía** | Driving mode: speed bubble over Maps, photo-radar warnings and a trip log | `via/` ([own repo](https://github.com/Santiagoc57/LumaVia)) |
| 🖼 **Luma Filtro** | Reviews WhatsApp photos with on-device AI and keeps only the good ones | `filtro/` ([own repo](https://github.com/Santiagoc57/LumaPhoto)) |

> [!NOTE]
> These apps are made for one phone (a Motorola edge+ 2022 on Android 14) and the Spanish language. They work on
> other phones, but some features lean on that setup. The interface is in Spanish.

## ☀️ Luma Control

**The problem:** Android's adaptive brightness learns slowly, overshoots in the dark and keeps changing its mind.
**What Luma does:** you draw the curve once (how bright the screen should be at each light level) and Luma follows it
calmly.

| Feature | Description |
| --- | --- |
| **Your own lux curve** | Light (lux) is filtered and turned into a brightness percentage with logarithmic interpolation, a speed limit and a dead band, so it never flickers. |
| **Automatic or fixed** | Follow the light, or keep one percentage inside your limits. Profiles for **sleep** (Do Not Disturb + 5 %) and **cinema** (vibrate + 9 %). |
| **Luma Panel** | A full notification shade that replaces the system one: quick toggles in sliding pages, brightness, a big music card with blurred artwork, calls, and notifications split into **New** and **Earlier**, stacked by bursts. |
| **Smart notifications** | Short swipe for options (snooze, mute, hide), long swipe to dismiss, smart replies in Spanish. Notifications that can't be cleared are hidden inside Luma instead. |
| **YouTube speed** | Change the playback speed of YouTube from the panel; Luma opens the player's menu for you. |
| **Widgets** | *Luma Eventos* (up to three glass cards with music and speed controls) and a brightness widget. |
| **Night dimmer** | A black or amber layer over the whole screen, for when the minimum brightness is still too bright. |
| **Screenshot card** | Right after a screenshot: crop, share or delete in one tap. |
| **Luma Audio** | Softens or boosts all sound (−30 to +12 dB), by default only with Bluetooth headphones, so the lowest volume step is finally quiet enough. |

The brightness control needs no internet and no root. Luma Panel uses Android's accessibility service, only to draw
the shade and press the toggles you tap.

## 🌤 Luma Clima

| Feature | Description |
| --- | --- |
| **Next 24 hours** | A smooth temperature line, icons and rain bars with probability, scrolled sideways. |
| **Rain radar** | Animated radar (RainViewer frames on a Leaflet map) with pinch-zoom and a timeline. |
| **Places side by side** | Save places and compare them with one batched [Open-Meteo](https://open-meteo.com) request. |
| **Earthquakes** | Notable earthquakes near you from the USGS feed: small ones only if very close, big ones from farther away. |
| **Clock widget** | Clock, next alarm and weather; refreshes every 4 h or on tap. |
| **YouTube alarm** | Wake up to a video: time, days, link, fade-in minutes and final volume, with a test button. |

No accounts and no API keys: every source is free and public. The weather is shared with Luma Panel through a
content provider that only apps signed with the same key can read.

## 🚗 Luma Vía

| Feature | Description |
| --- | --- |
| **Starts on its own** | When your car's Bluetooth connects, when Android detects you are in a vehicle, or when Maps or Waze start navigating. |
| **Speed bubble** | A draggable bubble over the map: your speed in the circle and the camera's limit in a small red sign. |
| **Photo-radar warnings** | Only cameras **ahead of you and in your direction**, from the official Medellín photo-detection map (bundled, refreshed weekly) plus the ones you add while driving. |
| **Trip log** | The last 120 trips and a weekly summary: km, average speed, cameras passed and times over the limit. |
| **Widget and tile** | Speed and next camera while driving, a start button otherwise; a Quick Settings tile. |

## 🖼 Luma Filtro

Luma Filtro reviews the photos and videos WhatsApp saves on your phone with AI that runs **on the phone**, saves
the good ones to Google Photos and moves the rest to a 30-day trash. It has its own repository with all the details:
**[Santiagoc57/LumaPhoto](https://github.com/Santiagoc57/LumaPhoto)**.

---

## How it is built

```mermaid
flowchart LR
  push["git push"] --> ci["GitHub Actions<br/>JDK 21 · Gradle 8.7"]
  ci --> sign["Sign with the fixed key<br/>(repository secrets)"]
  sign --> a1["Luma-Control-APK"]
  sign --> a2["Luma-Clima-APK"]
  sign --> a3["Luma-Via-APK"]
  sign --> a4["Luma-Filtro-APK"]
  a1 & a2 & a3 & a4 --> phone["adb install -r<br/>on the phone"]
```

Every app is signed with the same key, so updates install over the previous version and the apps can share data
with each other (the weather in the panel, for example).

## Getting started

### Download a build

Open the latest [Compilar APK run](https://github.com/Santiagoc57/LumaBright/actions/workflows/apk.yml), download
the artifact of the app you want and install the `.apk` (allow installs from that source when Android asks).

### Build it yourself

You need JDK 17+, the Android SDK 34 and Gradle 8.7.

```bash
git clone https://github.com/Santiagoc57/LumaBright.git
cd LumaBright
gradle :app:assembleDebug      # Luma Control  → app/build/outputs/apk/debug/
gradle :clima:assembleDebug    # Luma Clima
gradle :via:assembleDebug      # Luma Vía
gradle :filtro:assembleDebug   # Luma Filtro
```

Without the signing secrets the APKs are signed with your local debug key, which is fine for trying them.

### First run

- **Luma Control:** grant *Modify system settings*, tap **Activar control** and pick Automatic or Fixed. For the
  panel, turn on *Luma Panel* in Settings › Accessibility.
- **Motorola and other phones that stop background apps:** Settings › Apps › Luma Control › Battery › *Unrestricted*.
- **Stop** restores the previous brightness mode. If Android kills the app abruptly, use *Recuperar brillo automático*.

## Project structure

```text
app/      Luma Control + Luma Panel + Luma Audio (accessibility service, widgets, brightness service)
clima/    Luma Clima (weather, radar, earthquakes, alarms, clock widget)
via/      Luma Vía (driving mode, speed bubble, cameras, trips)
filtro/   Luma Filtro (on-device AI photo review)
.github/  workflow that builds and signs the four APKs
```

## Limits

- Brightness is Android's global setting: apps with their own window brightness, HDR video or the maker's display
  processing can ignore it.
- Some panel features press system switches through accessibility; a different Android skin may need adjustments.

## Credits

- The *New / Earlier* split, stacks and the "ongoing" pill of Luma Panel are inspired by
  [Chronotif](https://github.com/nagarete/chronotif) by nagarete (GPL-3.0). No code was copied.
- Weather: [Open-Meteo](https://open-meteo.com) · Radar: [RainViewer](https://www.rainviewer.com) · Earthquakes:
  [USGS](https://earthquake.usgs.gov) · Cameras: Medellín's public photo-detection map (SIMM).

## Contact and contributions

Interested in Luma or a collaboration? [Feel free to contact me on GitHub](https://github.com/Santiagoc57/LumaBright/issues/new?title=Contact%20%7C%20Luma).

[Report a bug](https://github.com/Santiagoc57/LumaBright/issues/new?template=bug.md) or [suggest a feature](https://github.com/Santiagoc57/LumaBright/issues/new?template=feature.md). For a first contribution, try the setup guide and send a correction for any step that was unclear.

Issues are public. Leave out personal data and credentials. If this helped, consider a star or [explore my other projects](https://github.com/Santiagoc57?tab=repositories).
