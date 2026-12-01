# RomelsBrowser

An ultra-lightweight, barebone, modern Android TV & Fire TV web browser built from scratch in Kotlin with Jetpack Compose for TV and Android's built-in System `WebView`.

## Highlights

- **Ultra-Lightweight Footprint:** Uses system `WebView`, `HttpURLConnection`, `org.json`, `ServerSocket`, and `SharedPreferences` — zero Chromium/Gecko/GMS bloat, R8 minification + resource shrinking enabled.
- **Fire OS 6 / Android 7.0+ Compatible:** `minSdk = 24`, `compileSdk = 36`, `targetSdk = 35`, and strict **ES5-only** injected JavaScript.
- **Minimal Dark TV UI:** Fullscreen `WebView` by default, centered start screen with pill search/URL bar, Favorites cards with monogram badges, and a clean Floating Overlay Bar (`Menu` or long-press `Back`).
- **Built-In Snappy Speed Mode (`0x` / `0.5x` / `1x`):**
  1. Compose UI uses `snap()` at `0x` (default) and half-duration tweens at `0.5x`.
  2. Window animations disabled (`@null`) with zero GPU blur overhead.
  3. In-page ES5 CSS boost removes sluggish webpage transitions & smooth-scroll lag.
- **TV Remote Virtual Cursor:** Smooth accelerating D-pad pointer, automatic edge scrolling, top-edge push to summon controls, real touch/click & TV keyboard focus dispatch, and hardware-accelerated fullscreen HTML5 video.
- **Pure Kotlin Adblocker + Phone QR Sync:** Supports hosts files, `||domain^` subdomain rules, URL patterns, `@@` exceptions, and cosmetic CSS element hiding. Subscribe to filter list URLs, paste raw rules directly in Settings, or scan a QR code on your phone to edit lists, rules, and favorites over local Wi-Fi.

---

## Remote Controls

| Key | Action |
| :--- | :--- |
| **D-Pad Arrows** | Move virtual cursor (accelerates when held, scrolls at screen edges) |
| **OK / Enter** | Click at cursor position (opens TV keyboard on text inputs) |
| **Menu** / **Long-Press Back** | Toggle Floating Overlay Bar while browsing |
| **Push Cursor to Top Edge** | Summon Floating Overlay Bar when scrolled to top |
| **Back** | Exit fullscreen video -> Close dialog/overlay -> History back -> Home -> Exit |
| **Long-Press OK on Favorite** | Rename, reorder, or delete favorite |

---

## GitHub Actions Automatic APK Builds & Releases

Every push to `main` or `v*` tag automatically runs unit tests and builds `assembleRelease` via [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml).

- On **any push to `main`**, the installable `.apk` is uploaded directly as an unzipped build artifact (`archive: false`).
- On **any `v*` tag** (e.g., `v1.0.0`), GitHub Actions automatically creates a **GitHub Release** with the `.apk` attached — giving you a direct URL you can enter straight into Fire TV's **Downloader** app.
- If signing secrets are not configured yet, the workflow automatically falls back to debug signing so your very first push still produces an installable APK.

### Enabling In-Place Updates (4 Optional GitHub Secrets)

To keep the same signing key across updates (so upgrading preserves your Favorites and Adblock lists without uninstalling first):

1. Generate a release keystore locally (one time):
   ```bash
   keytool -genkeypair -v \
     -keystore romelsbrowser-release.keystore \
     -alias romelsbrowser \
     -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Base64-encode the keystore:
   - **macOS:** `base64 -i romelsbrowser-release.keystore | pbcopy`
   - **Linux:** `base64 -w 0 romelsbrowser-release.keystore`
3. In your GitHub repository, go to **Settings -> Secrets and variables -> Actions -> New repository secret** and add these 4 secrets:
   - `KEYSTORE_BASE64`: The base64 string from step 2
   - `KEYSTORE_PASSWORD`: Your keystore password
   - `KEY_ALIAS`: `romelsbrowser` (or the alias you chose)
   - `KEY_PASSWORD`: Your key password
4. Push a release tag to publish your signed APK:
   ```bash
   git add .
   git commit -m "Initial release"
   git push origin main
   git tag v1.0.0
   git push origin v1.0.0
   ```

---

## Local Development

Open `/obsidian-tv-browser` in Android Studio or build from the terminal with JDK 17+:

```bash
./gradlew test assembleDebug assembleRelease
```
