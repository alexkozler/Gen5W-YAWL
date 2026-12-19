# YAWL

Yet Another Wireless Library, for Gen5W head units running [NEMESIS](https://github.com/xwtk/hmg_nemesis). One repository, two
packages:

| | Package | What it does |
|---|---|---|
| <img src="yawl-wireless/icon.svg" width="64" alt=""> | **YAWL Wireless** (`yawl.wireless`) | Wireless CarPlay and Android Auto through the car's own apps. Turn-by-turn on the cluster and head-up display, and display sizes, are switches. |
| <img src="yawl-ev/icon.svg" width="64" alt=""> | **YAWL EV** (`yawl.ev`) | Adds an electric car to it: the phones get the battery level and range, and Google Maps shows the battery on arrival. Needs YAWL Wireless. |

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

**Not everything is here.** The finished changes in `yawl-*/pkg` (`files/porter`, `files/ev-*` and `bin/cplib`) are made from sources
that hold factory code, so those sources are not published. A change to the apps, the service or the scripts is in the next build; a
change to `yawl-*/hooks` is compiled and tested here, but reaches the packages only when the maintainer makes those files again.
