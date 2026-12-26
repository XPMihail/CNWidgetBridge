# CNWidgetBridge

An open-source **LSPosed + Root** companion app styled with **COUI 17**, to enable and translate China ROM widgets on Global, EU, and India ROM OnePlus devices running ColorOS 17

## Warning

**Do not install this on a Chinese ROM phone**. It is not supported and may break your device's widget system.

This assistant temporarily swaps the Smart Suggestion Service (`com.oplus.pantanal.ums`) system package between Global and Chinese builds so you can unlock CN widgets alongside your Global widgets.

- Your widgets may be unavailable or blank for a few minutes during the swap.
- Some widgets you placed before setup may disappear from your home screen. They're still in the widget picker. Long-press your home screen, tap Widgets, and add them back. Your widget data is safe.
- Your stock Global widgets are backed up first, and reverting back to stock is always available. (widgets are backed up to `Download/CNWidgetBridge/stock_backup`)
- A launcher or system update can break this setup, and the tested versions list may lag behind new releases.
- You use this app at your own risk. The developer is not responsible for data loss or a device that stops working.

## Requirements

- Global, EU or India ROM OnePlus device running ColorOS 17 (Oppo and Realme devices and OnePlus on NA ROM are untested and may or may not work. China ROM devices **WILL NOT** work) (tested and confirmed working on OnePlus 15R - CPH2767IN, version CPH2767_17.0.2.300(EX01C30POI))
- Root (Magisk / KernelSU / APatch)
- LSPosed (tested with API 93 and Vector 2.2)
- CorePatch / CorePatch N *(optional, recommended — keeps Smart Suggestion Services data intact (UMS controls AI Suggest and everything related to it))*

The app requires other dependencies to work: **Quick Glance** (Must be the China version **NOT** global Shelf), **UMS** (Both global APK and china APK are needed) and **System Launcher** (Obviously). There are some *optional* packages to unlock some extra widgets: Digital Wellbeing, Calculator, Clock, Weather (CN) and Wallet (CN) 

Note: The app reads the CN version of Smart Suggestion Service (`com.oplus.pantanal.ums`) from the APK you supply and confirms the version on install.

| Component                    | Package                        | Tested versions                                  |
| ---------------------------- | ------------------------------ | ------------------------------------------------ |
| Quick Glance                 | `com.coloros.assistantscreen`  | 17.1.24                                          |
| UMS (Global)                 | `com.oplus.pantanal.ums`       | 17.26.6                                          |
| UMS (CN)                     | `com.oplus.pantanal.ums`       | 17.30.5                                          |
| CardService                  | `com.nearme.instant.card`      | 11.1.1                                           |
| System Launcher              | `com.android.launcher`         | 17.6.5                                           |
| Digital Wellbeing (Optional) | `com.coloros.digitalwellbeing` | 17.8.1, 17.8.0                                   |
| Calculator (Optional)        | `com.oneplus.calculator`       | 17.4.12, 17.3.4                                  |
| Clock (Optional)             | `com.oneplus.deskclock`        | 17.14.0, 17.14.1                                 |
| Weather (Optional)           | `com.coloros.weather2`         | 17.15.10, 17.15.20, 17.15.200, 17.15.30, 17.18.2 |
| Wallet (Optional)            | `com.finshell.wallet`          | 5.51.1-4, 5.43.9-1                               |

If your version isn't in the tested list, check the status below. Versions not listed in either table show as Grey (unknown) in the app.

