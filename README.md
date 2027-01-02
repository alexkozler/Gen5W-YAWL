# YAWL

Yet Another Wireless Library, for Gen5W head units running [NEMESIS](https://github.com/xwtk/hmg_nemesis), is a mix of its own work and what all sorts of
other wireless CarPlay, Android Auto and EV projects figured out, brought together in one place. Much of what it does, somebody else worked out
first: the [credits](#credits) say who, and what YAWL owes them.

One repository, two packages:

| | Package | What it does |
|---|---|---|
| <img src="yawl-wireless/icon.svg" width="64" alt=""> | **YAWL Wireless** (`yawl.wireless`) | Wireless CarPlay and Android Auto through the car's own apps, with less delay in picture and sound. Turn-by-turn on the cluster and head-up display, H.265 and display sizes are switches. |
| <img src="yawl-ev/icon.svg" width="64" alt=""> | **YAWL EV** (`yawl.ev`) | Adds an electric car to it: Google Maps and Apple Maps get the battery, range, plugs and energy use, to plan charging stops and show the battery on arrival. Needs YAWL Wireless. |

A petrol or hybrid car needs only the first one.

What came with 0.5.10 to 0.5.17 is marked *new* below.

**Which car software it fits: 260206 or newer.** The car's settings show the software version; its last six digits count.

| Software | Where | |
|---|---|---|
| 260903 | USA, Canada | what YAWL is made on, in a 2022 Ioniq 5 (USA) |
| 260206, 260507, 261020 | USA, Canada | checked on a PC with the car's own files |
| 260902, 261103 | Korea | checked on a PC with the car's own files |
| 260415, 260430, 260729, 260907 | Brazil, India, Japan, Indonesia | checked on a PC with the car's own files |
| 260326 | Middle East | no: the change to the car's Android Auto app does not go on |
| before 260206 | everywhere | no: one or more of the changes to the car's apps do not go on |
| a newer one | | YAWL Wireless looks at the car's CarPlay library first and does not install over one it does not know |
| Europe, Russia, Turkey, Australia, New Zealand, China | | not possible: these cars run another system, without the apps YAWL works in |

Both packages name these versions, so NEMESIS Manager marks YAWL on any other, and its Store leaves it out there at first.

On versions other than 260903 one thing is missing: the distance bar beside a turn on the cluster moves as the factory has it.
SE head units get all of it in Android Auto too *new*: before 0.5.17 they kept its old version, without H.265 and YouTube. The battery in Google Maps works on all of these
versions *new*; before, it needed the library that most cars with 260903 have.

- [What YAWL Wireless changes](#what-yawl-wireless-changes)
- [What YAWL EV adds](#what-yawl-ev-adds)
- [What it leaves alone](#what-it-leaves-alone)
- [Install](#install)
- [Build](#build)
- [Licence](#licence)
- [Credits](#credits)

## What YAWL Wireless changes

Everything here is compared with the factory software. It works in the car's own CarPlay and Android Auto apps, not in new ones, so the car's
buttons, menus and Device Connections stay as they are.

### Connecting

| | Factory | With YAWL |
|---|---|---|
| Wireless CarPlay and Android Auto | switched off on many models | on, with the car's own hotspot |
| After a start | the phones' apps wait their turn in Android's start-up round | started as soon as Android and Bluetooth are up: Android Auto was connected 18 to 23 seconds after our service began, instead of 27 to 29 |
| Opening CarPlay | a tap each time | opens by itself for the first phone in Device Connections, the only one connected, or the one picked there (a switch) |
| An iPhone's icon in Device Connections | gone when the iPhone is not connected | stays while the iPhone is paired, and a tap starts CarPlay: it calls the phone if need be |
| Two phones | whichever comes last can end the other's session | the one on the screen stays; picking the other one switches, either way round |
| An Android phone while wireless CarPlay runs | thrown off Bluetooth | stays connected for its calls |
| Two phones on Bluetooth and an iPhone is tapped | nothing happens: the car keeps two at most | one of the two goes for it. The phone with hands-free stays, else the one that was on the screen |
| A tapped iPhone that does not come | no word, and Android Auto is gone | a message says why, and Android Auto comes back |
| An iPhone plugged in while Android Auto runs | CarPlay does not start | the car asks, with both names |
| An Android phone plugged in for the first time while Android Auto runs over Wi-Fi, also the very phone that runs it | Android Auto starts over the cable at once, and the wireless one ends | *new* the car asks first, and Android Auto goes on over Wi-Fi meanwhile. After *No* the phone only charges, until it is turned on in Device Connections |
| An iPhone plugged in while its own wireless CarPlay runs | the car waits for a second CarPlay, then cuts the USB port's power, and CarPlay ends | CarPlay goes on over Wi-Fi, and the cable charges |
| From Wi-Fi to the cable | no sure way for an iPhone; for Android Auto, end it and pick the phone again | plug the phone in, then **Switch to cable** on YAWL's Status page |
| An iPhone's cable comes out while Android Auto runs | the iPhone takes hands-free, and the car can call the Android phone over and over | hands-free goes back to the Android phone |
| The hotspot goes away under CarPlay or Android Auto | for Android Auto one try 3 seconds after the phone is lost, then nothing | Android Auto starts again as soon as the hotspot is back. So does CarPlay |
| A phone is ready for Android Auto before the hotspot is, as after a slow start | the car forgets it: nothing happens until its Bluetooth is turned off and on, or it is picked in the car | Android Auto starts as soon as the hotspot is there |
| A phone drops off Bluetooth while another one is on the screen over Wi-Fi | the car calls it over and over, about 5 seconds each time, for as long as it stays away | one call, then Bluetooth is free again; the phone can still be picked in Device Connections |
| Changing the driver profile | ends every session | a phone that is connected stays |
| A USB stick, hub or keyboard | can keep wireless Android Auto from starting | does not matter |

### The hotspot

- The car's hotspot is on from the start, and is looked at again when the car wakes up.
- It comes back after Wi-Fi was used, and after the car's Wi-Fi settings were closed (a switch).
- Wi-Fi that was left on before a restart no longer takes its place. Some cars bring that back at a start, and there is only one radio for both. It goes off once then, and
  Wi-Fi you turn on later stays on (the same switch).
- Its firewall lets in what CarPlay and Android Auto need, by rules of its own.
- An iPhone that joined the hotspot without Bluetooth is called by the car.
- An iPhone that joins the hotspot late is asked for CarPlay once it is there *new*. The car's own library does that only while no other iPhone is on the hotspot.
- Engineering Mode's network ADB uses the same addresses as the hotspot. The phones' data no longer goes there by mistake, and the app warns of it.

### Picture

- **Android Auto's picture goes straight to the video chip**, as CarPlay's does, and no longer through Android's own decoder: 10 to 12 ms a picture in the
  car, instead of about 48 ms (H.264). If the chip does not play along, it goes back to Android's way by itself.
- **The newest picture first.** In both, a picture that still waits for the screen gives way to a newer one, so less hangs behind the finger.
- **H.265** for CarPlay and Android Auto (switches, on at first). The car can do it, but the factory never offers it. A phone it goes wrong with gets H.264 from
  then on, and the car remembers that for each phone. CarPlay offers both, and the iPhone picks. Android Auto takes one format at a time, so a phone with a new
  Android Auto but without H.265 leaves once and is offered H.264 when it comes back.
- **The newest Android Auto each phone has** *new*: the factory asks for 1.4, YAWL for 6.2, and every phone goes by the newest it has. A phone names its version before the
  car offers it a picture, so one with an older Android Auto than 6.0 gets H.264 at once, without a failed try. A phone that turns 6.2 down is asked for its own version
  from then on, until its Android Auto is updated. There is nothing to set; Status shows the version in use. YouTube and H.265 need 6.0 or newer.
- **More pictures under way:** up to 6 instead of 4 before the phone waits for the car. This counts for versions older than 6.0.
- **Video in step with its sound:** while parked, a video's picture in Android Auto waits for its sound, which has a longer way. A touch ends the wait
  at once, and maps, music and lists never wait. A slider over the video sets the rest (switches).
- **Display size** for both, and a limit of 30 pictures a second for Android Auto (choices). In CarPlay a higher percentage means smaller icons and text.
- **Driver's side** for both: the phones put their controls on the side the car names, or on the one you choose.
- **Square corners** in CarPlay instead of rounded black ones.
- **No pairing offer nobody answers** *new*: with wireless CarPlay on, the factory also offers the iPhone an old way of Bluetooth pairing, which nothing in the car
  answers. When iOS restarts its navigation on the way, it can take the record of that offer for the car, and Apple Maps says it gets no data from it.
- CarPlay waits longer for a picture that comes in pieces over Wi-Fi, asks for a whole one when the decoder loses its way, uses the right width in split
  screen, and no longer flickers or closes at the start.

### Sound

- **Android Auto and everything else that plays through Android:** 64 ms of sound wait in front of the amplifier instead of 171. With what Android adds to that,
  Android Auto's sound comes about 0.13 s sooner.
- **CarPlay** keeps the factory's way straight to the sound chip, with half as much waiting there. Music starts after half a second instead of a
  whole one, and goes back to the longer wait if the Wi-Fi is too slow for that.
- **CarPlay's sound formats for Wi-Fi** are all played. Software 260507 cannot decode them itself; there Android's own decoders, which the car has too, do it.
- **Android Auto's voices** (navigation, the Assistant) at 48 kHz instead of 16 kHz.
- **CarPlay's music goes on by itself** when the iPhone connects, if CarPlay had the sound last (a switch).
- **No Bluetooth music beside Android Auto:** the car drops it as Android Auto starts, instead of up to two minutes later.
- The factory's Android Auto sound threads keep a processor core busy all the time. They rest now when there is nothing to do.

### Directions on the cluster and the head-up display

A switch, on at first. For CarPlay and Android Auto alike:

- Near a turn the car's own turn picture with the distance bar, farther out a phone-style arrow. Roundabouts, exit numbers and road names too.
- Android Auto's exits and forks as its lanes show them: a "keep right" where one lane of five leaves is an exit, an "exit" where the road splits in
  half is a fork, a left turn onto a motorway is a left turn, and staying on past an exit is straight on. Without lanes, Maps' own word counts.
- Distances in the car's own units, or always in kilometers or miles, and rounded to 5 or 10 if you like.
- The car's own speed-limit and camera warnings stay (a switch).
- While an iPhone works out a new way, its last arrow stays until the new one is there *new*.
- The car's navigation leaves the cluster to the phone while the phone guides. When the route ends, the last arrow goes, the compass is right again, and there is no
  "Insert the SD card".
- No "0 ft" at the start of a route.

### Repairs

Faults of the factory's apps that got in the way: CarPlay crashing without a Bluetooth address, the phone link's service dying when an iPhone leaves, the
projection app crashing without a driver profile, switching back to Android Auto getting stuck, the CarPlay notice coming up at every start, missing song
titles and calls in CarPlay without a cable, and "connected" being missed after a quick reconnect.

### The app

- **Status:** the phone, the Android Auto version and picture format in use, and why the format is not what you chose, if so. A button to reconnect the phone, and one to move it
  from Wi-Fi to the cable while it is plugged in.
- **Settings:** all switches, below.
- **Logs:** a timeline of every connection in plain words, and **Copy to USB**.

| Setting | At first | Choices |
|---|---|---|
| Open CarPlay by itself | on | on, off |
| Resume music in CarPlay | on | on, off |
| CarPlay display size | factory | factory, 115, 125, 136, 150 % |
| CarPlay picture in H.265 | on | on, off |
| Android Auto display size | factory (240 dpi) | 160, 180, 200, 220, 240, 260, 280 dpi |
| Android Auto frame rate limit | up to 60 | up to 60, up to 30 |
| Android Auto picture in H.265 | on | on, off; greyed out *new* while a phone with an Android Auto older than 6.0 is connected |
| Android Auto video with its sound | on | on, off, and a slider over the video |
| Driver's side | same as the car | same as the car, left, right |
| Turn-by-turn on the cluster and HUD | on | on, off |
| Turn-by-turn distances | same as the car | same as the car, kilometers, miles |
| Round turn distances | off | off, nearest 5, nearest 10 |
| Keep speed and camera warnings | keep | keep, hide |
| Bring the hotspot back after Wi-Fi | on | on, off |

## What YAWL EV adds

The factory tells the phones nothing about the car's battery.

- **Google Maps and Apple Maps know the car is electric:** charge, range, energy now and when full, what the car uses, how fast it charges, and its plugs. With that they
  plan charging stops and show the charge left on arrival.
- **Google Maps shows the dash's percent.** Maps works its own out from the energy, which came out a point or two beside the dash.
- **No updates into a dead link.** When the link to an iPhone gives up, YAWL EV stops sending, and starts again when an iPhone asks.
- **Units and plugs** by the car's market, or as you choose.
- **NACS adapter:** with one in the car, tell YAWL EV, and the phones hear that the car can use Tesla's plug too. Apple Maps is told 125 kW at most
  there. It is off at first, so that nobody is sent to a charger they cannot plug into.
- **Expert page:** your own figures where the car's do not fit (battery size, weight, charging power, heat pump), next to what the car says now.
- **Learning from your drives:** how easily the car rolls, what climate and electronics draw, and the fast charging curve. It is worked out in the car from about one line a
  minute, never with places, and goes nowhere but into the figures above (a switch).
- **Battery preconditioning** when the next stop is a fast charger, in Apple Maps and in Google Maps too *new*: the maps say how powerful the charger
  is, and the car is asked to warm its battery from an hour before the charger on, told how far away it is, and told when it no longer is the next stop,
  the route ends or the phone is gone. A new way to the same charger does not interrupt it. Only while the car is READY and its own setting for battery
  conditioning is on. Google Maps' route comes only with turn-by-turn on in YAWL Wireless. A switch, on at first.
- **Status** shows what the car tells about its battery now.

| Setting | At first | Choices |
|---|---|---|
| Battery details for maps | on | on, off (then the phones get level and range at most) |
| Charging plugs | auto | auto, J1772 and CCS1, Type 2 and CCS2 |
| Drive record | on | on, off |
| NACS adapter | none | none, fast charging (Superchargers), fast and AC charging |
| Battery preconditioning | on | on, off |
| Units in this app | same as the car | same as the car, metric, American |

## What it leaves alone

- **`/system` is not written to.** NEMESIS LivePatch lays the changes over the factory's files, and uninstalling gives the factory's back.
- **What the car tells the phone about driving** is passed on unchanged: YouTube and the like stay for the parked car only.
- **Phones have their own limits.** A locked phone may send only about 30 pictures a second to Android Auto while its always-on display is on; that is set on
  the phone.

## Install

1. Needs NEMESIS 1.17.4 or later. YAWL stands in place of every other package for wireless projection, its directions, its hotspot or an electric car's route
   planning, and does not install beside one *new*: NEMESIS names those in the way, to be uninstalled first.
2. Take both zips from one release, put them on a USB stick and install YAWL Wireless, then YAWL EV.
3. Let the head unit restart.

An update goes over the version before it and keeps the settings. Uninstall YAWL EV before YAWL Wireless.

The logs (YAWL Wireless, Logs, Copy to USB) hold phone names, Bluetooth addresses, song titles and places. Look at who you send
them to.

## Build

`bash tools/build-all.sh` builds and tests both packages, with one version number, into `out/`. Run it in Git Bash on Windows (Linux
should work too). It needs Docker, Google's `r8.jar` (`R8=`) and a checkout of NEMESIS beside this one (`NEMESIS=`).

| Folder | What is in it |
|---|---|
| `yawl-wireless/app`, `yawl-ev/app` | the two apps |
| `yawl-wireless/daemon` | the service that decides about connections, keeps the hotspot and writes the log |
| `yawl-*/hooks` | our code that runs inside the factory apps, with stand-ins to compile it against |
| `yawl-*/pkg` | what goes on the car: scripts, settings, and the finished changes to the factory's files |
| `shared` | names both packages agree on |
| `tests` | tests that run on the PC |

**Not everything is here.** The finished changes in `yawl-*/pkg` (`files/porter`, `files/ev-*`, `files/libyawl*.so`, `bin/cplib` and `bin/soundqueue`) are made from
sources that hold factory code or go by its details, so those sources are not published. A change to the apps, the service or the scripts is in the next build; a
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
  pages of both apps are NEMESIS Manager's interface code, changed to fit. What made the Manager quicker since is in them too.

### Learned from

Ideas, message layouts and how the car behaves, written again for YAWL; no code was copied. For the projects without a + our sources were also compared
with theirs by script: nothing matched beyond everyday one-liners and the names of the car's own interfaces. Those with a + came after 0.4.6, and that
comparison is still to be run for them.

| Project | Licence | What YAWL owes it |
|---|---|---|
| [wireless.projection](https://github.com/xwtk/wireless.projection) and [projection.wifi-recovery](https://github.com/xwtk/projection.wifi-recovery) (NEMESIS) | AGPL-3.0 | what wireless projection needs on these units: the features to switch on, the hotspot, its firewall, getting it back after Wi-Fi was used, that Wi-Fi left on before a restart keeps it away, and that a phone can be ready before it |
| [projection.carplay-aa](https://github.com/xwtk/projection.carplay-aa) (NEMESIS) | AGPL-3.0 | which faults of the factory's CarPlay and Android Auto need fixing, dropping Bluetooth music while Android Auto runs, that the car's endless calls to a lost phone get in the way of the one on the screen, and its list of names in other software versions, which ours were checked against |
| [projection.turn-by-turn](https://github.com/xwtk/projection.turn-by-turn) (NEMESIS) | AGPL-3.0 | what the cluster draws for a phone's route, the car's own turn pictures near a turn, rounded distances, that the bar beside a turn travels in the speed sign's message, giving the cluster back when the route ends (it learned some of that from [HMG_Phone_Projection_TBT](https://github.com/ch0iiih/HMG_Phone_Projection_TBT)) |
| + [projection-tbt](https://github.com/Open-HMG/projection-tbt) (HMG-API) | AGPL-3.0 | how the lanes in Android Auto's directions tell an exit from a fork, and a turn onto a motorway from a ramp |
| + [cluster-icons](https://gen5w-garage.github.io/cluster-icons/) by gen5w-garage | none given | which pictures this cluster draws, each one filmed on a parked Ioniq 5 |
| [asurada.wired-carplay-aa-tbt](https://github.com/asvrada/asurada.wired-carplay-aa-tbt) by asvrada, built on the one above | AGPL-3.0 | the message that takes the last arrow off the cluster when the phone's route ends, found and first tried on their own car |
| [enhanced.projection](https://github.com/xwtk/enhanced.projection) (NEMESIS) | AGPL-3.0 | which switches and status an owner needs |
| [projection.ev-routing](https://github.com/xwtk/projection.ev-routing) (NEMESIS, from E-GMP CarPlay EV Routing) | GPL-3.0 | the battery, plug and charging messages Apple Maps takes (it credits [evmaps](https://github.com/augard/evmaps) for part of their layout), that updates have to stop when the iPhone's link has given up, what an iPhone says while it works out a new way, how far ahead of a charger the car takes the request, and how Apple Maps can lose the car on the way (distantsoil's iPhone logs) |
| [hmgapi-wireless-cp-aa](https://github.com/Open-HMG/hmgapi-wireless-cp-aa) (HMG-API) | AGPL-3.0 | the order in which wireless CarPlay starts, waiting longer for its picture, Now Playing and calls without a cable, several crashes to fix, and that Android Auto needs a new start once a lost hotspot is back |
| [HMG-API](https://github.com/Open-HMG/HMG-API) | AGPL-3.0 | checking the hotspot again when the car wakes |
| [projection-ev-routing](https://github.com/Open-HMG/projection-ev-routing) (HMG-API) and [egmp-aa-ev-feat](https://github.com/willemcvu/egmp-aa-ev-feat), which it grew from | AGPL-3.0; none given | the energy message Google Maps takes, what its numbers mean, the one that gives Maps the dash's percent, where Google Maps' route says how powerful a charger is, and how the car is asked to warm its battery |
| + [gen5w-preconditioning](https://github.com/paytondevs/gen5w-preconditioning) (Launchpad) | GPL-3.0 | the order and the repeats with which the car takes that request, and how it ends |
| + [gen5w-kilowatch](https://github.com/zpoon/gen5w-kilowatch) | AGPL-3.0 | the same, seen from another car |
| [HMG Leafia Plus](https://github.com/VysseCodes/HMG-Leafia-Plus) | GPL-3.0 | keeping the car's speed-limit and camera warnings while the phone guides |
| [gen5w-Evergreen](https://github.com/zpoon/gen5w-Evergreen) | GPL-3.0 | warming the battery only when the car's own setting for it is on, and drive logs on a stick |
| [ccnc-gen5w](https://github.com/JacobPantuso/ccnc-gen5w) | MIT | opening CarPlay by itself |
| [seltos-convenience-suite](https://github.com/nococn/seltos-convenience-suite) | see its notice | the same, and waiting for the reversing camera |
| [aa-proxy-rs](https://github.com/aa-proxy/aa-proxy-rs) | GPL-2.0 | the layout of an electric car's energy model for Android Auto |
| + [hmg-aa-dpi](https://github.com/eliotwass/hmg-aa-dpi) by eliotwass, with a change by AwsomeFox | GPL-3.0 | that more pictures on their way make an older Android Auto smoother, measured in an Ioniq 5 |
| [open-android-auto](https://github.com/mrmees/open-android-auto) | GPL-3.0 | names and versions of Android Auto's messages |
| [steelbrain/carplay](https://github.com/steelbrain/carplay) | MIT | how a car asks an iPhone on its Wi-Fi to start CarPlay |
| + [Open Headunit](https://github.com/andreknieriem/open-headunit) | AGPL-3.0 | which version a newer Android Auto wants to hear, which versions of the phone's app answer with what, and how it lists the formats of its picture |
| + [openautolink](https://github.com/mossyhub/openautolink) | GPL-3.0 | what a phone's error numbers mean, and that an iPhone sends H.265 without listing it |
| + [openauto-prodigy](https://github.com/mrmees/openauto-prodigy) | GPL-3.0 | that a newer Android Auto takes one picture format for each screen |
| + [playport](https://github.com/youcci/playport), [catplay](https://github.com/catplay-labs/catplay) and [cars](https://github.com/AdamEXu/cars) by AdamEXu | GPL-3.0; none given; GPL-3.0 | how a car tells an iPhone that it can show H.265 |
| + [addioCable](https://github.com/LocalPaperAI/addioCable-HyundaiCarplay) and [DiPlay](https://github.com/shihabal3amri/DiPlay) | GPL-3.0 | how a car asks an iPhone for a picture with square corners, and which answer makes the iPhone hang up |
| [wheelplay-go](https://github.com/yuhuan417/wheelplay-go) | GPL-3.0 | what a CarPlay hotspot tells the iPhone about itself |
| + [mib2q-carplay-rgi](https://github.com/luka-dev/mib2q-carplay-rgi), [nbt-android-auto](https://github.com/JayJay3071/nbt-android-auto) and [LIVI](https://github.com/f-io/LIVI) | GPL-3.0 (nbt-android-auto: in part) | how long an iPhone asks a car to hold its music back |
| + [ocbm](https://github.com/lvalen91/ocbm) by lvalen91 | Unlicense | from which version on a phone sends its pictures without waiting for the car's answers |
| + [slipstream](https://github.com/cfraz89/slipstream) by cfraz89 | Apache-2.0 | that a locked phone's always-on display holds Android Auto to 30 pictures a second, which our own measurements then showed too |

### Also read

Looked at to compare or to find a cause, nothing taken.

**For these head units:** [projection.carplay-ultra](https://github.com/xwtk/projection.carplay-ultra),
[projection-tools](https://github.com/xwtk/projection-tools),
[ultimate-wireless-projection](https://github.com/KSubedi/ultimate-wireless-projection),
[carplay-ultra-lite-gen5w](https://github.com/SafariForest/carplay-ultra-lite-gen5w),
[gen5-codec-patch](https://github.com/KramerTech/gen5-codec-patch), [gen5w-youtube-app](https://github.com/DeFlight/gen5w-youtube-app),
[hmgapi-youparked](https://github.com/amc2002/hmgapi-youparked), [Danpung](https://github.com/WSLE816/Danpung),
[gen5w-kr](https://github.com/Chunwol/gen5w-kr), [hmgapi-nx4-kor](https://github.com/jay-park-lab/hmgapi-nx4-kor),
[jmk-gen5w](https://github.com/JMK-labs/jmk-gen5w), [HKG_Gen5W_ReverseEngineer](https://github.com/cantcs/HKG_Gen5W_ReverseEngineer),
[hmg-seogaemo](https://github.com/seogaemo/hmg-seogaemo), [hmgapi-car-sound](https://github.com/AwsomeFox/hmgapi-car-sound),
[light-vibes](https://github.com/ferretfritter/light-vibes), [Gen5WBootThemes](https://github.com/DVWburner/Gen5WBootThemes),
[gen5w-audio-shortcuts](https://github.com/nmz787/gen5w-audio-shortcuts) and [gen5w-emu](https://github.com/gen5w-tools/gen5w-emu).

**Android Auto:** [aasdk](https://github.com/opencardev/aasdk) by opencardev, [openauto](https://github.com/opencardev/openauto) by opencardev,
[aasdk](https://github.com/f1xpl/aasdk) by f1xpl, [aasdk](https://github.com/Pixelslot/aasdk) by Pixelslot, [openauto](https://github.com/f1xpl/openauto) by f1xpl,
[android-auto-jetson](https://github.com/zucch1/android-auto-jetson), [NemoHeadUnit](https://github.com/nemocrk/NemoHeadUnit),
[openhu](https://github.com/average-web-dev/openhu), [OpenDroidAuto](https://github.com/hirneagabriel/OpenDroidAuto) by hirneagabriel,
[OpenDroidAuto](https://github.com/stefano-ciotola/OpenDroidAuto) by stefano-ciotola, [headswap](https://github.com/YegorkaPomidorka/headswap),
[AARE](https://github.com/prototux/AARE) by prototux, [AARE](https://github.com/NazariiStrohush/AARE) by NazariiStrohush,
[aa-linux](https://github.com/mfont-bz17/aa-linux), [Gearslip](https://github.com/twinksoftware/Gearslip),
[web-auto](https://github.com/Demon000/web-auto), [WirelessAndroidAutoDongle](https://github.com/nisargjhaveri/WirelessAndroidAutoDongle) by
nisargjhaveri, [WirelessAndroidAutoDongle](https://github.com/joka90/WirelessAndroidAutoDongle) by joka90,
[carlinkit-u2ac-mainline](https://github.com/milouk/carlinkit-u2ac-mainline), [buildroot](https://github.com/aa-proxy/buildroot),
[docs](https://github.com/aa-proxy/docs), [idrive-apps](https://github.com/robertnisipeanu/idrive-apps),
[EntryNav2-Android-Auto](https://github.com/Jiraiya43/EntryNav2-Android-Auto), [mgu-wifi-tune](https://github.com/beele/mgu-wifi-tune),
[mhi2q-evo](https://github.com/mlb-evo/mhi2q-evo), [mazda-aa-dr](https://github.com/junoh-moon/mazda-aa-dr),
[CarAALink](https://github.com/JObersi10/CarAALink), [AA-Experiments](https://github.com/HighwindBR/AA-Experiments),
[AA_keyboard_unlock](https://github.com/Jon2G/AA_keyboard_unlock), [AA-Tweaker](https://github.com/shmykelsa/AA-Tweaker),
[aa-next](https://github.com/rushiranpise/aa-next), [aa-mods](https://github.com/imnoammm/aa-mods),
[AACast-Doudou](https://github.com/xuanthanhtn96/AACast-Doudou), [cargadgetd](https://github.com/MrCyjaneK/cargadgetd),
[pantheon](https://github.com/impanick/pantheon), [PixelModesEvolved](https://github.com/MrxSiN/PixelModesEvolved),
[gms_decompiled](https://github.com/Romern/gms_decompiled), [scrcpy](https://github.com/Genymobile/scrcpy),
[hypercar](https://github.com/fw867/hypercar) and [TheCarLauncher](https://github.com/LazarC11/TheCarLauncher).

**CarPlay:** [CarLink](https://github.com/F-e-n-y-x/CarLink), [allplay-tesla](https://github.com/XiaoMiku01/allplay-tesla),
[HomePlay](https://github.com/surfine/HomePlay), [UxPlay](https://github.com/FDH2/UxPlay) and
[CPC200-CCPA_resources](https://github.com/lvalen91/CPC200-CCPA_resources).

Something missing or wrong? Open an issue and it gets fixed.
