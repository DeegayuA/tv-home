# TV home

The home screen of a TCL C645 with Google TV. It is the launcher of
[CleanYourTV](https://github.com/Gathin23/cleanyourtv) (MIT licence) with a new first row and with
pictures of what is new to watch.

- **First row:** TV (HDMI 1), YouTube, Netflix, Prime Video, Apple TV and PS5 (HDMI 3). The other apps
  stand in the rows below.
- **Above the row:** the teledrama episodes of the evening for TV, new trailers for the other tiles.
  Press Up, then OK, and the video plays in the YouTube app. Left and Right show the other videos.
- The lists come from public YouTube channels, without an account and without a key.

## Change something

Everything stands in `launcher/app/src/main/res/values/config.xml`:

| Setting | What it does |
| --- | --- |
| `dock_apps` | the tiles and their order |
| `launch_actions` | which HDMI input the TV and PS5 tiles open |
| `shelf_feeds` | the YouTube channels of each tile |
| `hidden_apps` | apps that are not shown |
| `app_keys` | what a held button does; a held Home button opens Google's quick panel |

## The Home button

Google's own home stays switched on. The TV's setup and the Netflix, YouTube and Prime Video buttons of the
remote need it. A small helper inside this app (`HomeKeyService`, an accessibility service) takes the Home
button and shows this home instead. If Google's home comes up some other way, the app steps in front of it.

If this app ever fails, switch it off and Google's home is back:
`adb shell pm disable-user --user 0 com.gathin.tvhome`

## Install a new version

1. Push to `main`. GitHub runs the tests and builds the app in a few minutes.
2. Get the finished file: `gh run download --name tv-home`
3. Put it on the TV: `adb install -r app-release.apk`
4. An installation switches the helper off. Switch it on again under Settings, Accessibility, or with
   `adb shell settings put secure enabled_accessibility_services`, followed by the full list of helpers. The
   command replaces the whole list, so the others have to be in it too.

Every build is signed with the same key: the secret `SIGNING_KEY` of this repository, with a copy in
`~/.android/tv-home.keystore` on the Mac. Without this key a new version can only be installed after the
old one is removed.

## Test on a virtual TV

`gh workflow run build.yml` starts the app on a virtual TV at GitHub, presses the buttons of the remote and
takes pictures of every screen. The result is the file `pictures` of that run.

## Licences

Launcher: MIT, see `LICENSE`. Font and icons: see the two licence files in `launcher/`. Photos: see
`wallpapers/CREDITS.md`.