| Component                    | Package                        | Untested, High prob                         | Untested, Low prob                                        |
| ---------------------------- | ------------------------------ | ------------------------------------------- | --------------------------------------------------------- |
| Quick Glance                 | `com.coloros.assistantscreen`  | 17.0.60, 17.0.48, 17.0.42                   | 17.16.40, 17.20.6, 17.14.60, 17.14.40, 17.13.50, 17.13.40 |
| UMS (Global)                 | `com.oplus.pantanal.ums`       | 17.26.x, 17.24.x, 17.22.x                   | 17.20.x, 17.18.x                                          |
| UMS (CN)                     | `com.oplus.pantanal.ums`       | 17.30.x, 17.28.x, 17.26.x, 17.24.x, 17.22.x | 17.20.x, 17.18.x                                          |
| CardService                  | `com.nearme.instant.card`      | 11.1.0, 11.0.18, 11.0.17                    | 11.3.0, 11.1.2                                            |
| System Launcher              | `com.android.launcher`         | 17.6.4, 17.6.3, 17.5.5, 17.5.4              | 17.3.x                                                    |
| Digital Wellbeing (Optional) | `com.coloros.digitalwellbeing` | 17.7.0, 17.6.5, 17.5.1                      | Other 17.x                                                |
| Calculator (Optional)        | `com.oneplus.calculator`       | Other 17.4.x and 17.3.x                     | Other 17.x                                                |
| Clock (Optional)             | `com.oneplus.deskclock`        | 17.8.0 and above                            | Other 17.x                                                |
| Weather (Optional)           | `com.coloros.weather2`         | 17.9.10 and above                           | Other 17.x                                                |
| Wallet (Optional)            | `com.finshell.wallet`          | All other versions                          | Not listed                                                |

## LSPosed Scope

Enable the module in LSPosed for:
- `com.android.launcher`
- `com.coloros.assistantscreen`
- `com.nearme.instant.card`
- `com.oplus.pantanal.ums`
- `com.coloros.digitalwellbeing`
- `com.coloros.calculator` / `com.oneplus.calculator`

(`com.android.systemui` is intentionally excluded for safety.)

Clock, Weather, and Wallet don't need LSPosed hooks. Digital Wellbeing and Calculator are listed because they need hooks to work reliably, even though they're optional for the app as a whole.

## Features

- **Quick Glance ↔ OnePlus Shelf Switcher:** Makes ColorOS Quick Glance available in place of the OnePlus Shelf.
- **CN + Global Widget Catalog Manager (UMS):** 
  - Easy guided setup with a **Setup Assistant**
  - Automatic Stock Global backup & 1-tap **Revert to Stock**
  - Searchable **Widget Manager** to show/hide or rename any UMS (`com.oplus.pantanal.ums`) widget
  - One-tap **Hide Broken CN Widgets** & **Translate CN Names** presets
  - Shareable JSON **Export / Import** widget packs
- **Runtime Widget Fixes (LSPosed + DexKit):**
  - **Screen Time Fix:** Fixes Screen Time widget not loading.
  - **AI Daily Brief English Bypass:** Makes the AI Daily Brief widget show in English
  - **Calculator Currency Converter Fix:** Bypasses the `isOversea` gate & unsupported SIM MCC crash (resolved dynamically with DexKit)
- **One-Tap Root Patches:**
  - Restore Weather Clock 2×2 & 2×4 **Edit widget** (light-effect background settings)
  - Restore hidden **AI Daily Brief 2×1** home screen widget
  - Patch **Wallet CN Lock Screen Data Usage** (`com.finshell.wallet`)

## Screenshots

 
 <img src="screenshots/1tweaks.jpg" alt="Tweaks screen" width="210"> <img src="screenshots/2about.jpg" alt="About screen" width="210"> <img src="screenshots/4setupwizard.jpg" alt="Setup Assistant warning" width="161"> <img src="screenshots/3compatibility.jpg" alt="Compatibility legend" width="153"> <img src="screenshots/5widgetdemo.jpg" alt="Widget demo" width="208"> <img src="screenshots/6lockscreenwidgetdemo.jpg" alt="Lock screen widget demo" width="208">
 
## Building

```bash
./gradlew assembleDebug
```

## Reporting issues

Open an issue on GitHub and include:
- Phone model and full build version (Settings > About phone)
- Launcher and UMS versions from the Compatibility screen
- The status shown for each dependency
- The Diagnostics export, if you can make one

## AI assistance

I used AI for this project imma admit it, but without it this wouldn't have been possible. I tested and reviewed everything on my own OnePlus phone. If that bothers you, the source is right there to audit.

## License

This project is licensed under the GNU General Public License v3.0. See the [LICENSE](LICENSE) file for details.


