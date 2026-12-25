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

## Install a new version

1. Push to `main`. GitHub runs the tests and builds the app in a few minutes.
2. Get the finished file: `gh run download --name tv-home`
3. Put it on the TV: `adb install -r app-release.apk`

Every build is signed with the same key: the secret `SIGNING_KEY` of this repository, with a copy in
`~/.android/tv-home.keystore` on the Mac. Without this key a new version can only be installed after the
old one is removed.

## Licences

Launcher: MIT, see `LICENSE`. Font and icons: see the two licence files in `launcher/`. Photos: see
`wallpapers/CREDITS.md`.
