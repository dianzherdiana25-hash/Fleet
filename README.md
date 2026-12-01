# Fleet — unlimited AI slots in one app

Fleet keeps many accounts of web AI services (Muse, Claude, Gemini, Google
AI Studio, Antigravity — or any site via a custom slot) in one small Android
app. Every slot has its own isolated browser profile, so logins stay fully
separate and persist across app updates.

Slots are **data, not components**: you can add as many as you want. A pool
of runner processes hosts the slots you open; a slot's login data belongs to
the slot itself, never to the process, so logins are never touched when
runners rotate.

## Highlights

- **Unlimited slots** for Muse, Claude, Gemini, AI Studio, Antigravity, or
  any custom URL.
- **Gesture-only navigation** — no bars, no panels. The web app gets the
  whole screen.
- **Auto-sleep**: idle slots release their RAM after 90 seconds and wake
  with the login intact. A slot that is still generating is never slept.
- **Edge signals**: a thin ribbon on the screen edge breathes while an
  answer is generating and pulses green when it completes (red on a usage
  limit page); position ticks show where you are while switching.
- **Haptic language**: two short taps = answer done, one long buzz = usage
  limit page, three quick = repeated crashes, one tiny tick = an edge drag
  has grabbed.
- **Watch layer**: open YouTube in a fullscreen layer *over* the still
  running AI page while you wait for an answer.
- **Cache warming (±3)**: the three neighbouring slots on each side are
  preloaded in the background so switching feels instant.
- **Shared board** for moving text between slots, per-slot cache trim
  (keeps the login), a slot trash with 7-day restore, rename / reorder,
  four accent themes, and a customisable gesture map.

## The interface (design v5, shipped in v1.3)

- **Inter** everywhere, in four weights, with a strict three-size type
  scale.
- **Official service logos** (from Simple Icons) on tiles tinted with each
  brand's colour, so a service is recognised before its name is read.
- **Fleet ring**: the list opens with a status ring — signed-in (green),
  sleeping (violet), signed-out (grey) — with the signed-in count in the
  middle.
- **Super-cards**: slots of one service live in a single card with hairline
  dividers; each row carries a small status pill badge.
- **Floating pill** for the three global actions (+ Slot, Board, Settings).
- **Bottom sheets** for adding a slot (a 3×2 logo grid) and for the
  in-slot menu (grouped: Navigate / This slot).
- **Identity chip**: on entering a slot, a small floating chip shows its
  logo, name and status for ~1.4 s, then leaves the screen to the page.

## Gestures

| Gesture | Default action |
|---|---|
| Drag from the left/right screen edge (28 dp handle) | Switch slot — the page follows your finger; release past ¼ of the screen to switch |
| Flick left / right anywhere | Switch slot (previous / next of the same service) |
| Flick down from the top edge | Open the slot list |
| Flick up from the bottom edge | Slot menu (bottom sheet) |
| Two-finger swipe down | Shared Board |
| Double-tap the top edge | Reload page |

Every gesture can be reassigned in Settings → Gestures; assigning a
gesture that another action uses swaps the two. In the watch layer, flick
down from the top edge (or press Back) to return to your AI page.

## Requirements

Android 8.0 (API 26) or newer. On Xiaomi/HyperOS, lock the app in Recents
and set its battery mode to "No restrictions" (see Settings → Keep-alive
tips inside the app).

## How it works

- `slots.txt` in the app's private storage is the registry: one line per
  slot (`key|service|label|home`). Keys are `s1`, `s2`, … from a counter.
- The manifest declares 200 runner activities (`R0`…`R199`, each in its
  own process `:r0`…`:r199`) and 200 warm-up services (`S0`…`S199`).
  Declared-but-unused runners cost no RAM.
- A slot's WebView data directory is named after the **slot**
  (`app_webview_slot_<key>`), not the runner. Opening a slot assigns it a
  runner (least-recently-used when the pool is busy); if the runner hosted
  another slot before, background processes are killed and the launch is
  delayed ~450 ms, because a WebView data-directory suffix is fixed per
  process.
- A per-runner warm-up service loads the slot's home page in a throwaway
  WebView inside the same process, warming the network cache and cookies.
- Generation state is probed from the page every 4 s (stop-button /
  "Stop generating" / limit phrases) and drives the ribbon, the haptics
  and the warming hand-off.
- Updates never wipe logins: the package name and the signing key never
  change. Logins are lost only on uninstall or a manual data clear —
  always install over the previous version, never uninstall first.

## Building

Requirements: JDK 17, Android SDK platform 34 + build-tools 34.0.0,
`curl`, `python3` + `pip` (only for the one-time asset fetch).

```sh
./fetch-assets.sh   # downloads Inter + renders the service logos into assets/
export JAVA_HOME=/path/to/jdk17
export ANDROID_SDK_ROOT=$HOME/android-sdk   # optional; default shown
./build.sh          # produces Fleet.apk
```

`build.sh` is a plain `javac` → `d8` → `aapt` → `zipalign` → `apksigner`
chain; no Gradle is required. Binary assets are deliberately not committed
(fonts and brand logos are third-party binaries); `fetch-assets.sh`
reproduces them exactly from Google Fonts and Simple Icons.

### Signing

If no keystore exists, `build.sh` generates one at
`~/.fleet-release.keystore` (password `android`, for local builds only).
Set `KEYSTORE=/path/to/your.keystore` to use your own. **For any build
you distribute, create one dedicated release key and keep it forever** —
Android refuses to install an update signed with a different key, and
Play Protect treats a consistent signing identity far better than the
shared debug key. Play Protect may still scan the first install of any
sideloaded APK once; that is standard for apps outside Play Store.

## Notes & limitations

- Fleet is a browser container. You sign in to third-party services with
  your own accounts, under those services' terms.
- Google sign-in inside a WebView can be refused by Google on some
  accounts ("This browser or app may not be secure"). Services with their
  own email/username login are unaffected.
- The watch layer keeps the AI page alive underneath, but leaving the app
  pauses the video's audio (a WebView platform limit).
- Logins live in the app's private storage on your device only. Nothing is
  uploaded anywhere. Uninstalling the app deletes all slot logins.

## Trademarks

Muse, Meta AI, Claude, Gemini, Google, AI Studio, Antigravity and
YouTube names and logos are trademarks of their respective owners. Fleet
uses them only to identify the service each slot opens (nominative use);
Fleet is not affiliated with or endorsed by any of them. Logo artwork
comes from Simple Icons (CC0); the Inter typeface is licensed under the
SIL Open Font License.

## License

MIT — see [LICENSE](LICENSE). © 2026 Dian Herdiana.
