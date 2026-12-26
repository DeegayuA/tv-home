<div align="center">

# TV Home

**The home screen your TV should have come with, and light behind it that moves with the picture.**

A launcher, ambient light for WLED, a 4K screen saver and your smart home, in one free app of 7 MB.
For Android TV and Google TV. Open source. No account, no advertisements, no tracking ([privacy policy](PRIVACY.md)).

[![Version](https://img.shields.io/github/v/release/DeegayuA/tv-home?include_prereleases&style=for-the-badge&label=version&color=0E7490)](https://github.com/DeegayuA/tv-home/releases)
[![Build](https://img.shields.io/github/actions/workflow/status/DeegayuA/tv-home/build.yml?branch=main&style=for-the-badge)](https://github.com/DeegayuA/tv-home/actions/workflows/build.yml)
[![Licence](https://img.shields.io/github/license/DeegayuA/tv-home?style=for-the-badge&label=licence&color=1F2328)](LICENSE)
[![Stars](https://img.shields.io/github/stars/DeegayuA/tv-home?style=for-the-badge&color=BA8200)](https://github.com/DeegayuA/tv-home/stargazers)

![A TV on a wall shows a turning wheel of colours. The light on the wall around it has the same colours at every edge and turns with it.](docs/lights.webp)

<sub>Filmed with a phone: a 65-inch TCL C645 with 257 LEDs, while YouTube played a 4K HDR video at 30 frames a second. No box, no computer and no capture card. Only the TV, this app and a WLED controller.</sub>

**[Download](https://github.com/DeegayuA/tv-home/releases)** · [Install](#install) · [What it does](#what-it-does) · [Every feature](#every-feature) · [What comes next](#what-comes-next) · [Help](#help)

**Do you like it? A star helps other people to find it.**

</div>

## Why you may want it

- **Light without extra hardware between your devices.** Usual ambient light needs a box on the HDMI cable, a computer or a
  camera. Here the TV itself tells every single LED its colour, up to 60 times a second.
- **Smooth beside a film.** The lights work in the background and leave the picture alone. On the TV above, a 4K HDR video and the
  lights run together with no lag that you can see.
- **Fast and calm to use.** Large pictures, soft movements and an answer to every press, on the modest hardware of a normal TV.
- **A home screen that everybody understands.** A few large tiles: normal TV, YouTube, Netflix, the console. Nobody has to learn
  anything to watch television.
- **Yours.** Every line of code is here. Nothing is sent to the author.

## What it does

### Light behind the TV

- **Every LED on its own.** Each one takes the colour and brightness of the picture right in front of it. Black stays dark.
- **Fast.** Up to 60 updates a second to a [WLED](https://kno.wled.ge) controller. In YouTube videos and your own films the app looks a
  little ahead, so the light changes with the picture and not after it.
- **The real picture of a YouTube video.** Hold Info on a video, and it goes on at the same second in TV Home. There the lights see
  every moment of it, not only small preview pictures. Back leads to YouTube again, at the same second.
- **HDR and SDR.** Chosen by itself on TVs from TCL, or by hand. There the lights can also be exactly as bright as the picture.
- **Set up on the TV.** It finds the controller, counts the LEDs and learns which one sits at which corner.
- **Matched colours.** Test colours on the screen and on the wall, until both look the same.
- **A choice for everything.** YouTube, music, games, films, normal TV and the screen saver each have their own. Movements run softly
  through the colours: waves, a running light, flowing colours, sparkles.
- **All effects of WLED, for every app.** More than 160 built-in effects, each with its own sliders, switches and palette. Choose one
  for normal TV, for games, or for a single app such as Netflix. The strip shows it while you choose, and so does a drawing on the TV.
- **As soft as you like.** At once, soft or very soft, a little earlier or later than the picture. On TVs from TCL the lights are twice
  as bright as the picture by day and just as bright at night, or as you choose for each: from half to eight times.
- **One press away.** Press Info twice on the remote: lights off, or on, whatever is on the TV.
- **More than one strip.** Several controllers can show the same colours.

### Home screen

- **Large tiles with names.** Move, add, hide and rename them on the TV, also the HDMI sockets.
- **Your Home Assistant, one button away.** Give it the address, sign in once, and your own dashboard opens full screen. The
  arrow keys move a pointer.
- **The weather beside the clock.** For the city of your time zone, or a town that you choose.
- **Dressed for the festivals.** Garlands for Christmas, New Year, Vesak, Deepavali, Eid and more, on the days of your country. The
  light behind the TV takes their colours. One setting switches them off.
- **Something to watch.** New episodes, trailers and videos above the tiles, with dates and age ratings, for your country and your
  taste. What it learns stays on the TV.
- **Your own films.** Scan a code with the phone and send a film, without a cable. It can delete itself after you have watched it.
- **A screen saver worth looking at.** Drawn scenes, one of them the weather outside your window with soft music. Or your own videos,
  or videos from YouTube in up to 4K, as good as your internet allows. Another one each time, with the lights.

## How it looks

Pictures of the real TV. The artwork of films is blurred here, as it belongs to others.

![Home screen: the time, buttons for lights and settings, and a row of large tiles](docs/home.webp)

| | |
| --- | --- |
| ![The page Lights: a drawn TV with light around it, and a choice for each kind of picture](docs/lights-page.webp) | ![Test colours on the whole screen, and the strength of red, green and blue](docs/led-colours.webp) |
| **Lights.** The drawn TV and the LEDs show a choice while you make it. | **Matched colours.** Until the wall looks like the screen. |
| ![Screen saver: rain on a window in front of the lights of a city](docs/screen-saver.webp) | ![Set up this TV: seven steps, four of them done](docs/set-up.webp) |
| **Screen saver.** One of the drawn scenes. | **Set-up.** Every step says what it is for, and can be left out. |

## Every feature

<details open>
<summary><b>Light behind the TV</b></summary>

- A colour for every single LED, up to 60 updates a second, sent straight from the TV
- Follows the home screen, the screen saver, YouTube videos and your own films, also in VLC and the TV's own player
- Hold Info on a YouTube video, and the lights see its real picture instead of the preview pictures
- Ignores the black bars of films, and stays dark where the picture is dark
- Picture and music together: the light of the video, and over it a music effect of WLED that makes it brighter with the sound.
  Every song gets another effect, from all of them or from those that you choose
- More than 160 WLED effects with speed, strength, palette, colours and mirror, with a live drawing of the strip
- An own choice for home screen, screen saver, normal TV, games, YouTube, music, films, your films, and each app
- Movements: waves, running light, flowing colours, sparkles, or all by turns
- Colour sets for games: race, shooter, police, nature, night
- SDR and HDR. Exact, soft, vibrant, very vibrant or warm colours, matched to the screen with test pictures
- Half, once, two, four or eight times as bright as the TV, one choice for the day and one for the night, or a fixed brightness from 1 to 100
- Smoothness, timing, the number of updates and how often it looks at the picture by your choice, or by itself when the TV is busy
- Comes and goes softly, without another colour in between
- Finds WLED by itself, counts the LEDs, learns the corners, takes one strip or several
- Only in the evening if you like, and off by itself when the TV sleeps or nobody is there

</details>
<details>
<summary><b>Home screen</b></summary>

- Large tiles for apps and HDMI sockets, with your own names and order, and one for a USB stick while it is plugged in
- New episodes with dates, trailers, the ten most watched titles and age ratings, for 34 countries
- Suggestions that learn on the TV itself, and never leave it
- All episodes of a programme in one list
- Time, date and weather, garlands for eleven festivals, snow in December
- Switched on, the TV can show TV Home at once, go straight to normal television, or do what it always did
- Your own Home Assistant dashboard from a button
- Brightness of the TV by the time of the day (TVs from TCL)
- Themes, wallpapers, animations that can be reduced or switched off
- The Home button of the remote brings you here, and the TV's own home screen stays installed

</details>
<details>
<summary><b>Screen saver</b></summary>

- Drawn on the TV: rain, sea, lanterns, a fireplace, and the weather outside
- From YouTube: colourful, calm, black for OLED, nature, cities at night, drives, ocean, space, fireplaces, lofi
- Your own videos, without borders and without subtitles
- The quality goes by the speed of your internet, or up to a limit that you choose: from 480p to the best that your screen has
- Rain, sea, fire, quiet evening or soft music, or no sound
- A page of its own behind the moon: picture, sound, brightness, clock, quality, films with or without HDR, and a data saver
- Keeps the brightness of the evening, also when a video has HDR

</details>
<details>
<summary><b>Your films</b></summary>

- Scan a code, choose a file on the phone, watch it on the TV. No cable and no cloud
- See, rename and delete the films from the phone or the TV
- A film can go away after you have watched it, or stay

</details>

## Suggestions for your country

The TV tile shows new programmes from the channels of your country, and Netflix shows its ten most watched titles there. The
time zone of the TV says which country that is. There are channels for 34 countries so far:

Argentina, Australia, Bangladesh, Brazil, Canada, Colombia, Egypt, France, Germany, India, Indonesia, Ireland, Italy, Japan,
Malaysia, Mexico, Nepal, Nigeria, Pakistan, the Philippines, Poland, Portugal, Saudi Arabia, South Africa, South Korea, Spain,
Sri Lanka, Sweden, Thailand, Turkey, the United Arab Emirates, the United Kingdom, the United States and Vietnam.

Everywhere else the tile shows new videos of the channels that you watch most. **Is your country missing, or a channel wrong?**
It is one line in [`config.xml`](launcher/app/src/main/res/values/config.xml), and a good first contribution.

## What the lights can follow

An app cannot see everything that a TV shows. This is what works:

| On the TV | The lights show |
| --- | --- |
| Home screen, screen saver | the real colours at the edge of the screen, for every LED. A video of the screen saver is looked at about ten times a second |
| YouTube, after Info was held, or by itself when you choose that | the real colours at the edge of the picture, for every LED, many times a second. The video plays in YouTube's own player inside TV Home, in up to 1080p and without HDR. YouTube may show advertisements there, as nobody is signed in, and a few videos play only in YouTube's app |
| YouTube | the colours of the scene. They come from the small preview pictures of the video, one for every 1 to 10 seconds. Between two of them the light glides without standing still. In short videos it moves along with something bright that moves, and a cut is quick. In long ones the light changes softly over those seconds, and a very short scene can be missed. A video without such pictures, as live ones, moves with its sound in the colours of its cover |
| Songs on YouTube | the colours of the video for every LED, and the music makes them brighter: with one of WLED's own effects, another one for every song |
| HDMI (normal TV, consoles) | colours of your choice, moved by the sound |
| Your own films, in the TV's player or VLC | the colours of every scene, read from the file |
| Netflix, Prime Video and others | the colours of the home screen, moved by the sound |

"Moved by the sound" needs a WLED controller with a microphone. A music effect over the picture also needs WLED 16, and a
single controller; else the app itself makes the lights brighter with every beat. For the real colours of a console you need extra
hardware between the console and the TV; [HyperHDR](https://github.com/awawa-dev/HyperHDR) is a good place to start.

> **This is a beta.** It was made for one TV, a 65-inch TCL C645 with Google TV (Android 12), and that is the only TV it has been used
> on. It should start on any TV with Android 8 or newer. If something does not work on yours, please
> [open an issue](https://github.com/DeegayuA/tv-home/issues) with the model of the TV.

## Install

The newest version is ![Version](https://img.shields.io/github/v/release/DeegayuA/tv-home?include_prereleases&label=).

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
| Accessibility service | It takes the Home button of the remote, hears Info pressed twice or held, and knows which app is open. It does not read the screen. |
| Notification access | Android tells the title that plays now only to apps with this access. The app does not read notifications. |
| Files | For your own films in the TV's memory. |
| Microphone | Android asks for this when an app wants to know how loud the TV plays. Only for "Picture and music", and only when you choose it. Nothing is recorded or sent. |

The app talks to YouTube and Netflix for their public lists, and to the lights in your own network. When a YouTube video plays,
it asks YouTube for the page of that video. For the weather it sends the name of the town to
[Open-Meteo](https://open-meteo.com), which you can switch off. Your Home Assistant opens only when you give its address. There is no server of this project, and nothing is sent to its author.

## Change something

Most things can be changed on the TV. The rest stands in
[`config.xml`](launcher/app/src/main/res/values/config.xml):

| Setting | What it does |
| --- | --- |
| `dock_apps` | the tiles and their order |
| `launch_actions` | which HDMI socket a tile opens |
| `shelf_feeds` | the YouTube channels above each tile, also for one country only (`tv@LK`) |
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

## What comes next

Ideas, not promises. [Tell us](https://github.com/DeegayuA/tv-home/issues) which one you want first, or build it.

- [ ] Updates from inside the app
- [ ] Save all settings to a file and bring them back
- [ ] A simple mode with a PIN for children
- [ ] Continue watching, across apps that allow it
- [ ] More colours for the lights: finer steps in dark scenes, and films in HDR as the eye sees them
- [ ] Real colours of a console, through [HyperHDR](https://github.com/awawa-dev/HyperHDR) with a capture card
- [ ] Tested on TVs of other makes
- [ ] The newest texts in more languages

## Help

You do not have to write code:

- **Try it on your TV** and tell us the model, what worked and what did not. This helps most right now.
- **Add your country** or correct its channels: one line in `config.xml`.
- **Translate it.** The texts stand in `launcher/app/src/main/res/values/strings*.xml`.
- **Write code.** Open an issue first when it is something large, and run the tests before you send a pull request.

## Thanks and licences

TV Home is built on the launcher of [CleanYourTV](https://github.com/Gathin23/cleanyourtv) by Gathin. Thank you! Without it this
project would not exist.

- Code: [GNU General Public License 3.0](LICENSE). It is free to use, to change and to pass on. Whoever passes on a changed version
  has to publish its code under the same licence and keep the names of the authors.
- The parts from CleanYourTV: [MIT](LICENSE-CLEANYOURTV.txt)
- What you send in a pull request comes under the GPL 3.0 too, and stays yours
- Font Outfit: [SIL Open Font License](launcher/FONT-LICENSE-OFL.txt)
- Icons: [Fluent Emoji](launcher/ICONS-LICENSE-FLUENT-EMOJI.txt)
- Photos: [credits](wallpapers/CREDITS.md)
- Effects: they are part of [WLED](https://github.com/wled/WLED) and run on your controller
- Weather: data by [Open-Meteo](https://open-meteo.com) ([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/))
- Sounds: made by [a script](tools/sounds/make_sounds.py) in this repository

TCL, Google TV, YouTube, Netflix, Prime Video, Apple TV, PlayStation and the other names belong to their owners. This project is
not connected with any of them.
