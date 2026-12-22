# YAWL

Yet Another Wireless Library, for Gen5W head units running [NEMESIS](https://github.com/xwtk/hmg_nemesis). One repository, two
packages:

| | Package | What it does |
|---|---|---|
| <img src="yawl-wireless/icon.svg" width="64" alt=""> | **YAWL Wireless** (`yawl.wireless`) | Wireless CarPlay and Android Auto through the car's own apps. Turn-by-turn on the cluster and head-up display, and display sizes, are switches. |
| <img src="yawl-ev/icon.svg" width="64" alt=""> | **YAWL EV** (`yawl.ev`) | Adds an electric car to it: Google Maps and Apple Maps get the battery, range, plugs and energy use, to plan charging stops and show the battery on arrival. Needs YAWL Wireless. |

A petrol or hybrid car needs only the first one.

**Test builds.** Made for factory build 260903 and run on one car so far, a 2022 Ioniq 5 (USA). Other factory builds have not been
tried.

## Install

1. Needs NEMESIS 1.17.4 or later. Uninstall the separate projection packages first; NEMESIS names any that are in the way.
2. Take both zips from one release, put them on a USB stick and install YAWL Wireless, then YAWL EV.
3. Let the head unit restart.

Nothing on `/system` is changed: NEMESIS LivePatch lays the changes over the factory files, and uninstalling gives the factory
ones back. Uninstall YAWL EV before YAWL Wireless.

The logs (YAWL Wireless, Logs, Copy to USB) hold phone names, Bluetooth addresses, song titles and places. Look at who you send
them to.

## Build

`bash tools/build-all.sh` builds and tests both packages, with one version number, into `out/`. Run it in Git Bash on Windows (Linux
should work too, not tried yet). It needs Docker, Google's `r8.jar` (`R8=`) and a checkout of NEMESIS beside this one (`NEMESIS=`).

| Folder | What is in it |
|---|---|
| `yawl-wireless/app`, `yawl-ev/app` | the two apps |
| `yawl-wireless/daemon` | the service that decides about connections, keeps the hotspot and writes the log |
| `yawl-*/hooks` | our code that runs inside the factory apps, with stand-ins to compile it against |
| `yawl-*/pkg` | what goes on the car: scripts, settings, and the finished changes to the factory's files |
| `shared` | names both packages agree on |
| `tests` | tests that run on the PC |

**Not everything is here.** The finished changes in `yawl-*/pkg` (`files/porter`, `files/ev-*`, `files/libyawlev.so` and `bin/cplib`) are made from sources
that hold factory code, so those sources are not published. A change to the apps, the service or the scripts is in the next build; a
change to `yawl-*/hooks` is compiled and tested here, but reaches the packages only when the maintainer makes those files again.

## Licence

YAWL is copyright (C) 2026 Alex Kozler. It is free software under the [GNU Affero General Public License, version 3](LICENSE)
(AGPL-3.0), and comes without any warranty. The licence covers YAWL's own work and the code it took from NEMESIS, not the car maker's
software.

## Credits

YAWL was made with a lot of other people's work open next to it. This is the whole list, with no line drawn between camps: what is in
here, what taught us something, and what we only read.

### Code in YAWL that came from others

- **[NEMESIS](https://github.com/xwtk/hmg_nemesis)** by xwtk, JacobPantuso and its contributors (AGPL-3.0). YAWL runs on it, and the
  pages of both apps are NEMESIS Manager's interface code, changed to fit.

### Learned from

Ideas, message layouts and how the car behaves, written again for YAWL. Our sources were compared with theirs by script: no code matched
beyond everyday one-liners and the names of the car's own interfaces.

| Project | Licence | What YAWL owes it |
|---|---|---|
| [wireless.projection](https://github.com/xwtk/wireless.projection) and [projection.wifi-recovery](https://github.com/xwtk/projection.wifi-recovery) (NEMESIS) | AGPL-3.0 | what wireless projection needs on these units: the features to switch on, the hotspot, its firewall, and getting it back after Wi-Fi was used |
| [projection.carplay-aa](https://github.com/xwtk/projection.carplay-aa) (NEMESIS) | AGPL-3.0 | which faults of the factory's CarPlay and Android Auto need fixing, and dropping Bluetooth music while Android Auto runs |
| [projection.turn-by-turn](https://github.com/xwtk/projection.turn-by-turn) (NEMESIS) | AGPL-3.0 | what the cluster draws for a phone's route, the car's own turn pictures near a turn, rounded distances, giving the cluster back when the route ends (it learned some of that from [HMG_Phone_Projection_TBT](https://github.com/ch0iiih/HMG_Phone_Projection_TBT)) |
| [asurada.wired-carplay-aa-tbt](https://github.com/asvrada/asurada.wired-carplay-aa-tbt) by asvrada, built on the one above | AGPL-3.0 | the message that takes the last arrow off the cluster when the phone's route ends, found and first tried on their own car |
| [enhanced.projection](https://github.com/xwtk/enhanced.projection) (NEMESIS) | AGPL-3.0 | which switches and status an owner needs |
| [projection.ev-routing](https://github.com/xwtk/projection.ev-routing) (NEMESIS, from E-GMP CarPlay EV Routing) | GPL-3.0 | the battery, plug and charging messages Apple Maps takes (it credits [evmaps](https://github.com/augard/evmaps) for part of their layout) |
| [hmgapi-wireless-cp-aa](https://github.com/Open-HMG/hmgapi-wireless-cp-aa) (HMG-API) | AGPL-3.0 | the order in which wireless CarPlay starts, waiting longer for its picture, Now Playing and calls without a cable, and several crashes to fix |
| [HMG-API](https://github.com/Open-HMG/HMG-API) | AGPL-3.0 | checking the hotspot again when the car wakes |
| [projection-ev-routing](https://github.com/Open-HMG/projection-ev-routing) (HMG-API) and [egmp-aa-ev-feat](https://github.com/willemcvu/egmp-aa-ev-feat), which it grew from | AGPL-3.0; none given | the energy message Google Maps takes, and what its numbers mean |
| [HMG Leafia Plus](https://github.com/VysseCodes/HMG-Leafia-Plus) | GPL-3.0 | keeping the car's speed-limit and camera warnings while the phone guides |
| [gen5w-Evergreen](https://github.com/zpoon/gen5w-Evergreen) | GPL-3.0 | warming the battery only when the car's own setting for it is on, and drive logs on a stick |
| [ccnc-gen5w](https://github.com/JacobPantuso/ccnc-gen5w) | MIT | opening CarPlay by itself |
| [seltos-convenience-suite](https://github.com/nococn/seltos-convenience-suite) | see its notice | the same, and waiting for the reversing camera |
| [aa-proxy-rs](https://github.com/aa-proxy/aa-proxy-rs) | GPL-2.0 | the layout of an electric car's energy model for Android Auto |
| [open-android-auto](https://github.com/mrmees/open-android-auto) | GPL-3.0 | names and versions of Android Auto's messages |
| [steelbrain/carplay](https://github.com/steelbrain/carplay) | MIT | how a car asks an iPhone on its Wi-Fi to start CarPlay |
| [wheelplay-go](https://github.com/yuhuan417/wheelplay-go) | GPL-3.0 | what a CarPlay hotspot tells the iPhone about itself |

### Also read

Looked at to compare, nothing taken: [projection.carplay-ultra](https://github.com/xwtk/projection.carplay-ultra) and
[projection-tools](https://github.com/xwtk/projection-tools), [hmg-seogaemo](https://github.com/seogaemo/hmg-seogaemo),
[hmgapi-car-sound](https://github.com/AwsomeFox/hmgapi-car-sound), [light-vibes](https://github.com/ferretfritter/light-vibes),
[Gen5WBootThemes](https://github.com/DVWburner/Gen5WBootThemes), [gen5w-audio-shortcuts](https://github.com/nmz787/gen5w-audio-shortcuts),
[gen5w-emu](https://github.com/gen5w-tools/gen5w-emu), [mib2q-carplay-rgi](https://github.com/luka-dev/mib2q-carplay-rgi),
[nbt-android-auto](https://github.com/JayJay3071/nbt-android-auto), [hypercar](https://github.com/fw867/hypercar) and
[TheCarLauncher](https://github.com/LazarC11/TheCarLauncher).

Something missing or wrong? Open an issue and it gets fixed.
