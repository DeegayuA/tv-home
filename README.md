# TV Home

A calm, fast home screen for Android TV and Google TV, with lights behind the TV that follow the picture.
Free and open source. No account, no advertisements, no tracking.

![A TV on a dark wall. The light around it has the colours of the picture.](docs/lights.svg)

**[Download the app](https://github.com/DeegayuA/tv-home/releases)** · [How to install it](INSTALL.md)

> This is a beta. It was made for one TV, a TCL C645 with Google TV (Android 12), and that is the only TV it has been
> used on. It should start on any TV with Android 8 or newer. If something does not work on yours, please
> [open an issue](https://github.com/DeegayuA/tv-home/issues) with the model of the TV.

## What it does

**A home screen that anybody can use**

- Large tiles with names: normal TV, YouTube, Netflix, Prime Video, Apple TV and a console in the first row.
- Above them, what is new: episodes, trailers and new videos, with their dates and age ratings. OK plays them.
- All episodes of a series in one list.
- Tiles for the HDMI sockets, which you can rename. Tiles can be moved, added and hidden on the TV.
- It learns which programmes you like. What it learns stays on the TV.

**Lights behind the TV** (an LED strip with [WLED](https://kno.wled.ge))

- Every LED takes the colour and the brightness of the picture in front of it. Black stays dark.
- Movements that run softly through these colours: waves, a running light, flowing colours, sparkles.
- Up to 60 changes a second, and fewer by itself while a 4K film needs the TV.
- A set-up on the TV: the number of LEDs, and which one sits at which corner.
- Several controllers in the network: choose the one behind the TV, or let all of them show the same colours.
- Every setting shows on the LEDs while you choose it. SDR and HDR by itself (on TVs from TCL), or by hand.
- On TCL TVs the lights can be exactly as bright as the picture.
- They go off with the TV.

**A screen saver** (the moon button on the home screen) with calm scenes, 4K videos from YouTube (lofi, nature, cities at night, drives, ocean, space, fireplaces or cartoons, another one each time) or your own videos, with the time, with or without sound, and with the lights.

**Your own films:** scan a code with the phone, upload a film, rename or delete it. It can delete a film by itself after
you have watched it.

## What the lights can follow

An app cannot see everything that a TV shows. This is what works:

| On the TV | The lights show |
| --- | --- |
| Home screen, screen saver | the colours of the picture, for every LED |
| YouTube | the colours of the scene. They come from the small preview pictures of the video, one for every 1 to 10 seconds, so very short scenes can be missed |
| Songs on YouTube | the colours of the video for every LED, and every beat of the music runs through them |
| HDMI (normal TV, consoles) | colours of your choice, moved by the sound |
| Netflix, Prime Video and others | the colours of the home screen, moved by the sound |

"Moved by the sound" needs a WLED controller with a microphone. For the real colours of a console you need extra hardware
between the console and the TV; [HyperHDR](https://github.com/awawa-dev/HyperHDR) is a good place to start.

## Install

The short way, with a Mac or a Linux computer in the same network:

1. Switch on "USB debugging" in the TV's developer options.
2. Download `tv-home.apk` from the [releases](https://github.com/DeegayuA/tv-home/releases) and put it into the folder
   `tools` of this repository.
3. Run `bash install.sh <address of the TV>` in that folder.

[INSTALL.md](INSTALL.md) explains every step, also the way without a computer, and how to go back. The TV's own home screen
stays on the TV.

## What the app asks for, and why

| Permission | Why |
| --- | --- |
| Accessibility service | It takes the Home button of the remote, and knows which app is open. It does not read the screen. |
| Notification access | Android tells the title that plays now only to apps with this access. The app does not read notifications. |
| Files | For your own films in the TV's memory. |
| Microphone | Android asks for this when an app wants to know how loud the TV plays. Only for "Picture and music", and only when you choose it. Nothing is recorded or sent. |

The app talks to YouTube and Netflix for their public lists, and to the lights in your own network. When a YouTube video plays,
it asks YouTube for the page of that video. There is no server of this project, and nothing is sent to its author.

## Change something

Most things can be changed on the TV. The rest stands in
[`config.xml`](launcher/app/src/main/res/values/config.xml):

| Setting | What it does |
| --- | --- |
| `dock_apps` | the tiles and their order |
| `launch_actions` | which HDMI socket a tile opens |
| `shelf_feeds` | the YouTube channels above each tile. They are chosen for Sri Lanka: put in your own |
| `hidden_apps` | apps that are not shown |
| `app_keys` | what a held button does |

## Build it

You need Java 17 and the Android SDK.

    cd launcher
    ./gradlew testReleaseUnitTest lintRelease assembleRelease

In a copy of this repository on GitHub the workflow does the same after every push. It needs a secret `SIGNING_KEY`: a debug
keystore of your own (password `android`), as base64. Android installs an update only over an app with the same key, so an app that
you build yourself does not go over the one from the releases.

`gh workflow run build.yml` also starts the app on a virtual TV and takes pictures of it.

## Help

Reports from other TVs are the most useful thing right now: the model, what worked and what did not. Ideas and pull requests
are welcome too. Please run the tests before you send one.

## Thanks and licences

TV Home is built on the launcher of [CleanYourTV](https://github.com/Gathin23/cleanyourtv) by Gathin. Thank you! Without it this
project would not exist.

- Code: [MIT](LICENSE)
- Font Outfit: [SIL Open Font License](launcher/FONT-LICENSE-OFL.txt)
- Icons: [Fluent Emoji](launcher/ICONS-LICENSE-FLUENT-EMOJI.txt)
- Photos: [credits](wallpapers/CREDITS.md)
- Sounds: made by [a script](tools/sounds/make_sounds.py) in this repository

TCL, Google TV, YouTube, Netflix, Prime Video, Apple TV, PlayStation and the other names belong to their owners. This project is
not connected with any of them.
