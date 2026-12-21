# Epsilon: changes in this modified version of Artemis

**Epsilon** is a **modified version of Artemis Android**, changed by **pocasolta** in December 2026.

- Artemis Android (Moonlight Noir): Copyright (C) ClassicOldSong and the Artemis contributors,
  <https://github.com/ClassicOldSong/moonlight-android>.
- Artemis is a fork of Moonlight for Android: Copyright (C) the Moonlight Game Streaming Project (Cameron Gutman and
  contributors), <https://github.com/moonlight-stream/moonlight-android>.
- moonlight-common-c: Copyright (C) the Moonlight Game Streaming Project and contributors,
  <https://github.com/moonlight-stream/moonlight-common-c>.

Like the originals, Epsilon is free software under the **GNU General Public License, version 3** (see `LICENSE.txt`).
It comes with **no warranty**. Every original copyright and licence notice is kept unchanged. Code changed by this
version is marked with `pocasolta:` or `Epsilon (pocasolta):` comments, and new classes are `Pocasolta*`.

Base: Artemis 20.2.6 (branch `moonlight-noir`, commit `c5cf27f4`). Version of this copy: see `versionName` in
`app/build.gradle` (20.2.6-pocasolta13 = Epsilon build 13; releases are tagged `v` + versionName, and the number after `pocasolta` is the versionCode the update check compares).

## What was changed, and when

