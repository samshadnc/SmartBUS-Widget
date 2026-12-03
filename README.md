# Smart Bus Widget

An Android home screen widget that shows Singapore bus arrival times — with automatic direction detection based on your Wi-Fi network, so it always highlights the stop you actually care about.

## Download & Install

> **Android 7.0 or higher required.**

1. Go to the [**Releases**](../../releases/latest) page and download `SmartBus.apk`
2. Open the downloaded file on your phone — tap **Install** (you may need to allow installs from unknown sources in your browser/file manager settings)
3. Add the widget: long-press your home screen → **Widgets** → **Smart Bus**
4. The settings screen opens — enter your bus number and stop codes (find stop codes at [busrouter.sg](https://busrouter.sg))
5. Go to **Settings → Apps → Smart Bus → Battery → Unrestricted** so the widget refreshes properly

---

## Screenshots

<p float="left">
  <img src="screenshots/home_screen.png" width="45%" alt="Widget on home screen" />
  &nbsp;&nbsp;
  <img src="screenshots/settings_screen.png" width="45%" alt="Settings screen" />
</p>

---

Built without Android Studio or Gradle. Pure Java, compiled with a single shell script.

---

## Features

- **Direction-aware** — detects whether you're at home or at your destination via Wi-Fi gateway IP, and highlights the relevant bus stop automatically. No location permission required.
- **Tap to refresh** — tap the widget to fetch live arrivals. After each tap, it auto-refreshes every 10 minutes for 30 minutes (burst mode), then goes quiet to preserve battery.
- **Multiple buses** — configure a comma-separated list (e.g. `33,95`) to track multiple services at once, sorted by soonest arrival.
- **Time format** — choose between countdown (`5m`) or clock time (`14:35`) in settings.
- **Share the app** — share the APK directly to friends from inside the settings screen.
- **No Play Store dependency** — sideload directly from the APK.

---

## Requirements

- Android 7.0 (API 24) or higher
- Singapore bus stop codes (find them at [busrouter.sg](https://busrouter.sg))

---

## Build from Source

No Android Studio or Gradle needed. Requires:

- Android SDK with **Build Tools 34** and **Platform 34** (adjust paths in `build.sh` if yours differ)
- Java 8+ (`javac`, `keytool`)

```bash
# Clone
git clone https://github.com/YOUR_USERNAME/smart-bus-widget.git
cd smart-bus-widget

# Build — compiles, dexes, aligns, signs, outputs smartbus.apk
bash build.sh

# Install (phone connected via USB with USB debugging enabled)
adb install smartbus.apk
```

The first build generates a `smartbus.keystore` in the project root. **Back it up** — reinstalling with a different keystore requires uninstalling first (which wipes widget settings).

> If your SDK is not at `~/Android/Sdk`, edit the `ANDROID_HOME` line at the top of `build.sh`.

---

## Configuration

1. **Add the widget** to your home screen (long-press → Widgets → Smart Bus). The settings screen opens automatically.
2. **Enter your bus number(s)** — single (`33`) or comma-separated (`33,95`).
3. **Enter stop codes** — one for your home stop, one for your destination stop. Find stop codes at [busrouter.sg](https://busrouter.sg).
4. **Detect your Wi-Fi networks** — connect to your home Wi-Fi, tap "Detect Now" under Home Network. Then connect to your destination Wi-Fi and tap "Detect Now" under Destination Network. The widget uses the router's gateway IP — no location permission needed.
5. **Choose time format** — `14:35` (clock) or `5m` (countdown).
6. **Battery setting** — go to **Settings → Apps → Smart Bus → Battery → Unrestricted**. Without this, Android may kill the refresh.

You can also open settings anytime by launching the Smart Bus app from your app drawer.

---

## How It Works

### Location detection (no GPS)
When connected to Wi-Fi, Android exposes the router's gateway IP via `DhcpInfo`. The widget reads this and compares it to the gateways you saved during setup. No location permission, no GPS drain.

### Refresh policy
- **On first place**: fetches once.
- **On tap**: fetches immediately, then schedules a one-shot `AlarmManager` alarm for 10 minutes. Each alarm reschedules itself until 30 minutes have passed since the last tap. After that, no more background work until the next tap.

### Data source
Bus arrival times come from [BusRouter SG](https://busrouter.sg) (`arrivelah2.busrouter.sg`), a community-built open API powered by LTA's public dataset. This app is not affiliated with or endorsed by LTA or any official body.

---

## Project Structure

```
SmartBusWidget/
├── AndroidManifest.xml
├── build.sh                        # Manual build script (no Gradle)
├── res/
│   ├── drawable/                   # Shapes, icons, widget background
│   ├── drawable-v26/               # Adaptive icon (Android 8+)
│   ├── layout/
│   │   ├── smart_widget.xml        # Widget layout
│   │   └── config_activity.xml     # Settings screen layout
│   ├── values/
│   │   └── styles.xml
│   └── xml/
│       └── smart_widget_info.xml   # AppWidgetProviderInfo
└── src/com/sgbus/smart/
    ├── SmartWidgetProvider.java    # Widget logic, refresh, location detection
    ├── ConfigActivity.java         # Settings screen
    └── FileShareProvider.java      # ContentProvider for APK sharing
```

---

## Disclaimer

Bus arrival data is provided by BusRouter SG and is sourced from LTA's public dataset. Arrival times may be delayed or inaccurate. This app is for personal use only. Do not redistribute commercially or misrepresent as an official product.

---

## License

[MIT](LICENSE) © 2024 Mohamed Samshad

---

## Author

**Mohamed Samshad**
- samshadnc@pm.me
- [samshadnc.com](https://samshadnc.com)
