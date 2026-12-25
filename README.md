# Epsilon

**Stream your PC's games and desktop to Android, with a bitrate that follows your connection while you play.**

Epsilon is a modified version of [Artemis](https://github.com/ClassicOldSong/moonlight-android) (ClassicOldSong), which
is a fork of [Moonlight](https://github.com/moonlight-stream/moonlight-android). **Modified by pocasolta (2026).** Free
software under the GNU GPL v3, with no warranty.

**[⬇ Download the latest APK](../../releases/latest)** · [Install](#install) · [Español](#español) ·
[Credits](#credits) · [Tested on](#tested-on) · [All changes](CHANGES-pocasolta.md)

> [!IMPORTANT]
> Live and automatic bitrate need the PC to run **[Apollo (pocasolta build)](https://github.com/pocasolta01/apollo-pocasolta)**
> with an NVIDIA GPU (NVENC). With any other Apollo or Sunshine, Epsilon streams like Artemis at the bitrate set in
> Settings.

## What you get over Artemis

- **Change the bitrate mid-stream.** Press Back during a stream → Quick Menu → **Bitrate**: a slider from 1 to 150 Mbps.
  The PC applies it in about 0.2 s, with no new stream, no black screen and no key frame.
- **Automatic bitrate**, on by default. Checked every second:
  - **cuts fast** on lost frames, a rising or spiking round-trip time (RTT), a frozen picture, or a rise in packets
    that error correction (FEC) has to rebuild;
  - **climbs slowly**, and only while the picture really uses the bitrate (a still desktop doesn't push it up);
  - **recovers** after a passing bad moment: one delay spike is cut once, and short delay blips don't hold it down;
  - never above the bitrate in Settings (the slider in the stream is that same maximum), and never below 2 Mbps
    (3.4 Mbps at 120 fps).
- **Choose what it protects:** prefer latency (the default), balanced, or prefer visual quality, with the bitrate and the
  most delay to expect from each. In Settings or during the stream.
- **Remembers each network.** It learns a starting bitrate for the home LAN, each Wi-Fi network and mobile data, also
  when Tailscale or another VPN is on.
- **Cuts get through a full link.** Connections to the PC are opened in advance, so a cut goes out at once even when
  the video has filled the connection.
- **Frame timing:** at most one frame goes out per screen refresh, so frames no longer replace each other before you see
  them, and the picture never jumps back. On Android 15+ the overlay shows the frames really seen and their delay.
  Optional: a **smoothing buffer** for connections where the picture arrives in bursts (off by default; it adds delay),
  and "One screen refresh per frame" (Android 13+).
- **A frozen decoder restarts by itself**, and **bigger packets through a VPN** such as Tailscale: 1184 bytes instead of
  1024, so fewer packets per frame.
- **Profiles follow your main settings:** a profile keeps only what you changed in it. Those settings are marked, and
  one tap takes them back to the main ones.
- **Settings that explain themselves:** the main lists say under each choice what it changes and what it costs, from what was measured
  or what the code does (English and Spanish; other languages show the new lines in English).
- **Overlay line:** `Bitrate: auto 25 Mbps` / `manual` / `fixed`.
- **Newer Moonlight core and fixes:** moonlight-common-c from December 2026 (faster FEC repair on ARM, better recovery
  after lost frames, about 40 race and crash fixes), plus 10 fixes from Moonlight for Android: rumble on new Android,
  Xbox Series pads, Android 16.1 keyboard capture, new key codes, no video producer throttling on Android 17, H.264
  handling, controller LED and picture-in-picture crash fixes.
- **First-run setup screen** on a new install: what Epsilon adds, then resolution, frame rate and automatic bitrate.
- **Native full screen on a virtual display by default:** the device's own resolution and its top refresh rate (up to
  120 Hz); the PC makes a screen the shape of your device, so no black bars.
- **A bitrate limit that fits the screen by default:** 50 Mbps at 1080p, up to 80 Mbps from 1440p. Automatic bitrate
  stays under it.
- **Its own app** (`com.pocasolta.epsilon`): installs beside Moonlight and Artemis. Settings → About → **Check for
  updates** installs new releases from this page (SHA-256 checked). Updating keeps your settings.
- **Everything Artemis has stays:** virtual display with Apollo, custom resolutions, touch and mouse modes, server
  commands, clipboard sync and the rest ([Artemis's list](https://github.com/ClassicOldSong/moonlight-android#features)).

## Future plans

Not built yet. Each one is measured on real devices and kept only if it helps.

- **Fewer lost frames at high refresh rates** on phones and tablets that slow their processor down during a stream (see limits).
- **Tweaks for mid-range phones** (from DerFlacco's work): async decoding, thread priorities. Only where tests show a gain.

## Install

1. On the phone, download `Epsilon-<version>.apk` from [Releases](../../releases/latest) and open it. Android asks once
   to allow installs from your browser or file app.
2. Android phones and tablets, 64-bit ARM (arm64). It installs beside Moonlight and Artemis.
3. Pair it with your PC as in Moonlight: tap the PC, then type the PIN in the Apollo web page on the PC.
4. For live and automatic bitrate, install [Apollo (pocasolta build)](https://github.com/pocasolta01/apollo-pocasolta)
   on the PC. In Apollo's web page → Clients, give the new device "Launch Apps".

**Updates:** Settings → About → **Check for updates**. It checks only when you tap it; Android asks before installing.

## Español

**Epsilon** es una versión modificada de Artemis (y de Moonlight) **por pocasolta (2026)**: la tasa de bits cambia
durante la partida, a mano o automáticamente según la conexión. Necesita
[Apollo (pocasolta build)](https://github.com/pocasolta01/apollo-pocasolta) en el PC, con una gráfica NVIDIA; con otro
Apollo o Sunshine funciona como Artemis, con la tasa fija de Ajustes.

**Instalar:** en el móvil, descarga `Epsilon-<versión>.apk` de [Releases](../../releases/latest) y ábrelo (Android pide
una vez permitir instalar desde el navegador o la app de archivos). Android arm64; se instala junto a Moonlight y
Artemis. Empareja con el PC como en Moonlight (PIN en la página web de Apollo del PC) y, en Apollo → Clients, da al
dispositivo "Launch Apps".

**Actualizar:** Ajustes → Acerca de → **Buscar actualizaciones**. Solo busca cuando lo tocas; Android pregunta antes de
instalar.

**Tasa de bits:** atrás durante la sesión → menú rápido → **Bitrate** (deslizador o "Automático"). La automática viene
activada, nunca pasa de la tasa de Ajustes y se recupera tras un mal momento de la conexión. Puedes elegir qué
prioriza: menos latencia, equilibrado o más calidad de imagen.

## Credits

Epsilon stands on other people's work. For each feature, who made what:

| Feature | Original work by pocasolta | Code or idea from (licence) |
|---|---|---|
| The app itself | Name, icon, package, update check, settings | [Artemis](https://github.com/ClassicOldSong/moonlight-android) by ClassicOldSong ([GPL-3.0](https://github.com/ClassicOldSong/moonlight-android/blob/moonlight-noir/LICENSE.txt)), a fork of [Moonlight for Android](https://github.com/moonlight-stream/moonlight-android) by Cameron Gutman and the Moonlight Game Streaming Project ([GPL-3.0](https://github.com/moonlight-stream/moonlight-android/blob/master/LICENSE.txt)) |
| Live bitrate slider and overlay | Design and code (client side) | Talks to the `/bitrate` endpoint from [Vibepollo](https://github.com/Nonary/Vibepollo) (Nonary; endpoint by AsafMah, [PR #273](https://github.com/Nonary/Vibepollo/pull/273); [GPL-3.0](https://github.com/Nonary/Vibepollo/blob/master/LICENSE)) |
| Automatic bitrate controller | Design and code: RTT rise and spike cuts, frozen-picture detection, FEC signal against each stream's own baseline, climbing only while the link carries the bitrate, cuts to the measured rate, connections opened in advance, tuning from real tests | Starting rules (loss thresholds, 1 s loop, cooldown, newest value wins) adapted from [Moonlight V+](https://github.com/qiin2333/moonlight-vplus) (qiin2333, [GPL-3.0](https://github.com/qiin2333/moonlight-vplus/blob/master/LICENSE.txt)); rewritten, no code copied |
| Starting bitrate per network | Network key that sees through a VPN (route + real Wi-Fi, Ethernet or mobile network) | Idea and gateway + DNS fingerprint from [Diana](https://github.com/elestopa/moonlight-android) (elestopa, [GPL-3.0](https://github.com/elestopa/moonlight-android/blob/moonlight-noir/LICENSE.txt)); rewritten |
| One refresh per frame, decoder restart, VPN packet size | Rewritten for Epsilon, with a frame counter of its own | Idea and setting name from [Diana](https://github.com/elestopa/moonlight-android) (elestopa, [GPL-3.0](https://github.com/elestopa/moonlight-android/blob/moonlight-noir/LICENSE.txt)), commits c92eed29, 90190908 and 66bc7031 |
| Bitrate in the PC's units | Mirrors the PC's own start-up arithmetic on the phone | Formula from [Sunshine](https://github.com/LizardByte/Sunshine)'s `rtsp.cpp` (LizardByte, [GPL-3.0](https://github.com/LizardByte/Sunshine/blob/master/LICENSE)) |
| FEC repair counters | Counting rebuilt and lost video packets | Added to [moonlight-common-c](https://github.com/moonlight-stream/moonlight-common-c) (Moonlight Game Streaming Project, [GPL-3.0](https://github.com/moonlight-stream/moonlight-common-c/blob/master/LICENSE.txt)), whose stats API it fills |
| Newer moonlight-common-c | Rebase and JNI glue | Upstream moonlight-common-c (Cameron Gutman and contributors); Artemis's Apollo extensions by ClassicOldSong, re-applied |
| Fixes from Moonlight for Android | Picking them and merging by hand into Artemis's code | Cameron Gutman (8 fixes), Etienne Haarsma (Xbox Series pads), T2Fat2Fly (rumble), in [moonlight-android](https://github.com/moonlight-stream/moonlight-android) |
| Testing | All tests below, on real devices and an emulator | |

Each changed file is marked with `pocasolta:` comments; the full list with dates is in
[`CHANGES-pocasolta.md`](CHANGES-pocasolta.md). Thank you to all of them.

**How it was made:** code written with an AI assistant (Claude, by Anthropic), directed, reviewed and tested on
real devices by pocasolta.

## Tested on

Tests by pocasolta, December 2026, Epsilon builds 3 to 16 with Apollo (pocasolta build) 2 to 5.

**Equipment**

| Device | Role | Screen / stream | Network |
|---|---|---|---|
| Gaming PC, Windows 11, NVIDIA RTX 5080 | Host: Apollo (pocasolta build), NVENC HEVC | Virtual display shaped like each device | 2.5 GbE wired |
| Samsung Galaxy S26 Ultra | Main phone | 3120×1440 @ 120 fps, HEVC, up to 80 Mbps | Wi-Fi 7, mobile data |
| Samsung Galaxy Tab S10 Ultra | Tablet | Its full screen size @ 120 fps, HEVC, 60 Mbps | Wi-Fi |
| Samsung Galaxy A16 | Budget test phone | 2340×1080 @ 90 fps | Wi-Fi 5, 1×1 (5 GHz) |
| Android emulator (1280×720) | Throttled-link and multi-device tests | 1280×720 @ 60 fps, HEVC | Emulated LAN and mobile |
| UniFi Dream Router 7 + Express 7 (wired backhaul) | Home network | Wi-Fi 7 on 5 GHz and 6 GHz | 2.5 GbE between PC and access point |
| Xbox Wireless Controller | Rumble test | Bluetooth to the S26 Ultra | |

**Results**

| Test | Device and network | Result |
|---|---|---|
| Home Wi-Fi, game-like motion 90 s | S26 Ultra, LAN | **120 fps, ~72 Mbps, 0 frames lost**, RTT 2–5 ms |
| Home Wi-Fi, game-like motion 90 s | A16, LAN, Wi-Fi 5 | **90 fps, ~28 Mbps, 0 frames lost**, RTT 3–10 ms (1–3 slow decodes a second: the phone's limit) |
| Wi-Fi through Tailscale, motion | S26 Ultra | Auto climbed from its 20–27 Mbps start to **80 Mbps in ~44 s**, RTT 25–28 ms, 0 loss |
| Still desktop | S26 Ultra, A16 | Auto **holds** (no free climb on a still picture) |
| Mobile data through Tailscale, game-like motion 90 s | S26 Ultra | **0 frames lost.** RTT spike to 394 ms → cut to the measured rate (10 → 4.7 → 3.3 Mbps), sent in 0 ms; RTT back to ~60 ms in ~2 s, then climbed again to ~9 Mbps |
| Mobile data through Tailscale, moving picture 130 s (build 13) | S26 Ultra | RTT spike to 383 ms → one cut (10 → 5.8 Mbps), climbing again after ~7 s; 4.9 to 8.5 Mbps for the rest. 31 of 15 481 frames lost, all in one second |
| Wi-Fi through Tailscale, moving picture 90 s (build 13) | S26 Ultra | 20 → **71 Mbps** in ~45 s, one cut on real loss, RTT ~34 ms, 120 frames a second received |
| Mobile data, steady radio loss | S26 Ultra | FEC rebuilt 6–8.5 % of packets at every bitrate; the per-stream baseline ignored it: **no false cuts**, climbed to the 20 Mbps mobile limit in 36 s |
| Real mobile stall (early build) | S26 Ultra | RTT up to 1464 ms, one second at 86 % loss, 1.4 s freeze; picture back by itself in ~12 s. This test led to the stall and RTT-spike cuts |
| Guest Wi-Fi through Tailscale, motion 95 s | A16, 1080p | **0 frames lost, 0 FEC**, ~60 fps; small RTT rises (27 → 47–55 ms) gave a 6–8 Mbps sawtooth under the 10 Mbps limit |
| Manual slider | S26 Ultra, Tailscale | 10 → 50 Mbps in **181 ms**, 50 → 5 Mbps in **160 ms**; no key frame, 0 lost, largest frame gap ≤ 51 ms |
| Live changes on the encoder | Emulator, 2 streams | **59 changes, none with a reset or key frame**; the PC answered in 6–29 ms |
| Bandwidth cap 4 and 6 Mbps | Emulator, mobile path | Frozen picture seen in 2–4 s, cut to the 2 Mbps floor in 15 s; picture back 1 s after the cap was lifted (see limits) |
| Virtual display, no black bars | A16 (2340×1080), S26 Ultra (3120×1440) | Full screen, **no bars** with native resolution and a virtual display |
| Picture-in-picture | A16 | Home → floating window, the stream keeps playing; back to full screen in the same session |
| Controller rumble | S26 Ultra + Xbox Wireless Controller | **Felt** (strong, weak and both motors) |
| Two devices, one extended desktop | A16 + emulator | One 3620×1080 Windows desktop; a window shows half on each device; either can leave first |
| Public release from this page | A16 | APK and Windows zip SHA-256 matched; installed beside another copy; native stream with no bars, 0 lost, RTT 2–11 ms; "Check for updates": up to date |
| Every stream setting, moving picture, 120 fps (builds 14 and 15) | S26 Ultra (103 streams), Tab S10 Ultra (105 streams) | S26: 107–116 frames a second seen on default settings, 19–28 ms from arriving to being seen. Tab S10 Ultra: 91–107 with build 14, 104–109 with build 15's Automatic "One screen refresh per frame" |
| 50 starts in a row from a game's shortcut (build 15) | A16 | 50 of 50 connected |
| Warp Drive with a fixed bitrate, 720p60, 15 Mbps (builds 15 and 16) | Emulator | Build 15 fell from 12.7 to 6.8 Mbps about 5 s in; build 16 stays at 13 Mbps, and Warp 2 too |
| Warp against Default, delay inside the phone, one recorded 120 fps stream replayed (test build of 15) | S26 Ultra, 4 rounds | From arriving to seen: Default 20 ms, Warp Drive 17 ms, Warp 2 16 ms, with the PC sending the normal 120 frames a second |
| Forced decoder failure (build 15) | Tab S10 Ultra | 15 frames lost, then the stream carried on |
| Unit tests for the new code | PC | 92 of 92 pass (update check 4, connections 12, climb gate 13, FEC signal 18, bitrate rules 6, favour 6, PC units 4, first-run setup 6, frame timing 12, decoder restart 3, packet size 2, profiles 6) |

**Not tested yet:** the balanced and visual-quality choices on real mobile data, a real decoder freeze, two real phones or tablets on one extended desktop (tested with a phone and the emulator),
installing an update from inside the app, a real game (tests used a moving test page), HDR or AV1 with automatic
bitrate, keyboard capture.

**Known limits**

- Some devices lower their processor speed during a stream and then lose frames at high refresh rates, whatever the
  settings. Seen on the Galaxy A16 at 90 fps and the Galaxy Tab S10 Ultra at 120 fps. No fix yet.
- At 60 or 90 fps on a 120 Hz screen the picture arrives sooner but moves less evenly. "Allow refresh rate reduction" in
  Settings gives the steadier, slower way.
- "Video frame pacing" has three choices: Default, Warp Drive and Warp 2. The four others of Artemis 20.2.6 all played the
  same, so they are now one, "Default".
- After a cut, automatic bitrate can stay lower than the link needs for a while: when the connection's own delay rises
  for good, "prefer latency" waited ~20 s before climbing. On Wi-Fi it may cut on small RTT rises with no loss.
- "Prefer visual quality" accepts clearly more delay on a slow connection (around 5 Mbps).
- On the emulator, a hard bandwidth cap froze the picture until the cap was lifted, even at 2 Mbps (likely key frames
  too big for a shallow queue). Not seen on a phone so far.
- Epsilon assumes Apollo's default FEC (20 %). If you change `fec_percentage` on the PC, the bitrate shown is off by
  that much.

## Licence

GNU General Public License v3 ([`LICENSE.txt`](LICENSE.txt)), like Artemis and Moonlight. **No warranty.** Modified by
pocasolta (2026); every original copyright notice is kept. Source: this repository, and `epsilon-source.zip` in each
release. Questions about Epsilon go to this repository's issues, not to Artemis or Moonlight.

## Original README

Epsilon is built on Artemis: see [Artemis's own README](https://github.com/ClassicOldSong/moonlight-android#readme) for
everything it does, and [Moonlight for Android](https://github.com/moonlight-stream/moonlight-android#readme) for the
project it comes from. Their download links are for those apps, not Epsilon.