| Date | Change |
|---|---|
| 2026-12-18 | Own app: package `com.pocasolta.epsilon` (installs beside Moonlight and Artemis), name and icon of its own (an original faceted crystal "ε", made by `tools/epsilon_icon.py`), arm64 only, own version numbers. Class names keep the `com.limelight` namespace. |
| 2026-12-18 | **Live bitrate.** In-stream menu (back during a stream) -> "Bitrate": a slider that changes the bitrate during the stream, and an "Automatic" switch. The stats overlay shows "Bitrate: auto / manual / fixed". Talks to the PC with `GET /bitrate?bitrate=<kbps>`, which needs an Apollo with that endpoint (the modified Apollo that comes with this app). Other hosts answer 404 and the stream simply stays at its fixed bitrate (one notice). |
| 2026-12-18 | **Automatic bitrate** (Settings -> "Automatic bitrate", under the bitrate settings; on by default): a controller checked every second (`utils/PocasoltaBitrate.java`) that cuts fast on frame loss, a rising round-trip time or a "poor connection" warning, and climbs slowly after clean seconds, never above the bitrate set in Settings, floor 2 Mbps. It remembers a starting bitrate per network (LAN, Tailscale, Wi-Fi network by a hash of gateway + DNS, mobile data). |
| 2026-12-19 | Bitrate calls on their own thread (newest value wins); hard cuts on round-trip spikes and on frame stalls. |
| 2026-12-19 | moonlight-common-c moved onto upstream master `97dd7dd` with Artemis's Apollo extensions re-applied (server commands, empty keep-awake payload); it now also counts recovered and lost video FEC packets (`src/RtpVideoQueue.c`). The JNI glue (`callbacks.c`, `simplejni.c`, `Android.mk`) was adapted. |
| 2026-12-19 | Automatic bitrate eases off when FEC starts rebuilding many packets, before frames drop (`utils/PocasoltaFecSignal.java`), measured against each stream's own baseline so steady radio loss doesn't cut the bitrate. |
| 2026-12-19 | Fixes taken from upstream Moonlight for Android (each commit says "cherry picked from"): rumble, Xbox Series controllers, H.264 SPS handling, producer throttling off on the video surface (compileSdk 37), new key codes, Android 16.1 keyboard capture, controller LED crash/ANR fixes, null checks, picture-in-picture crash. Robolectric 4.17. |
| 2026-12-19 | Automatic bitrate only climbs while the link really carries the target (`utils/PocasoltaClimbGate.java`); cuts reach the PC through a choked link on connections opened in advance (`utils/PocasoltaBitrateLink.java`); bitrate values in the same units Apollo uses for the stream start (`utils/PocasoltaHostRate.java`). |
| 2026-12-19 | Automatic bitrate remembers per PC whether it can change the bitrate live. A PC that can't (stock Sunshine or Apollo), or one never streamed from, starts at the bitrate in Settings like Moonlight; 5 s into the first stream the app asks the PC once, quietly, and the learned per-network start is used only from then on with PCs that answered. The "can't change the bitrate" notice shows once per PC. |
| 2026-12-19 | This file, the credit in `README.md`, and Settings -> "About Epsilon" (modified version, original authors, licence, no warranty). The in-app "Follow Update" link no longer points to a private update source. |
| 2026-12-19 | Settings -> About -> "Check for updates": reads the latest release of `github.com/pocasolta01/epsilon` (GitHub's public API, no token; only when tapped), and if its build number is higher downloads the APK (checked against GitHub's sha256) into an Android install session; Android asks before installing (`utils/EpsilonUpdate.java`, permission `REQUEST_INSTALL_PACKAGES`). "Source code and changes" links to the repository. Artemis's "Software update" and "Follow update" links (to Artemis, another app) removed. |
| 2026-12-19 | Build 11: package `com.pocasolta.epsilon` and signing key "pocasolta"; the new classes are `Pocasolta*`; the release key comes from `-PepsilonKey` (see below). "Check for updates" shows only in the `com.pocasolta.epsilon` package. The automatic-bitrate setting and what it learned are stored under new names, so they start from their defaults once. |
| 2026-12-19 | Build 12: one package only (`com.pocasolta.epsilon`; the build option for another package is gone) and "Check for updates" for everyone. Log tag `EPSABR`. **Defaults for a fresh install** (`utils/EpsilonSetup.java`): the device's native panel size in landscape (largest display mode), its highest refresh rate up to 120, "Use Virtual Display" on, automatic bitrate on with a ceiling of 50 Mbps up to 1920x1080, 80 Mbps from 2560x1440 and in proportion between (rounded to 5 Mbps; 2340x1080 -> 60). Changing the resolution in Settings sets the bitrate to that ceiling while automatic bitrate is on (Moonlight's formula when it is off). **First-run setup** (`EpsilonSetupActivity`, English and Spanish), only on a fresh install, never over existing settings: page 1 "What Epsilon adds", page 2 resolution, frame rate (the display's own rates) and automatic bitrate with its maximum; Skip keeps the defaults. |
| 2026-12-21 | **One screen refresh per frame** with Balanced pacing on Android 13 and later (`utils/PocasoltaVsyncTarget.java`; the idea and setting name come from Diana (elestopa/moonlight-android, GPLv3), commit c92eed29). The overlay and the log show the frames really shown and their delay (`utils/PocasoltaShownStats.java`). |
| 2026-12-21 | A decoder that silently stops is restarted (`utils/PocasoltaDecoderWatch.java`, after Diana 90190908); 1184-byte video packets through a VPN with an MTU of 1280 or more (after Diana 66bc7031). |
| 2026-12-21 | **"Auto bitrate: favour"**: prefer latency (default), balanced or prefer visual quality (`utils/PocasoltaFavour.java`), in Settings and in the in-stream Bitrate menu, which saves the choice. |
| 2026-12-21 | **Automatic bitrate recovers after a bad moment** (rules now in `utils/PocasoltaAutoRules.java`): trouble far below what the link was carrying holds the climbs for 10 s instead of 30-60; one delay spike is cut once while its queue drains; short delay blips no longer cut again and again; the FEC signal needs more rebuilt packets, not only a larger share. The floor is 28 kbit per frame per second (3.4 Mbps at 120 fps), never under 2 Mbps. Learned starting bitrates of older builds are dropped once. |
| 2026-12-21 | In-stream Bitrate menu: the slider is the bitrate in Settings (the metered one on a metered network), so it is the maximum of Automatic, or the fixed bitrate with Automatic off. It only moves by hand and is saved; the current bitrate has its own line. |
| 2026-12-21 | **Profiles follow the main settings**: a profile stores only what was changed in it (`profiles/ProfilePrefs.java`); changed settings are marked and can go back to main. Older profiles are converted once, with a copy of the old file. |

Unit tests for the new classes are in `app/src/test/java/com/limelight/utils/Pocasolta*Test.java`.

## Building

- JDK 17, Android SDK with platform 37 (compileSdk 37) and NDK 27.0.12077973. Put `sdk.dir=<your SDK path>` in
  `local.properties`.
- `gradlew assembleNonRoot_gameRelease` (Windows: `gradlew.bat`). The APK is in
  `app/build/outputs/apk/nonRoot_game/release/`.
- Signing: the release build is signed only when `-PepsilonKey=<path>\<name>.keystore` (or the environment variable
  `EPSILON_KEY`) names a keystore with `<name>.txt` beside it (lines `alias=` and `password=`). Otherwise the release APK is unsigned: sign it with your own key
  (`apksigner sign --ks <your keystore> <apk>`), or build `assembleNonRoot_gameDebug` (debug key, package
  `com.pocasolta.epsilon.debug`). An APK signed with another key can't update one signed with the author's key: uninstall
  first.
- Releases: tag `v<versionName>` (e.g. `v20.2.6-pocasolta11`), with one `.apk` asset; "Check for updates" reads the build
  number after `pocasolta` in the tag. The repository it reads is `EpsilonUpdate.REPO`;
  the package is always `com.pocasolta.epsilon`.
- `app/src/main/jni/moonlight-core/moonlight-common-c` is included as files (it has local commits that are not on
  any public server); its own `LICENSE.txt` is inside.
