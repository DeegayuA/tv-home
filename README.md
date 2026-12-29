<div align="center">

# TV Home

**A calm home screen for your TV, and a wall that glows with it.**

A free launcher for Android TV and Google TV, with ambient light for [WLED](https://kno.wled.ge) strips, a lofi screen saver and your own films.<br>
Open source, 11.6 MB, without an account, tracking or advertisements of its own. It also works without an LED strip.

**[Download](https://github.com/DeegayuA/tv-home/releases/latest)** · **[Install in three steps](#install)** · [Which TVs](#which-tvs) · [New in 1.1.13](#new-in-version-1113) · [What the lights can and cannot follow](#what-the-lights-can-and-cannot-follow) · [Questions](#questions)

[![Version](https://img.shields.io/github/v/release/DeegayuA/tv-home?label=version&color=0E7490)](https://github.com/DeegayuA/tv-home/releases)
[![Build](https://img.shields.io/github/actions/workflow/status/DeegayuA/tv-home/build.yml?branch=main)](https://github.com/DeegayuA/tv-home/actions/workflows/build.yml)
[![Licence](https://img.shields.io/github/license/DeegayuA/tv-home?label=licence&color=1F2328)](LICENSE)

<img src="docs/saver-live.webp" width="880" alt="A TV on a wall shows six videos, one after another: blue mountains at sunrise, white frost, a snowy peak in golden light, red autumn leaves, green jellyfish, and an astronaut in a violet sea under the stars. The time, the weather and the date stand in a corner of the screen. Each time the light on the wall around the TV takes the colours of the picture: blue, white, pale gold, red, green, violet.">

<sub>The screen saver of TV Home, with six of its videos from YouTube. Every LED on the wall takes the colour of the picture beside it.<br>
Filmed with a phone at real speed, then steadied and cut to six short pieces. One word beside the clock is blurred: the name of the town. The videos belong to their makers.<br>
A 65-inch TCL C645 with Google TV (Android 12), 257 LEDs (WS2812B), WLED 16 on an ESP32. While you watch, it needs no HDMI box, capture card or computer.<br>
How well the light follows depends on [what you watch](#what-the-lights-can-and-cannot-follow).</sub>

**Do you like it? Press Star at the top of this page. It helps other people to find TV Home.**

</div>

> [!NOTE]
> **This is a beta.** TV Home has been in long use on one TV only, the TCL in the films. It is made for Android TV and Google TV
> from Android 8 on. Its home screen is built on the launcher of CleanYourTV, and the users of that project have sent in records
> of many more TVs: see [Which TVs](#which-tvs). [Tell us](https://github.com/DeegayuA/tv-home/issues/new) how it goes on yours.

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

<sub>A 65-inch TV with 257 LEDs, filmed with a phone at real speed in a lit room and steadied afterwards. On the screen is a video from YouTube, as the screen saver played it before the date came under the clock. One word beside the clock is blurred: the name of the town.</sub>

**That video is the screen saver.** It can play calm videos from YouTube: more than 70 chosen ones, such as lofi, nature,
cities at night, drives, the ocean and space, and black ones for OLED. The app loads each video in up to 4K, in less when your
internet is slow or when you choose less, and a data saver is there for a slow line. The TV draws the video inside TV Home, like
the home screen: on most TVs in 1080p and without HDR. The lights look at the video about ten times a second, and the clock with
the weather and the date stays on top. YouTube may show an advertisement.

At first the screen saver shows a drawn scene, "Rainy city", without sound. For the videos, choose a kind of videos in the row
"Picture" on its page, or press left or right in the screen saver.

Move over the home screen, and the wall takes the colours of each picture: yellow on one side, red on the other.

<img src="docs/home-live.webp" width="880" alt="A TV on a wall in a dim room shows the home screen of TV Home. The selection moves from one suggestion to the next. Each time the light on the wall around the TV changes to the colours at the edge of the new picture: first yellow with red on the left, then blue and violet. The large pictures on the screen are blurred.">

<sub>The same TV, filmed with a phone at real speed. The large pictures are blurred on purpose: they are covers of films and series, and not ours to show.</sub>

The TV itself does the work: it takes the colours round the edge of the picture, blends them for every LED, and sends them to WLED
over your home network, up to 60 times a second. If the colours stop coming, for example because the Wi-Fi is gone, the controller shows a soft
wave, and after 15 minutes at most it goes dark by itself.

### Hardly a delay beside a 4K HDR video

An app cannot see the picture of YouTube's own app ([why?](#questions)). So TV Home takes the colours of each scene from the
small preview pictures of the video, and the light glides from one to the next.

<img src="docs/lights.webp" width="880" alt="A TV on a wall shows a turning wheel of colours. The light on the wall around it has the same colours at every edge and turns with it.">

<sub>Filmed with a phone, while YouTube's own app played a 4K HDR video at 30 frames a second: hardly a delay that you can see on this TV.<br>
How well the light follows depends on what you watch. The table below says it.</sub>

### What the lights can and cannot follow

An app cannot see everything that a TV shows. Read this before you buy a strip:

| On the TV | The real picture? | On the wall |
| --- | --- | --- |
| Home screen, screen saver | **Yes** | The colours at the edge of the picture |
| YouTube, after you hold <kbd>Info</kbd> | **Yes** | The same. The video then plays inside TV Home: up to 1080p, no HDR, no subtitles, maybe advertisements |
| YouTube's own app, your own films | **In steps** | The colours of each scene, from small preview pictures or from the file. Not for a film from a media server at home: behind it the lights keep the colours of the home screen |
| Normal TV, consoles, Netflix, Prime Video | **No.** With a camera: **yes** | Light that moves with the sound. The controller needs a microphone. With [a camera that looks at the TV](#a-camera-for-everything-else): the real colours, not yet tried with a real camera |

<details>
<summary>Every case in detail</summary>
<br>

| On the TV | The lights show |
| --- | --- |
| Home screen, screen saver | The real colours at the edge of the picture, for every LED. The app looks at a screen saver video from YouTube about ten times a second. Behind one of your own videos in the screen saver the wall keeps the colours of one picture of it. |
| YouTube, after you hold Info, or by itself when you choose that | The real colours at the edge of the picture, for every LED, read about 30 times a second. The video goes on at the same second in YouTube's own player inside TV Home. YouTube may show advertisements there, because that player is not signed in to your account, and it shows no subtitles. A few videos play only in YouTube's app. Back leads to YouTube again. "By itself" leaves out songs and videos shorter than three minutes. |
| YouTube's own app | The colours of the scene. They come from the small preview pictures of the video, one for every 1 to 10 seconds, and the light glides between them. In long videos a very short scene can be missed, and a cut can come early or late. For a video without such pictures, such as a live one, the light moves with the sound, in the colours of the video's cover. With [a camera](#a-camera-for-everything-else): the real colours. |
| Songs on YouTube | With "Picture and music": the colours of the video, and every beat runs through them. |
| Your own films | The colours of every scene, read from the file: one picture every few seconds, with a glide between them. This holds in TV Home's own player, in the TV's player and in VLC. With [a camera](#a-camera-for-everything-else): the real colours at every moment. |
| Films from a media server at home | The colours of the home screen. Such a film is not a file on the TV, so the app cannot read its scenes. With [a camera](#a-camera-for-everything-else): the real colours. |
| HDMI (normal TV, consoles) | The colours of the home screen, moved by the sound. For games you can choose other colours, such as racing or nature. With [a camera](#a-camera-for-everything-else): the real colours. |
| Netflix, Prime Video and others | The colours of the home screen, or of the cover when the app gives one, moved by the sound. With [a camera](#a-camera-for-everything-else): the real colours. |

Instead of light that moves with the sound you can choose calm colours, soft white, a WLED effect or no light. "Picture and music"
needs no microphone in the controller: it uses the sound of the TV itself, when you allow it. You can choose it for YouTube, music,
your own films and the screen saver, but not for normal TV, consoles or Netflix.

For the real colours of a console you need extra hardware: [a camera](#a-camera-for-everything-else) that looks at the TV,
or a device between the console and the TV. For the device,
[HyperHDR](https://github.com/awawa-dev/HyperHDR) is a good place to start.

</details>

### A camera for everything else

No app may read the picture of an HDMI socket, a game console,
Netflix or YouTube's own app. A camera that looks at the TV can see all of them, and the lights get the real colours.

The TV shows stripes and colours for 15 to 40 seconds. Meanwhile the camera learns which part of its picture is which part of the
screen. It may stand at any side, turned or upside down, but the TV should fill most of its picture. When you move the camera, let
it learn again.

**So far it has been tried only with cameras that a computer imitates: nobody has used it with a real camera yet.**

- **What you need:** one of these cameras
  - A USB webcam at the TV, one that needs no driver ("UVC"). A normal one stands in front of the TV, and one with a very wide lens
    can sit on top of it. Some TVs may not let apps use a USB camera
  - An old phone with an app that sends its camera into your home network as MJPEG, for example IP Webcam on Android
  - Another camera in your home network that has such an address
- **A small grey mark stays at the edge of the screen** while the camera is in use, about 5 x 3 cm on a 65-inch TV. A webcam makes its
  picture brighter and darker as it likes, and the mark tells the app how much. On an OLED TV, a thing that stands still for a long
  time is not ideal
- **The lights are as late as the camera:** about 0.15 to 0.25 seconds with a USB camera, and more over Wi-Fi
- **The pictures are never kept and never sent on.** The app looks at each one in memory and forgets it at once. It uses the camera
  only while its page "Camera" is open, which shows the picture so that you can aim, and while the lights need it: not on Home, not in
  the screen saver, and not while the TV sleeps.
  From Android 12 on, Android shows its green dot while a USB camera is open. An app on a phone may keep the
  phone's own camera open until you stop it there

### Choose a light, and see it at once

**The effects of your WLED, also for a single app.** The strip and the drawn TV show them while you choose.

<img src="docs/effects.webp" width="880" alt="The page for the light of one app: effect, speed, size, palette, colours and mirrored, beside a drawn TV whose strip shows the effect">

**A light for each thing.** YouTube, games, music and films each have their own. Press <kbd>Info</kbd> twice to switch the light off or on.
In a game on a console, hold it for the next light.

<img src="docs/lights-page.webp" width="880" alt="The page Lights: a drawn TV with glowing light around it, and one row for each kind of picture">

<sub>This picture is from an earlier version. The page now has two more rows, "Exact colours in YouTube" and "Camera".</sub>

**The wall answers while you choose.** Here the brightness goes from 15% up to 100% and back down, and then the selection moves down the rows.

<img src="docs/lights-live.webp" width="880" alt="A TV on a wall shows the page Lights. The row Brightness goes from 15% up to 100% and back down, and the yellow light on the wall around the TV gets stronger and weaker with it. Then other rows are selected: the wall shows a rainbow while Colours and Movement are selected, and a dim red while Games is selected.">

<sub>The same TV, filmed with a phone at real speed.</sub>

## The lofi screen saver

Rain runs down the window, and behind it glow the soft lights of a city. Press OK to hear the rain, or choose soft music.

<img src="docs/lofi.webp" width="880" alt="The lofi screen saver Rainy city: drops of rain run down a window in front of the soft, round lights of a city at night.">

<sub>"Rainy city". The TV draws every drop live, without the internet, and the lights behind the TV take its colours.</sub>

<img src="docs/lofi-scenes.webp" width="880" alt="Four more scenes of the lofi screen saver: a moonlit sea, paper lanterns, a fireplace, and the weather outside">

<sub>Four more: Moonlit sea, Paper lanterns, Fireplace, and the weather outside your own window. The screen saver can also play calm videos from YouTube, or your own videos.</sub>

## Send a film from your phone

**Press "Add films", scan the code with your phone, choose a film.** The phone needs only its browser, and the film stays in your
home network. Keep the page on the TV and the page on the phone open, and the phone's screen on, until the film is on the TV. It
can delete itself after you have watched it.

**Films on a NAS or a computer at home need no sending.** "Home servers" on the same page finds the media servers (DLNA) in your
home network and plays their films.

<img src="docs/films.webp" width="880" alt="The page My films on the TV, still empty: the tiles Add films and Home servers, and the words that the next screen shows how to send a film from a phone or a computer">

## Which TVs

**Made for a TV or a box with Android TV or Google TV, from Android 8 on.**

TV Home itself has been in long use on one TV only: a 65-inch TCL C645 with Google TV (Android 12). The test version 1.1.6 was
also installed on one TV of another maker, and there the Menu button and HDMI did not work. Version 1.1.10 has a repair for both,
but so far it has been tried on virtual TVs only, with stand-ins for the parts of such a TV. Its home screen is built on the
launcher of [CleanYourTV](https://github.com/Gathin23/cleanyourtv), though, and that project has records of many more TVs. Its
users have sent it lists for **568 models from 156 brands**. Each list says which preinstalled apps one owner switched off on
that TV. Many notes also say how its launcher went there, and about 50 say that it was not installed or could not be. 532 of
the lists are for Android 8 or newer without Fire OS. The README of CleanYourTV names anything with Android TV or Google TV as
supported, and Android 8 as the lowest version for its launcher.

| Brand | Lists | Brand | Lists | Brand | Lists |
| --- | ---: | --- | ---: | --- | ---: |
| TCL | 98 | Skyworth | 20 | Panasonic | 8 |
| Sony | 54 | SHARP | 13 | Toshiba | 7 |
| Xiaomi | 47 | Haier | 11 | Thomson | 6 |
| Philips | 29 | BenQ | 8 | NVIDIA Shield | 4 |
| Hisense | 22 | JVC | 8 | Google | 3 |

<sub>Fifteen of the 156 brands, with the number of lists of each in December 2026, from [the README of CleanYourTV](https://github.com/Gathin23/cleanyourtv#supported-tvs): the thirteen with the most lists apart from Amazon's Fire TV (9) and XGIMI, whose nine lists are for projectors, and two more that many people ask about. The numbers count every list of a brand, also the few for Fire TV and for Android 7 or older. All models are in [its table](https://github.com/Gathin23/cleanyourtv/blob/main/examples/README.md).<br>
These are records of what its users did on those TVs. They are not tests of TV Home.</sub>

| Your TV | What to expect |
| --- | --- |
| Android TV or Google TV, Android 8 or newer | The home screen is built on the launcher of CleanYourTV, so it should start where that one does. This is expected, not tested: TV Home has changed that launcher and added much to it. The lights, the screen saver and the films are TV Home's own additions, tried on one TV. What the Menu button and HDMI do on TVs of other makers was tried on virtual TVs only. The Source button could not be tried there: a virtual TV keeps it for itself |
| A TV from TCL with Android TV or Google TV | Probably also a few extras, such as light that follows the brightness of the TV, SDR or HDR chosen by the app, and the brightness of the TV by the time of day. They use a part of TCL's own software and have been tried on one TV |
| Fire TV | Not tried. Fire OS does not let another app be the home screen. CleanYourTV reports one exception, a Fire TV Stick 4K of the second generation (2023, Fire OS 8): there its launcher still runs on top of Amazon's home, with a setting for that. Nearly all its other Fire TV lists only switch apps off |
| A few TCL sets made for China | They refuse every other home screen, says CleanYourTV |
| Samsung, LG, Roku, Vizio, Hisense with VIDAA | No. They are not Android TV |

**Is your model in the table of CleanYourTV?** Look at its Android version and its notes: they say what that TV needed, and
sometimes that the launcher could not be installed. Then [tell us the model](https://github.com/DeegayuA/tv-home/issues/new) and
how TV Home goes on it.

## Install

You need a TV or box with Android TV or Google TV (Android 8 or newer), and a Mac or Linux computer in the same network.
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
network. The TV finds it, helps you to count the LEDs, and learns the four corners. You can also type its address
when the search finds nothing.

**Dark by day?** At first the lights shine only from 17:30 to 6:30. "Only after dark" on the page Lights, under "More settings",
changes that. Lights that you switch on by hand shine by day too, until the TV goes to sleep: press <kbd>Info</kbd> twice.

<table>
<tr>
<td width="50%" valign="top">
<img src="docs/set-up.webp" alt="The page Set up this TV: seven steps, each with its reason, some of them done">

**Set up this TV.** Seven steps, six on Android 8.0, and you can leave out any of them.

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

It is made for Android TV and Google TV, from Android 8 on: see [Which TVs](#which-tvs). It does not work on Samsung and LG TVs, and
Fire TV has not been tried. A few extras, such as light that follows the brightness of the TV, need TCL's own software: they have
been tried on one TV from TCL.

</details>
<details>
<summary>Does it remove the advertisements of Google TV?</summary>
<br>

On the home screen, yes: you see TV Home instead. Nobody pays this project for the trailers and suggestions on it. Some of them come
from your apps, when you allow it, and those apps choose them. In other apps, no: YouTube and the others show what they always show.

</details>
<details>
<summary>Why do the lights see the real picture of the screen saver, but not that of YouTube's own app?</summary>
<br>

The screen saver is a part of TV Home, and so is the player that opens when you hold Info. An app may look at its own window, so
the lights get the real picture there. YouTube's app hands its video to the chip of the TV, which puts it on the screen past
Android. That is how you get 4K and HDR. But in every copy of the screen the video is black.

Measured on the TCL C645 with the same video in both players, where 0 is black and 255 is white: a copy of the screen had an
average brightness of 73 in TV Home's player and of 6 in YouTube's app. A screen recording was black there too. The TV has tools that
can read the video, and keeps them for the apps of its maker. So no app from a store can see it on this TV.

For the exact colours, hold Info on the video, or choose "By itself" at "Exact colours in YouTube" on the page "Lights".
[A camera](#a-camera-for-everything-else) can look at YouTube's own app too, but nobody has tried that with a real camera yet.

</details>
<details>
<summary>Is there a delay?</summary>
<br>

You can hardly see one in [the film of the wheel of colours](#hardly-a-delay-beside-a-4k-hdr-video), beside a 4K HDR video on YouTube. That is one TV; others were not measured. The app sends
fewer updates when the TV is busy. For videos in YouTube's app and for your own films you can move the light by up to a second, if it comes too early or
too late on your TV.

</details>
<details>
<summary>Why do the lights come on although the TV is off?</summary>
<br>

That is WLED, not TV Home: after a power cut or a restart it switches the strip on by itself. In WLED, open Config, "LED &
Hardware", part "Power up": take away the tick at "Turn LEDs on after power up/reset", and set "Apply preset at boot" to 0. TV Home
switches the lights on when it needs them. If the controller restarts while the TV is on, the lights usually come back by themselves within
about five minutes (from version 1.1.11 on; before that they stay dark until you open another app).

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

`bash install.sh ADDRESS --undo` puts the old settings back, and then you remove the app. It needs the file `tv-home-before-….txt`
that the script wrote into the folder `tools`, so keep that folder. Without a computer, removing the app is enough.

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

## New in version 1.1.13

A small update after 1.1.10. Nobody has tried these changes on a real TV yet. The wallpaper, the lights and "About this TV" were
tried on virtual TVs, the rest only in tests of the code:

- **Your wallpaper is there after the TV starts**, also on a TV where Home starts before it can read the file
- **"Continue watching"** appears only with suggestions that you have begun to watch
- **More menu buttons work.** Where the TV knows the menu button under another name, such as "Settings" or "Contents menu", it opens
  the little menu of the gear on Home too
- **HDMI on some TVs from other makers:** where a tile opens the TV's own home screen, TV Home no longer takes the maker's settings app
  for it
- **The lights come back by themselves**, usually within about five minutes, when their controller restarts while the TV is on
- **"About this TV" says more:** the home screens of the TV, the apps that can show HDMI, and the last buttons that you pressed
- **The newest of CleanYourTV**, up to 29 December 2026

## New in version 1.1.10

The public version before it was 1.0.100. New since then:

- **A camera can give the lights the real colours** of normal TV, consoles, Netflix and YouTube's own app: a USB webcam, or a camera
  in your home network, such as an old phone. It has been tried only with cameras that a computer imitates, never with a real one.
  See [A camera for everything else](#a-camera-for-everything-else)
- **The Menu button** on Home opens the little menu of the gear
- **For TVs from other makers:** an HDMI tile that cannot open its socket directly opens the TV's own list of sources, or the TV's
  own home screen. This was tried on virtual TVs only. The Source button on Home opens such a list too, where the TV passes this
  button on to an app. That could not be tried yet: a virtual TV keeps this button for itself
- **"About this TV" in Settings** shows what the TV is, and the name of each button that you press. Take a photo of it when
  something does not work
- **The wallpaper list shows a small picture** of every photo, and eight photos from Patagonia are new
- **The address of the lights** can be typed when the search finds nothing. When your router gives them another address later, TV Home
  finds them again by their name
- **On a TV with 1 GB of memory** the videos of the screen saver come in Full HD at most, unless you choose more
- **The newest of CleanYourTV**, up to 27 December 2026

## New in version 1.0.100

The public version before it was 1.0.90. New since then:

- **In a game on a console, hold Info** and the lights go on to the next mode: racing, shooter, police, nature, night, calm colours,
  soft white, and then as on Home again. Its name stands on the screen for a moment
- **The screen saver listens to the remote from its first moment**, also on a TV with a slow graphics chip
- **Home always starts with a tile lit.** When other apps changed at the same moment, it could come up without one, and OK did nothing
- **The lights shine through the whole screen saver**, also when it starts 15 minutes or more after the last press
- **A film that you pause** keeps its colours on the wall, also when it opens paused or comes back after standby
- **When a server at home does not answer, the TV says so**, and a film that could not be opened keeps its place
- **Websites as tiles** have a white ground as in every browser, find names such as nas.lan at home, and ask before you remove them
- **Upright photos from a phone** work as wallpaper
- **Long names in the settings** become smaller before they are cut

The notes of [each release](https://github.com/DeegayuA/tv-home/releases) have the rest.

## Every feature

<details>
<summary>Light behind the TV</summary>

- **Every LED on its own**, sent straight from the TV to WLED. Choose 60, 30, 20, 15 or 10 updates a second, or let the app choose,
  up to 60
- **The real picture of a YouTube video:** hold Info, or let it happen by itself
- **Black stays dark**, and the black bars of films do not count. A subtitle in a bar does not change that, as long as the film
  itself is lit from side to side and the subtitle is narrower than three quarters of the picture
- **A choice for everything:** home screen, screen saver, normal TV, games, YouTube, music, films, your own films, and any single app
- **The built-in effects of your WLED controller**, with their sliders, switches, palette, colours and mirror
- **Movements through the colours:** soft waves, running light, flowing colours, sparkles, all of them by turns, or still
- **Picture and music:** the colours of the video, moved by every beat
- **A music effect of WLED over the picture.** With "Picture and music" the lights keep the true colours of the video, and one of
  the controller's own music effects makes them brighter with the sound. Every song gets another effect, from all of them or from
  those that you tick. This needs WLED 16, a microphone in the controller, and a single controller with one segment and without a
  PIN on its settings. Without these the app moves the lights itself, with the sound of the TV
- **Seven patterns for the sound:** soft waves, from the middle, flame, balls, loudness, puddles, ripples
- **Game colours:** racing, shooter, police, nature, night. No app can see the game, so you choose what fits it. While you play on
  a console, hold Info for the next one. After the last come calm colours and soft white
- **Five ways to show colours:** exact, soft, vibrant, very vibrant, warm
- **For SDR or for HDR:** you choose, or on TVs from TCL the app does
- **Smoothness and timing** by your choice, and how often the lights take new colours from the picture: 1 to 30 times a second
- **Brightness from 1 to 100**, weaker light in films if you like, and weaker or stronger light in the screen saver. On TVs from TCL the light can follow the brightness of
  the TV. At first it is twice as bright as the TV by day and as bright as the TV at night. You can choose from half to eight times
  as bright
- **Info pressed twice:** lights off, or on, whatever is on the TV. Without an Info button, hold OK on the round button for the
  lights on the home screen
- **More than one strip:** several controllers can show the same colours
- **Your WLED keeps its settings:** TV Home saves nothing in the controller, except the number of LEDs when you change it in
  "Set up the LEDs". Switch the lights off in TV Home, and the controller gets its own colours and effect back, but stays dark
- **Off by itself** when the TV sleeps, or after 15 minutes on the home screen without a press

</details>
<details>
<summary>Home screen</summary>
<br>

<img src="docs/settings.webp" width="880" alt="The page Settings: a drawn TV at the left shows the tiles and rows of the home screen, and the settings stand at the right">

<sub>The page Settings, behind the gear. The drawn TV at the left shows how many tiles and rows you have chosen.</sub>

- **Large tiles** for apps and HDMI sockets. A socket that the TV tells apps about gets a tile once TV Home has found something
  connected to it, or when somebody gave it a name; if no socket is like that, every socket gets one. A USB stick has a tile while
  it is plugged in, if the TV has an app that can open it: the media player of a TCL TV, VLC or Kodi
- **Menu and Source:** on Home, Menu opens the little menu of the gear. On TVs without Google's home screen, Source opens the list of
  sources, where the TV passes this button on to an app, and the little menu also has a row for the TV's own home screen
- **About this TV**, in Settings: what the TV is, and the name of each button that you press. A photo of it helps when something does
  not work
- **New episodes with dates, trailers and videos** above the tiles
- **All episodes of a programme** in one list, when YouTube has them
- **The most watched films and series on Netflix** in your country, with age ratings where Netflix gives them
- **Suggestions that learn on the TV.** The list of what you like stays there, and you can delete it
- **Weather beside the clock**, for the city of your time zone or a town that you choose
- **Eleven festival looks:** Christmas with snow, New Year, Vesak, Deepavali, Eid and more. The country decides which ones come by date;
  in most countries these are Christmas and New Year. You can choose any of them by hand, or none
- **Home Assistant from a button.** Your own dashboard, the normal web page, opens full screen, and the arrow keys move a pointer. It
  has not been tried with a real server yet, so your report would help
- **A website as a tile.** Give an address and a name, and the site opens full screen. The arrow keys move a pointer, OK presses, and
  a video of the page can take the whole screen. Hold OK, and the arrow keys go to the page itself, for a site that was made for a
  remote. The lights take the colours of the page, as the row "Your own films" on the page Lights says. A web page is drawn like
  the home screen: on most TVs in 1080p and without HDR
- **When you switch the TV on:** TV Home, normal television, or what the TV always did. The first two work only while the helper
  for the Home button is on: step 2 of "Set up this TV"
- **Your look:** 4 to 7 tiles in a row, up to three more rows, 12 or 24 hours, animations on or off
- **Wallpapers:** eight landscape photos come with the app, and eight more from Patagonia. Choose one in
  Settings, where each has a small picture beside its name, or all of them in turns
- **Brightness of the TV by the time of day** (TVs from TCL): one brightness by day, one in the evening and one from 22:30. Switch
  on "TV by time of day" on the page Lights, under "More settings". It needs the helper for the Home button

</details>
<details>
<summary>Lofi screen saver</summary>
<br>

<img src="docs/saver-page.webp" width="880" alt="The page of the screen saver, with the rows Start now, Picture, Sound, Brightness, Clock, Quality, Your own films, Data saver, Another video and Bookmarks">

<sub>The page of the screen saver, behind the moon: picture, sound, brightness, clock, quality, data saver and bookmarks. Further down it says when the screen saver starts by itself. With lights behind the TV the page has one more row, "Lights".</sub>

- **Five drawn scenes:** rainy city, moonlit sea, paper lanterns, fireplace, and the weather outside. The app draws them in up to
  720p, in less on a slow TV, and makes them larger. Your own videos can be in 4K. Videos from YouTube are loaded in up to 4K and drawn like the home screen,
  on most TVs in 1080p
- **Sounds made for this project:** rain, sea, fire, quiet evening, soft music, or no sound
- **More than 70 chosen videos from YouTube:** lofi, colourful, calm, black for OLED, nature, cities at night, drives, ocean, space,
  fireplaces, short cartoons. YouTube may show an advertisement
- **Your own videos**, sent from the phone and marked "Plays as the screen saver". They need no internet. They play when the
  picture is "Lofi videos" or "All videos, mixed", and they come first. While one of them plays, a video from YouTube comes only
  when you press up or down. With "Without HDR" in the row "Your own films", films in HDR are left out
- **Your songs.** Choose "Your songs", and the screen saver plays the songs that were played in YouTube on this TV, in any order and
  each with its own sound. TV Home is not signed in to YouTube: it cannot read your lists there, advertisements can come, and some
  songs play only in YouTube's own app. The list fills by itself when the steps "Home button" and "What is playing" of "Set up
  this TV" are done. Do the step "Home button" also where the page says "Not needed". On Android 8.0 the page has no step "What
  is playing": there the installer on a computer does it. The list keeps the newest 200 songs. A song that YouTube does not play
  outside its own app, or that is no longer there, leaves the list by itself. While the list is empty, "Your songs" plays the
  lofi videos
- **The quality** goes by the speed of your internet, or up to a limit that you choose
- **With the remote:** left and right change the scene, up and down the video or the sound, OK the sound on or off
- **Bookmarks:** hold OK on a video from YouTube that you like. From the next start of the screen saver on, every second video
  from YouTube is one of your bookmarked ones of the chosen kind, until each of them has been shown. Hold OK on a bookmarked video
  once more, and its bookmark is gone. The row "Bookmarks" on the page of the screen saver shows how many videos have one, and OK
  there forgets them all. Your own videos and your songs cannot have a bookmark
- **The time in a corner**, with the weather and the date if you like, or only the time, or nothing. It moves a little every
  minute, for the sake of the screen
- **Another video from YouTube** after 10, 30 or 60 minutes, or at the end of each one. At first it is 30 minutes
- **A data saver:** small videos, 480p at most. With "For half an hour" a drawn scene comes after half an hour of them
- **Darker than the TV**, if you like, and the lights get darker with it
- **When it starts** is your choice on its page: after 2 to 60 minutes without a press, or never. Android asks you once to allow that, on
  the TV's page "Modify system settings". Some TVs have no such page, and TV Home says so. There a computer allows it once:
  `adb shell appops set com.gathin.tvhome WRITE_SETTINGS allow`

</details>
<details>
<summary>Your own films</summary>

- **From a phone or a computer** in the same home network, with the browser. Keep the page on the TV open until it says Done, and the
  page on the phone open with its screen on
- **mkv, mp4, m4v, mov, ts, m2ts, webm, avi**, and srt for subtitles
- **Delete** films on the phone or the TV, and rename them on the phone
- **Afterwards you choose:** keep the film, delete it one day after you have watched it, delete it after 7 or 30 days, or play it as
  the screen saver
- **A player of its own.** Your films play in TV Home's own player, which is part of the app and not of the TV. The picture goes
  straight to the screen, with 4K and HDR as they are. Dolby sound goes to the TV as it is, or as ordinary sound where the TV
  does not take it. A film that this player cannot play opens in another player: in VLC, in the TV's own player on TVs from TCL,
  or in another video app. With VLC on the TV you can also hold OK on a film and choose "Play with VLC"
- **In the player:** OK pauses and plays. Left and right jump 10 seconds, and further while you hold the key. Down leads to
  "Subtitles" and "Sound", where the film has them, and to "From the beginning". A film that you left goes on about five seconds
  before that place the next time. One that you left in its first minute or close to its end begins anew
- **Subtitles:** send the srt file too, with the name of its film: `Film.srt` or `Film.en.srt` for `Film.mkv`. Save it as
  UTF-8, or letters such as ä, é and ñ are shown wrongly. TV Home's own player lists it under "Subtitles", and shows it by
  itself as long as you have chosen nothing there. After that the player begins each film with the language that you chose
  last, or without subtitles after "Off". A film from a home server also has subtitles when the server offers them as srt
- **Films from a NAS or a computer at home.** "Home servers" in "My films" finds the media servers in your home network that
  speak DLNA, and plays their films in TV Home's own player. It lists folders and films, no music and no photos, and of a
  very large folder only the first 2000 entries. Plex and Jellyfin show up only when their DLNA media server is on, and folders
  with a password, such as Windows shares, are not read. A film that the player cannot play opens in VLC, if you have it. Behind
  a film from a home server the lights keep the colours of the home screen, unless [a camera](#a-camera-for-everything-else) looks
  at the TV
- The connection inside your home is not encrypted

</details>
<details>
<summary>Suggestions for 34 countries, and how to add yours</summary>
<br>

The time zone of the TV says which country it is. The TV tile is the tile of the HDMI socket with your TV box. TV Home knows that
socket by its name: a word such as TV, Box, Cable or Satellite. If its tile is called "HDMI 1", rename it to "TV". Without such a
socket there is no TV tile. The TV tile shows new programmes from the channels of these countries so far:

Argentina, Australia, Bangladesh, Brazil, Canada, Colombia, Egypt, France, Germany, India, Indonesia, Ireland, Italy, Japan,
Malaysia, Mexico, Nepal, Nigeria, Pakistan, the Philippines, Poland, Portugal, Saudi Arabia, South Africa, South Korea, Spain,
Sri Lanka, Sweden, Thailand, Turkey, the United Arab Emirates, the United Kingdom, the United States and Vietnam.

Everywhere else the tile shows new videos of the YouTube channels that you watch most. For that, the steps "Home button" and
"What is playing" of "Set up this TV" must be done. **Is your country missing, or a channel wrong?**
It is one line in [`config.xml`](launcher/app/src/main/res/values/config.xml), and a good first contribution.

</details>

## Privacy

This project has no server, and nothing is sent to its author. The [privacy policy](PRIVACY.md) has the details. The list of the songs that were played in YouTube on this TV stays on the TV. To empty it,
choose "Your songs" in the row "Picture" on the page of the screen saver, and press OK on the row "Forget these songs". "Suggestions: Begin again" on the page Settings empties it too.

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
| Camera | Only for a USB camera that [looks at the TV](#a-camera-for-everything-else) for the lights. The app asks for it only on the page "Camera". No picture is kept or sent. A camera in your home network does not need it. |
| Modify system settings | Only for the row "Starts by itself" of the screen saver's page: after how many minutes the TV starts it. Off until you switch it on, on the TV's own page. Some TVs have no such page: there a computer allows it once: see "When it starts" under [Every feature](#every-feature), in the part "Lofi screen saver". |
| Change secure settings | The app cannot ask you for this, and the install script does not give it. Only a computer can give it, with `adb`. Then the page of the screen saver also has the row "Then the TV sleeps". |
| Run at startup | The app names this permission but does not use it: the part that it is for is switched off, and it would do nothing. While the helper for the Home button is on, Android starts that helper with the TV all the same. |

- **YouTube:** the public lists of channels, among them the channels that you watch often, and the title of the YouTube video that
  plays, to find its preview pictures and its channel. The videos of the screen saver, and those after you held Info, play in
  YouTube's own player
- **Netflix:** its public list of the most watched titles
- **[Open-Meteo](https://open-meteo.com):** the name of the town, for the weather. You can switch this off
- **The apps on your TV:** the pictures of what they suggest, from the address that the app gives, when you allow TV listings
- **In your own network:** the lights, and your Home Assistant when you give its address. Also a camera, when you
  give its address
- **A website that you put on Home:** the TV loads it from its own server when you open its tile, as a
  browser does
- **Media servers at home:** the app asks the home network for media servers only while the page "Home servers" is open. It
  reads the name of every server that answers, and the folders only of the server that you open

</details>

## What comes next

**Ideas, not promises.** [Tell us](https://github.com/DeegayuA/tv-home/issues/new) which one you want first, or build it.

- [ ] Tests of [the camera that looks at the TV](#a-camera-for-everything-else) with real cameras. So far only cameras that a
  computer imitates have been tried
- [ ] Real colours of a console, through [HyperHDR](https://github.com/awawa-dev/HyperHDR) with a capture card
- [ ] Finer steps of light in dark scenes, and better colours for films in HDR
- [ ] Tests on TVs from other makers
- [ ] Updates from inside the app
- [ ] Save all settings to a file and bring them back
- [ ] A simple mode with a PIN for children
- [ ] One "Continue watching" list for all apps that allow it
- [ ] The newest texts in more languages

## Help and build

**Try it on your TV and [tell us the model](https://github.com/DeegayuA/tv-home/issues/new).** This helps most right now. Channels, translations and code are welcome too.
More than 660 tests run after every push to `main`.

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

`gh workflow run build.yml` also tries the app on seven virtual TVs at the same time and takes pictures of it. One of them plays a TV
of another maker.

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
project would not exist. TV Home also takes over its updates: version 1.1.13 has them up to 29 December 2026.
The code is free under the [GPL 3.0](LICENSE).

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
