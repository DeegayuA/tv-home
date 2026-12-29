# Put this home screen on your TV

One app file for every TV or box with **Android TV** or **Google TV**, Android 8 or newer. It does not work on Samsung
and LG TVs. So far it has been in long use on one TV only, a TCL with Google TV. It has not been tried on Fire TV.

Your TV's own home screen stays on the TV and stays switched on, so you can always go back.

## With a computer (best)

You need a Mac or a Linux computer in the same network (Wi-Fi) as the TV.

**1. Let the computer in (on the TV).** The names differ a little from maker to maker.

1. Settings, System (or Device Preferences), About: press OK seven times on "Build". The TV says that you are a developer.
2. Go one page back and open "Developer options".
3. Switch on "USB debugging". On some TVs it is called "Network debugging" or "ADB debugging".
4. Look up the address of the TV: Settings, Network & Internet, your network. It is four numbers, such as `192.0.2.10`.

**2. Get the program `adb` (on the computer).** It is free and comes from Google.

- Mac with Homebrew: `brew install android-platform-tools`
- Ubuntu or Debian: `sudo apt install adb`
- Otherwise: <https://developer.android.com/tools/releases/platform-tools>

**3. One command.** Download the app file (it ends in `.apk`) from the
[releases](https://github.com/DeegayuA/tv-home/releases) and this repository (Code, Download ZIP). Put the app file into the folder `tools`, next to `install.sh`. Open a terminal
in that folder and type this, with the address of your TV:

    bash install.sh 192.0.2.10

The first time the TV asks "Allow USB debugging?". Tick "Always allow from this computer" and choose Allow with the remote.
At the end the script lists what worked and what your TV refused.

**If the script does not find the TV:** some TVs let a computer in only through "Wireless debugging". It stands in "Developer
options" too. Leave "USB debugging" on, switch "Wireless debugging" on as well, open it and choose to pair with a code. The TV
shows an address with a port and a code. Type them like this:

    adb pair 192.0.2.10:37000 123456

If `adb` does not know the word `pair`, it is older than version 30. Some Linux systems still bring such a one. Then remove it,
take the newer one from Google's page in step 2, and let the computer find it: `export PATH="/path/to/platform-tools:$PATH"`.

Then start the script with the other port, the one on the page "Wireless debugging" itself:

    bash install.sh 192.0.2.10:41000

After a restart of the TV "Wireless debugging" can be off, and each time it is switched on the port is a new one. We know this from
the notes of CleanYourTV and have not tried our script on such a TV.

- With the lofi screen saver too: `bash install.sh 192.0.2.10 --screensaver`
- A newer version later: switch "USB debugging" on again, then the same command (with "Wireless debugging": with its new port).
  An update switches the helper for the Home button off, and the script switches it on again.

Afterwards switch "USB debugging" off again, and "Wireless debugging" too. While one of them is on, a computer in your network
can ask to be let in. Some cheap TVs and projectors do not even ask: there, every device in your network gets in.

## Without a computer

1. Bring the app file to the TV, for example on a USB stick, and open it with a file manager app.
2. The TV asks whether that app may install unknown apps. Allow it, install, and afterwards take that permission away again.
3. Open the new app. Its name is **Home**.
4. Open Settings (the button with the gear), then **Set up this TV**, and go through the steps.

From Android 13 on, a TV may refuse two steps of the page "Set up this TV" to an app that did not come from a store: step 2,
"Home button", and step 4, "What is playing". Then use a computer.

## The page "Set up this TV"

Every step is optional. After the script most of them are done already.

| Step | What it is for |
| --- | --- |
| Home screen | The TV opens this home when you press Home. Some TVs do not let you choose; then the next step does it. |
| Home button | A small helper takes the Home button and opens this home. It also tells the lights which app is open. It does not read the screen. |
| Suggestions from your apps | Shows what your apps suggest to you, such as "continue watching". |
| What is playing | The title that plays now, for the lights and the suggestions. Android calls this "notification access"; the app does not read your messages. Android 8.0 has no such step; there the script does it. |
| Your own films | Shows the videos in the TV's memory. |
| Screen saver | A calm picture, or calm videos, when nobody is watching. |
| Lights behind the TV | Finds the lights and switches them on. |

When a TV has no page for a step, the line says so. The script on a computer can often do it all the same.

## What is different on other TVs

This home was made on a TCL TV with Google TV, the only TV on which it has been in long use. What it does for the Menu button and
HDMI on TVs of other makers was tried on virtual TVs only. The Source button could not be tried there, because a virtual TV keeps it
for itself. On other TVs:

- **HDMI:** a socket gets a tile only when the TV tells apps about its sockets. A box or a stick has none. The names you
  gave the sockets in the TV's own menu come along only when the maker passes them on, as this TCL does. Otherwise the
  tile says "HDMI 1", and you can rename it: Settings, Edit home screen. A tile that cannot open its socket directly opens
  the TV's own list of sources, or the TV's own home screen where TV Home does not know such a list.
- **Menu and Source:** on Home, Menu opens the little menu of the gear. When the remote has no such button, or the TV keeps it for
  itself, hold OK on the gear instead. On TVs without Google's home screen, Source opens the list of sources, where the TV
  passes this button on to an app. The round button with the plug opens it on every TV.
- **When something does not work:** open Settings, "About this TV", and press the button in question: its name appears at the
  top. When no name appears, the TV keeps this button for itself. A Settings button opens the TV's own settings instead, while
  the helper for the Home button is on. Take a photo of the page and
  [send it to us](https://github.com/DeegayuA/tv-home/issues/new). Issues are public.
- **Your own films** play in TV Home's own player, which is part of the app and not of the TV. A film that this player cannot
  play opens in VLC, if you install it, or in another player on the TV. On this TCL that can be the TV's own film player,
  which does not exist elsewhere.
- **Apps:** a tile for an app that is not on your TV is left out, and another app takes its place.
- **After a restart** the TV's own home may show first. Press Home once. If the TV then asks which home screen to use, choose
  "Home" and then "Always". Where the TV lets you choose this home in the step "Home screen", it comes up by itself.
- **Volume:** on some TVs, holding the volume button moves the sound by one step only while the helper for the Home button is
  on. Press the button several times instead.
- **A TV with 1 GB of memory:** the videos of the screen saver come in Full HD at most, unless you choose more under
  Settings, Screen saver, "Quality".
- **The lights** need a WLED controller in the same network as the TV, set up and working. Other lights, such as Philips
  Hue, do not work. Without a controller, leave that step out; nothing else needs it. "Moves with the sound" needs a
  controller with a microphone.

## Go back

With the computer (switch "USB debugging" on again first):

    bash install.sh 192.0.2.10 --undo

If you needed "Wireless debugging" for the installation, switch that on again too, and use the address with the port that it
shows now.

Before the first change the script writes down the old values, in the file `tv-home-before-….txt` next to it. Keep that
file: `--undo` puts these values back.

- If you chose this home in the step "Home screen", open that step again and choose the old one.
- Then remove the app on the TV: Settings, Apps, Home, Uninstall.

Without a computer, removing the app is enough: Android then goes back to its own home. If you had chosen the new screen
saver, choose another one in the settings of the TV.
