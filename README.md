<div align="center">

# TV Home

**A calm home screen for your TV, and a wall that glows with it.**

A free launcher for Android TV and Google TV, with ambient light for [WLED](https://kno.wled.ge) strips, a lofi screen saver and your own films.<br>
Open source, 7 MB, without an account, tracking or advertisements of its own. It also works without an LED strip.

**[Download](https://github.com/DeegayuA/tv-home/releases/latest)** · **[Install in three steps](#install)** · [What the lights can and cannot follow](#what-the-lights-can-and-cannot-follow) · [Questions](#questions)

[![Version](https://img.shields.io/github/v/release/DeegayuA/tv-home?label=version&color=0E7490)](https://github.com/DeegayuA/tv-home/releases)
[![Build](https://img.shields.io/github/actions/workflow/status/DeegayuA/tv-home/build.yml?branch=main)](https://github.com/DeegayuA/tv-home/actions/workflows/build.yml)
[![Licence](https://img.shields.io/github/license/DeegayuA/tv-home?label=licence&color=1F2328)](LICENSE)

<img src="docs/lights.webp" width="880" alt="A TV on a wall shows a turning wheel of colours. The light on the wall around it has the same colours at every edge and turns with it.">

<sub>Filmed with a phone, while YouTube's own app played a 4K HDR video at 30 frames a second: hardly a delay that you can see on this TV.<br>
Here the light follows the small preview pictures of the video. How well it follows depends on [what you watch](#what-the-lights-can-and-cannot-follow).<br>
A 65-inch TCL C645 with Google TV (Android 12), 257 LEDs (WS2812B), WLED 16 on an ESP32. While you watch, it needs no HDMI box, capture card or computer.</sub>

**Do you like it? Press Star at the top of this page. It helps other people to find TV Home.**

</div>

> [!NOTE]
> **This is a beta.** The TV in the film is the only one it has been used on. It should start on Android 8 or newer.
> [Tell us](https://github.com/DeegayuA/tv-home/issues/new) how it goes on yours.

## A home screen with a few large tiles

Normal TV, YouTube, Netflix, the console: each has a tile with its name. Above them are new episodes, trailers and videos.
The light on the wall takes the colours of the picture.

<img src="docs/home-wall.webp" width="880" alt="The home screen on a TV on the wall, with the clock, round buttons and a row of large tiles. The picture on the screen is dark at the left, blue in the middle and pale orange further right. The light on the wall is blue at the left and orange at the right.">

<sub>A photo of the real TV, made with an early version (before 1.0.9): the light on the wall has the blue and the orange of the picture. Now it takes the colours at the edge of the screen. The artwork of films is blurred on this page, because it belongs to others.</sub>

<table>
<tr>
<td width="50%" valign="top">
<img src="docs/home.webp" alt="The home screen: the time, round buttons for lights, screen saver and settings, a large picture, and a row of large tiles with names">

**Every day.** Move, add, rename and remove the tiles with the remote.

</td>
<td width="50%" valign="top">
<img src="docs/festival.webp" alt="The home screen at Christmas: a string of lamps, two paper stars and falling snow">

**At Christmas.** One of eleven festival looks, by date or by your choice.

</td>
</tr>
</table>

## Every LED has its own colour

The wall is never one colour: each LED takes the colour of the part of the picture beside it. Here the screen saver plays one of
its calm videos from YouTube, a train on a rainy evening. The wall is warm yellow above the bright lamp at the top of the picture,
pale blue beside the blue windows, and red and yellow below.

<img src="docs/led-live.webp" width="880" alt="A TV on a wall shows a drawn picture of an empty train carriage in the evening: blue windows, a bright lamp at the top, and the time in a corner. The light on the wall around the TV has a different colour at every place: warm yellow above the lamp, orange and red at the corners, pale blue at the sides, red and yellow below. The colours change a little while the picture moves.">

<sub>A 65-inch TV with 257 LEDs, filmed with a phone at real speed in a lit room and steadied afterwards. On the screen is a video from YouTube, as the screen saver plays it. One word beside the clock is blurred: the name of the town.</sub>

**That video is the screen saver, in up to 4K.** It plays calm videos from YouTube: more than 70 chosen ones, such as lofi, nature,
cities at night, drives, the ocean and space, and black ones for OLED. The picture is as sharp as your TV and your internet allow,
or as you choose, and a data saver is there for a slow line. The lights look at the video about ten times a second, and the
clock with the weather stays on top. YouTube may show an advertisement.

Move over the home screen, and the wall takes the colours of each picture: yellow on one side, red on the other.

<img src="docs/home-live.webp" width="880" alt="A TV on a wall in a dim room shows the home screen of TV Home. The selection moves from one suggestion to the next. Each time the light on the wall around the TV changes to the colours at the edge of the new picture: first yellow with red on the left, then blue and violet. The large pictures on the screen are blurred.">

<sub>The same TV, filmed with a phone at real speed. The large pictures are blurred on purpose: they are covers of films and series, and not ours to show.</sub>

The TV itself does the work: it takes the colours round the edge of the picture, blends them for every LED, and sends them to WLED
over your home network, up to 60 times a second. If the colours stop coming, for example because the Wi-Fi is gone, the controller shows a soft
wave, and after 15 minutes at most it goes dark by itself.

### What the lights can and cannot follow

An app cannot see everything that a TV shows. Read this before you buy a strip:

| On the TV | The real picture? | On the wall |
| --- | --- | --- |
| Home screen, screen saver | **Yes** | The colours at the edge of the picture |
| YouTube, after you hold <kbd>Info</kbd> | **Yes** | The same. The video then plays inside TV Home: up to 1080p, no HDR, maybe advertisements |
| YouTube's own app, your own films | **In steps** | The colours of each scene, from small preview pictures or from the file |
| Normal TV, consoles, Netflix, Prime Video | **No** | Light that moves with the sound. The controller needs a microphone |

<details>
<summary>Every case in detail</summary>
<br>

| On the TV | The lights show |
| --- | --- |
| Home screen, screen saver | The real colours at the edge of the picture, for every LED. The app looks at a screen saver video from YouTube about ten times a second. Behind one of your own videos in the screen saver the wall keeps the colours of one picture of it. |
| YouTube, after you hold Info, or by itself when you choose that | The real colours at the edge of the picture, for every LED, read about 30 times a second. The video goes on at the same second in YouTube's own player inside TV Home. YouTube may show advertisements there, because that player is not signed in to your account. A few videos play only in YouTube's app. Back leads to YouTube again. "By itself" leaves out songs and videos shorter than three minutes. |
| YouTube's own app | The colours of the scene. They come from the small preview pictures of the video, one for every 1 to 10 seconds, and the light glides between them. In long videos a very short scene can be missed, and a cut can come early or late. For a video without such pictures, such as a live one, the light moves with the sound, in the colours of the video's cover. |
| Songs on YouTube | With "Picture and music": the colours of the video, and every beat runs through them. |
| Your own films, in the TV's player or VLC | The colours of every scene, read from the file: one picture every few seconds, with a glide between them. |
| HDMI (normal TV, consoles) | The colours of the home screen, moved by the sound. For games you can choose other colours, such as racing or nature. |
| Netflix, Prime Video and others | The colours of the home screen, or of the cover when the app gives one, moved by the sound. |

Instead of light that moves with the sound you can choose calm colours, soft white, a WLED effect or no light. "Picture and music"
needs no microphone in the controller: it uses the sound of the TV itself, when you allow it. You can choose it for YouTube, music,
your own films and the screen saver, but not for normal TV, consoles or Netflix.

For the real colours of a console you need extra hardware between the console and the TV.
[HyperHDR](https://github.com/awawa-dev/HyperHDR) is a good place to start.

</details>

### Choose a light, and see it at once

**The effects of your WLED, also for a single app.** The strip and the drawn TV show them while you choose.

<img src="docs/effects.webp" width="880" alt="The page for the light of one app: effect, speed, size, palette, colours and mirrored, beside a drawn TV whose strip shows the effect">

**A light for each thing.** YouTube, games, music and films each have their own. Press <kbd>Info</kbd> twice to switch the light off or on.

<img src="docs/lights-page.webp" width="880" alt="The page Lights: a drawn TV with glowing light around it, and one row for each kind of picture">

**The wall answers while you choose.** Here the brightness goes from 15% up to 100% and back down, and then the selection moves down the rows.

<img src="docs/lights-live.webp" width="880" alt="A TV on a wall shows the page Lights. The row Brightness goes from 15% up to 100% and back down, and the yellow light on the wall around the TV gets stronger and weaker with it. Then other rows are selected: the wall shows a rainbow while Colours and Movement are selected, and a dim red while Games is selected.">

<sub>The same TV, filmed with a phone at real speed.</sub>

## The lofi screen saver

Rain runs down the window, and behind it glow the soft lights of a city. Press OK to hear the rain, or choose soft music.

<img src="docs/lofi.webp" width="880" alt="The lofi screen saver Rainy city: drops of rain run down a window in front of the soft, round lights of a city at night.">

<sub>"Rainy city". The TV draws every drop live, without the internet, and the lights behind the TV take its colours.</sub>

<img src="docs/lofi-scenes.webp" width="880" alt="Four more scenes of the lofi screen saver: a moonlit sea, paper lanterns, a fireplace, and the weather outside">

<sub>Four more: Moonlit sea, Paper lanterns, Fireplace, and the weather outside your own window. The screen saver can also play calm videos from YouTube in up to 4K, or your own videos.</sub>

## Send a film from your phone

**Press "Add films", scan the code with your phone, choose a film.** The phone needs only its browser, and the film stays in your
home network. It can delete itself after you have watched it.

<img src="docs/films.webp" width="880" alt="The page My films on the TV, still empty: a tile Add films, and the words that the next screen shows how to send a film from a phone or a computer">

## Install

You need a TV or box with Android TV or Google TV, and a Mac or Linux computer in the same network.
With Windows or without a computer, use [a USB stick](INSTALL.md#without-a-computer).

1. **On the TV:** switch on "USB debugging" in the developer options.
2. **On the computer:** install [`adb`](https://developer.android.com/tools/releases/platform-tools). Download this repository (the
   button Code at the top, then Download ZIP) and `tv-home.apk` from the [newest release](https://github.com/DeegayuA/tv-home/releases/latest).
   Put the app file into the folder `tools`.
3. **Open a terminal in the folder `tools`** and run the line below. Write the network address of your TV instead of ADDRESS.
   The first time, the TV asks whether to let this computer in: choose Allow.

```bash
bash install.sh ADDRESS
```

[INSTALL.md](INSTALL.md) explains every click, and where to find the address. The old home screen stays on the TV, and you can
always [go back](INSTALL.md#go-back).

**For the light** you also need a strip whose LEDs each have their own colour, and a WLED controller that already works in the same
network. The TV finds it, helps you to count the LEDs, and learns the four corners.

**Dark by day?** At first the lights shine only from 17:30 to 6:30. "Only after dark" on the page Lights, under "More settings",
changes that.

<table>
<tr>
<td width="50%" valign="top">
<img src="docs/set-up.webp" alt="The page Set up this TV: seven steps, each with its reason, some of them done">

**Set up this TV.** Seven steps, and you can leave out any of them.

</td>
<td width="50%" valign="top">
<img src="docs/led-colours.webp" alt="The page Match the colours: test bars on the whole screen, and the strength of red, green and blue">

**Match the colours.** Change red, green and blue until the wall looks like the screen.

</td>
</tr>
</table>

## Questions

<details>
<summary>Will it work on my TV?</summary>
<br>

It is made for Android TV and Google TV. It does not work on Samsung and LG TVs, and Fire TV has not been tried. A few extras, such as
light that follows the brightness of the TV, work only on TVs from TCL.

</details>
<details>
<summary>Does it remove the advertisements of Google TV?</summary>
<br>

On the home screen, yes: you see TV Home instead. Nobody pays this project for the trailers and suggestions on it. Some of them come
from your apps, when you allow it, and those apps choose them. In other apps, no: YouTube and the others show what they always show.

</details>
<details>
<summary>Is there a delay?</summary>
<br>

You can hardly see one in the film at the top, beside a 4K HDR video on YouTube. That is one TV; others were not measured. The app sends
fewer updates when the TV is busy. If the light comes too early or too late on yours, you can move it by up to a second.

</details>
<details>
<summary>Does it work with Philips Hue or Hyperion?</summary>
<br>

No. The lights need a WLED controller.

</details>
<details>
<summary>Can I install it from Windows, or from a store?</summary>
<br>

There is no script for Windows, and the app is not in a store. Use a USB stick. From Android 13 on, a TV may refuse two of the steps to
an app that did not come from a store. Then you need the script on a Mac or Linux computer.

</details>
<details>
<summary>Why does a launcher ask for the accessibility service?</summary>
<br>

Some TVs do not let you choose another home screen. The service sees which buttons of the remote you press and which app is open, also
while you use another app. So the Home button opens TV Home, Info works for the lights, and the lights know what is on. It does not
read the screen, and buttons and apps are not sent to anybody.

</details>
<details>
<summary>I pressed Home, and the old home screen came. Why?</summary>
<br>

After a restart the TV's own home may show first: press Home once more. After an update of TV Home, Android switches the helper for the
Home button off. The install script switches it on again, and so does step 2 of "Set up this TV". An update from the maker of the TV
can also change what the Home button does.

</details>
<details>
<summary>How do I go back?</summary>
<br>

`bash install.sh ADDRESS --undo` puts the old settings back, and then you remove the app. Without a computer, removing the app is enough.

</details>
<details>
<summary>Does the screen saver use a lot of internet?</summary>
<br>

The drawn scenes need none; only the weather asks for its data. Videos from YouTube do: a 4K video can take 9 to 10 GB an hour, 1080p about
2 GB. The data saver plays small videos with about half a gigabyte an hour.

</details>
<details>
<summary>Is it in my language?</summary>
<br>

In part. Many of the older texts are translated. The newer pages, such as lights, films and the screen saver, are in English.

</details>

## Every feature

<details>
<summary>Light behind the TV</summary>

- **Every LED on its own**, sent straight from the TV to WLED. Choose 60, 30, 20, 15 or 10 updates a second, or let the app choose,
  up to 60
- **The real picture of a YouTube video:** hold Info, or let it happen by itself
- **Black stays dark**, and the black bars of films do not count
- **A choice for everything:** home screen, screen saver, normal TV, games, YouTube, music, films, your own films, and any single app
- **The built-in effects of your WLED controller**, with their sliders, switches, palette, colours and mirror
- **Movements through the colours:** soft waves, running light, flowing colours, sparkles, all of them by turns, or still
- **Picture and music:** the colours of the video, moved by every beat
- **Seven patterns for the sound:** soft waves, from the middle, flame, balls, loudness, puddles, ripples
- **Game colours:** racing, shooter, police, nature, night. No app can see the game, so you choose what fits it
- **Five ways to show colours:** exact, soft, vibrant, very vibrant, warm
- **For SDR or for HDR:** you choose, or on TVs from TCL the app does
- **Smoothness and timing** by your choice, and how often the lights take new colours from the picture: 1 to 30 times a second
- **Brightness from 1 to 100**, weaker light in films if you like, and weaker or stronger light in the screen saver. On TVs from TCL the light can follow the brightness of
  the TV. At first it is twice as bright as the TV by day and as bright as the TV at night. You can choose from half to eight times
  as bright
- **Info pressed twice:** lights off, or on, whatever is on the TV
- **More than one strip:** several controllers can show the same colours
- **Off by itself** when the TV sleeps, or after 15 minutes on the home screen without a press

</details>
<details>
<summary>Home screen</summary>
<br>

<img src="docs/settings.webp" width="880" alt="The page Settings: a drawn TV at the left shows the tiles and rows of the home screen, and the settings stand at the right">

<sub>The page Settings, behind the gear. The drawn TV at the left shows how many tiles and rows you have chosen.</sub>

- **Large tiles** for apps and HDMI sockets. A socket gets a tile when the TV tells apps about it, and a USB stick has one while it is plugged in
- **New episodes with dates, trailers and videos** above the tiles
- **All episodes of a programme** in one list, when YouTube has them
- **The most watched films and series on Netflix** in your country, with age ratings where Netflix gives them
- **Suggestions that learn on the TV.** The list of what you like stays there, and you can delete it
- **Weather beside the clock**, for the city of your time zone or a town that you choose
- **Eleven festival looks:** Christmas with snow, New Year, Vesak, Deepavali, Eid and more. The country decides which ones come by date;
  in most countries these are Christmas and New Year. You can choose any of them by hand, or none
- **Home Assistant from a button.** Your own dashboard, the normal web page, opens full screen, and the arrow keys move a pointer. It
  has not been tried with a real server yet, so your report would help
- **When you switch the TV on:** TV Home, normal television, or what the TV always did
- **Your look:** 4 to 7 tiles in a row, up to three more rows, 12 or 24 hours, animations on or off
- **Wallpapers:** eight landscape photos come with the app. Choose one in Settings, or all of them in turns
- **Brightness of the TV by the time of day** (TVs from TCL)

</details>
<details>
<summary>Lofi screen saver</summary>
<br>

<img src="docs/saver-page.webp" width="880" alt="The page of the screen saver: picture, sound, brightness, clock, quality and data saver">

<sub>The page of the screen saver, behind the moon: picture, sound, brightness, clock, quality and data saver.</sub>

- **Five drawn scenes:** rainy city, moonlit sea, paper lanterns, fireplace, and the weather outside. The app draws them in up to
  720p, in less on a slow TV, and makes them larger. Only the videos can be in 4K
- **Sounds made for this project:** rain, sea, fire, quiet evening, soft music, or no sound
- **More than 70 chosen videos from YouTube:** lofi, colourful, calm, black for OLED, nature, cities at night, drives, ocean, space,
  fireplaces, short cartoons. YouTube may show an advertisement
- **Your own videos**, sent from the phone. They need no internet
- **The quality** goes by the speed of your internet, or up to a limit that you choose
- **With the remote:** left and right change the scene, up and down the video or the sound, OK the sound on or off
- **Bookmarks:** hold OK on a video that you like. From then on every second video is one of your bookmarked ones
- **Darker than the TV**, if you like, and the lights get darker with it

</details>
<details>
<summary>Your own films</summary>

- **From a phone or a computer** in the same home network, with the browser. Keep the page on the TV open until it says Done
- **mkv, mp4, m4v, mov, ts, m2ts, webm, avi**, and srt for subtitles
- **Delete** films on the phone or the TV, and rename them on the phone
- **Afterwards you choose:** keep the film, delete it one day after you have watched it, delete it after 7 or 30 days, or play it as
  the screen saver
- **On TVs from TCL** they play in the TV's own player, with 4K and HDR as they are. Films with Dolby Digital Plus sound open in VLC,
  if you have it. On other TVs, install VLC
- The connection inside your home is not encrypted

</details>
<details>
<summary>Suggestions for 34 countries, and how to add yours</summary>
<br>

The time zone of the TV says which country it is. The TV tile shows new programmes from the channels of these countries so far:

Argentina, Australia, Bangladesh, Brazil, Canada, Colombia, Egypt, France, Germany, India, Indonesia, Ireland, Italy, Japan,
Malaysia, Mexico, Nepal, Nigeria, Pakistan, the Philippines, Poland, Portugal, Saudi Arabia, South Africa, South Korea, Spain,
Sri Lanka, Sweden, Thailand, Turkey, the United Arab Emirates, the United Kingdom, the United States and Vietnam.

Everywhere else the tile shows new videos of the channels that you watch most. **Is your country missing, or a channel wrong?**
It is one line in [`config.xml`](launcher/app/src/main/res/values/config.xml), and a good first contribution.

</details>

## Privacy

This project has no server, and nothing is sent to its author. The [privacy policy](PRIVACY.md) has the details. From the next
version on, the list of the songs that were played in YouTube on this TV stays on the TV, and you can empty it on the page of the
screen saver.

<details>
<summary>What you allow, and which services the TV asks</summary>
<br>

| Permission | Why |
| --- | --- |
| Accessibility service | It sees which buttons of the remote you press and which app is open, also while you use another app. So Home opens TV Home, and Info works for the lights. It does not read the screen. |
| Notification access | Without this access, Android does not tell an app which title is playing. The app does not read your notifications. |
| TV listings | To show what your apps suggest to you. |
| Files | For your own films in the TV's memory. |
| Location | Only for the name of your Wi-Fi. The app never asks for it. You can allow it in the settings of the TV. |
| Microphone | Android asks for this when an app wants to know how loud the TV plays. Only for "Picture and music", and only when you choose it. Nothing is recorded or sent. |
| Modify system settings | Only for the row "Starts by itself" of the screen saver's page: after how many minutes the TV starts it. Off until you switch it on, on the TV's own page. Some TVs have no such page: there a computer allows it once, see "When the screen saver starts" below. |

- **YouTube:** the public lists of channels, among them the channels that you watch often, and the title of the YouTube video that
  plays, to find its preview pictures and its channel. The videos of the screen saver, and those after you held Info, play in
  YouTube's own player
- **Netflix:** its public list of the most watched titles
- **[Open-Meteo](https://open-meteo.com):** the name of the town, for the weather. You can switch this off
- **The apps on your TV:** the pictures of what they suggest, from the address that the app gives, when you allow TV listings
- **In your own network:** the lights, and your Home Assistant when you give its address
- **A website that you put on Home** (from the next version on): the TV loads it from its own server when you open its tile, as a
  browser does
- **Media servers at home** (from the next version on): the app asks the home network for media servers only while the page
  "Home servers" is open, and speaks only to the server that you open

</details>

## What comes next

**Built, and in the next version:**

- **A website as a tile.** Give an address and a name, and the site opens full screen. The arrow keys move a pointer, OK presses, and
  a video of the page can take the whole screen. Hold OK, and the arrow keys go to the page itself, for a site that was made for a
  remote. The lights take the colours of the page. A web page is drawn like the home screen:
  on most TVs in 1080p and without HDR
- **A music effect of WLED over the picture.** With "Picture and music" the lights keep the true colours of the video, and one of
  the controller's own music effects makes them brighter with the sound. Every song gets another effect, from all of them or from
  those that you tick. This needs WLED 16, a microphone in the controller and a single controller; else the app does it with the
  sound of the TV, as now
- **Dark bars stay dark** when a subtitle stands in them
- **When the screen saver starts** can be changed on its own page: after 2 to 60 minutes without a press. Android asks you once
  to allow that, on the TV's page "Modify system settings". Some TVs have no such page, and TV Home says so. There a computer
  allows it once: `adb shell appops set com.gathin.tvhome WRITE_SETTINGS allow`
- **Your songs in the screen saver.** Choose "Your songs", and the screen saver plays the songs that were played in YouTube on
  this TV, in any order and each with its own sound. TV Home is not signed in to YouTube: it cannot read your lists there,
  advertisements can come, and some songs play only in YouTube's own app
- **Films from a NAS or a computer at home.** "My films" finds the media servers in your home network that speak DLNA, and plays
  their films in its own player. Plex and Jellyfin need their DLNA switch on, and folders with a password, such as Windows shares,
  are not read

**Ideas, not promises.** [Tell us](https://github.com/DeegayuA/tv-home/issues/new) which one you want first, or build it.

- [ ] Real colours of a console, through [HyperHDR](https://github.com/awawa-dev/HyperHDR) with a capture card
- [ ] Finer steps of light in dark scenes, and better colours for films in HDR
- [ ] Tests on TVs from other makers
- [ ] Updates from inside the app
- [ ] Save all settings to a file and bring them back
- [ ] A simple mode with a PIN for children
- [ ] Continue watching, across apps that allow it
- [ ] The newest texts in more languages

## Help and build

**Try it on your TV and [tell us the model](https://github.com/DeegayuA/tv-home/issues/new).** This helps most right now. Channels, translations and code are welcome too.
More than 500 tests run after every push to `main`.

<details>
<summary>Build it, change it or translate it</summary>
<br>

You need Java 17 and the Android SDK:

```bash
cd launcher
./gradlew testReleaseUnitTest lintRelease assembleRelease
```

In a copy of this repository on GitHub the workflow does the same after every push to `main`. It needs a secret `SIGNING_KEY`: a debug
keystore of your own (password `android`), as base64. Android installs an update only over an app with the same key. So you cannot
install your own build over the app from the releases. Remove that app first.

`gh workflow run build.yml` also starts the app on a virtual TV and takes pictures of it.

You can change most things on the TV. The rest is in [`config.xml`](launcher/app/src/main/res/values/config.xml) and needs a build
of your own:

| Setting | What it does |
| --- | --- |
| `dock_apps` | the tiles and their order |
| `launch_actions` | which HDMI socket a tile opens |
| `shelf_feeds` | the YouTube channels above each tile, also for one country only (`tv@FR`) |
| `hidden_apps` | apps that are not shown |
| `app_keys` | what a held button does |

The texts for a translation are in `launcher/app/src/main/res/values/strings*.xml`. Open an issue first when your change is large, and
run the tests before you send a pull request.

</details>

## Thanks and licences

TV Home is built on the launcher of [CleanYourTV](https://github.com/Gathin23/cleanyourtv) by Gathin. Thank you! Without it this
project would not exist. The code is free under the [GPL 3.0](LICENSE).

<details>
<summary>All licences and credits</summary>

- Code: [GNU General Public License 3.0](LICENSE). It is free to use, to change and to pass on. Whoever passes on a changed version
  has to share its code under the same licence and keep the names of the authors
- The parts from CleanYourTV: [MIT](LICENSE-CLEANYOURTV.txt)
- What you send in a pull request comes under the GPL 3.0 too, and stays yours
- Font Outfit: [SIL Open Font License](launcher/FONT-LICENSE-OFL.txt)
- Icons: [Fluent Emoji](launcher/ICONS-LICENSE-FLUENT-EMOJI.txt)
- Photos: [credits](launcher/app/src/main/assets/wallpapers/CREDITS.md)
- Effects: they are part of [WLED](https://github.com/wled/WLED) and run on your controller
- Weather: data by [Open-Meteo](https://open-meteo.com) ([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/))
- Sounds: made by [a script](tools/sounds/make_sounds.py) in this repository

TCL, Google TV, YouTube, Netflix, Prime Video, Apple TV, PlayStation and the other names belong to their owners. This project is
not connected with any of them.

</details>

<div align="center">

**[Install it](#install), or press Star at the top of this page.**<br>
The more people find TV Home, the more TVs it is tried on.

</div>
