# Privacy policy of TV Home

Last changed: 27 December 2026

This is the privacy policy of the app TV Home for Android TV and Google TV. Its developer is
[DeegayuA](https://github.com/DeegayuA) on GitHub.

**In short: the developer receives nothing.** TV Home has no account, no advertisements, no analytics and no server of
its own. What it learns stays on your TV. To show pictures, videos, lists and the weather, the TV asks the services
named below directly.

## What the app uses on the TV

Each of these is optional. The app asks first, and you can take it back in the settings of the TV.

| What | What for |
| --- | --- |
| **Accessibility service**: which buttons of the remote are pressed and which app is in front, also while you use another app | The Home button opens TV Home, other buttons can do more, and the lights and suggestions know what is on. It does not read what is on the screen. |
| **Notification access**: title, artist, cover and position of what is playing, also while you use another app | Lights and suggestions that fit it. Android gives this only to apps with notification access. The app does not read your notifications. |
| **TV listings**: what your apps suggest to you | To show these suggestions on the home screen. |
| **Videos stored on the TV** | To list and play them under "My films". |
| **Microphone permission**: how loud and how deep the sound of the TV is | Lights that move with the music. Android asks for the microphone for this. The app measures the TV's own sound and does not record or keep any. |
| **Camera permission** (from version 1.1.0, which comes next): the pictures of a USB camera that looks at the TV | Lights in the real colours of what is on the TV. The app asks for this only on the page "Camera", and only for a USB camera. See [The camera](#the-camera). |

The app also shows a list of your installed apps, because it is a home screen, and the name of your Wi-Fi network if you
have allowed it to know the location. It never uses the location for anything else.

## The camera

This part is new in version 1.1.0, which comes next. Without a camera that you set up yourself, none of it happens.

- **No picture is kept, and none is sent.** The app looks at each picture in the memory of the TV, takes the colours of the
  screen from it, and forgets it at once. Only these colours go to the lights.
- **The app uses the camera only while the lights need it**, and while the page "Camera" is open. That page shows the picture of
  the camera on the TV, so that you can aim it. The app does not use the camera on the home screen, in the screen saver or while the
  TV sleeps. From Android 12 on, Android shows its green dot while a USB camera is open.
- **The camera may see more than the TV**, such as a part of the room. The app uses only the parts of the picture that show the
  screen, and does not look for people.
- **What is kept** is how the camera sees the screen: which points of its picture belong to which part of the screen, and how
  bright and in which colours it sees them. These are numbers, not a picture. They stay on the TV.

## What stays on the TV

Your settings, the order of your apps, when an app was last opened from the home screen, the videos you opened, the songs that were played in YouTube on this TV (for the screen saver; its page can empty that list),
the series, channels and words in titles that you like, pictures that were loaded, and the films that you sent to the TV. From version 1.1.0 also the address of your camera and how it sees the screen, if you use one. This is kept in the app's own
storage, except for the films, which are in the folder Movies/TV Home. It is not part of Android's backup.

## Which services the TV contacts

All of them see the internet address of your home, as any website does.

| Service | What it is asked | When |
| --- | --- | --- |
| **YouTube (Google)** | The newest videos of channels, among them channels that you watch often; the title of the YouTube video that is playing, to find its preview pictures and its channel; the videos of the screen saver, which play in YouTube's own player and may set its cookies | For the suggestions, for lights that follow YouTube, and in the screen saver. [Google's privacy policy](https://policies.google.com/privacy) |
| **Netflix** | The public list of the most watched titles in your country | For the suggestions. [Netflix's privacy statement](https://help.netflix.com/legal/privacy) |
| **Open-Meteo** | The weather of the town in the settings. Until you choose one, it is the city that your time zone is named after | When the weather is shown. [Open-Meteo's terms](https://open-meteo.com/en/terms) |
| **The apps on your TV** | The pictures of what they suggest, from the address that the app has given | When TV listings are allowed |

Titles from other apps than YouTube are not sent to anybody. The connections to YouTube, Netflix and Open-Meteo are
encrypted.

## Inside your home

- **Lights:** colours go to the WLED controller in your home network.
- **A camera in your home network** (from version 1.1.0): if you enter its address, the TV gets its pictures from there while
  the lights need them and while the page "Camera" is open. This needs no camera permission. The connection is usually not encrypted. The camera, or the app on
  an old phone, may go on sending to other devices in your home network until you stop it there: its own settings decide that.
- **Films from a phone:** while the page for it is open on the TV, a phone in the same network can send, rename and delete
  films with the code on the screen. This connection is not encrypted and does not leave your home network.
- **Home Assistant:** if you enter an address, the TV opens that page. The login is kept by Android's browser component on
  the TV.
- **Websites on Home:** if you add a website as a tile, the TV loads it from its own server when you open it, as a browser
  does. That server sees what any website sees. Its logins and cookies are kept by Android's browser component on the TV.
- **Media servers at home:** while the page "Home servers" is open, the TV asks the home network which media servers (DLNA)
  are there, and reads the folders of the one that you open. This connection is not encrypted and does not leave your home
  network. Which folders you opened is not kept. Where you stopped a film is kept on the TV, under the address of that film,
  until you have watched it to its end.

## How long it is kept, and how to delete it

It stays until you delete it. "Suggestions: Begin again" in the settings of TV Home deletes what the suggestions have
learned. Clearing the storage of TV Home in the settings of the TV, or removing the app, deletes everything except the
films in Movies/TV Home, which you can delete under "My films". The developer has no data of yours, so there is nothing
to ask for or to delete there.

## Children

The app is not made for children in particular and collects nothing about them.

## Questions

Please open an issue at https://github.com/DeegayuA/tv-home/issues. Issues are public, so do not write anything
private there.

If this policy changes, the new text stands here with a new date. Every earlier version is in the
[history of this file](https://github.com/DeegayuA/tv-home/commits/main/PRIVACY.md).
