#!/usr/bin/env python3
"""Makes the sounds of the screen saver Lofi: rain, sea, night, fire and one piece of music.

    python3 tools/sounds/make_sounds.py                     all of them, into the app's res/raw
    python3 tools/sounds/make_sounds.py folder sea music    only these two, into another folder to try something out

Everything is worked out here from random numbers and sine waves. No recording is used, so the files are free of other
people's rights. Needs numpy and ffmpeg, and gives the same sounds every time.

The app (AmbientSound) starts a file again OVERLAP seconds before it ends. So every file fades in and out over that
time, and what changes slowly in it (gusts, waves) comes back to its beginning after its length less OVERLAP.
"""
import pathlib
import re
import subprocess
import sys

import numpy as np

RATE, OVERLAP = 44100, 4
LOUDNESS, PEAK = -24, -4.5   # LUFS and dB. The encoder adds up to 1.5 dB to a peak, and -3 is the limit
RAW = pathlib.Path(__file__).resolve().parents[2] / "launcher/app/src/main/res/raw"
rng = np.random.default_rng()


# ---- tools: a sound is an array with one row per sample and two columns, left and right -----------------------------

def at(seconds):
    return int(round(seconds * RATE))


def db(value):
    return 10 ** (value / 20)


def band(low, high, low_order=2, high_order=2):
    """A filter without hard edges, as gain per frequency."""
    return lambda f: 1 / np.sqrt((1 + (low / np.maximum(f, 1)) ** (2 * low_order)) * (1 + (f / high) ** (2 * high_order)))


def colour(sound, gain):
    spectrum = np.fft.rfft(sound, axis=0)
    return np.fft.irfft((spectrum.T * gain(np.fft.rfftfreq(len(sound), 1 / RATE))).T, len(sound), axis=0)


def noise(n, gain, common=0.35):
    """Soft noise of loudness 1, equally strong in every octave before the filter. 'common' is the part that both sides
    share: 0 is very wide, 1 is in the middle."""
    white = rng.standard_normal((n, 3))
    sound = colour(white[:, :2] * np.sqrt(1 - common) + white[:, 2:] * np.sqrt(common),
                   lambda f: gain(f) / np.sqrt(np.maximum(f, 20)))
    return sound / sound.std()


def slow(n, period):
    """A smooth random curve around 0 (spread 1) that turns about every 'period' seconds."""
    loop = n - at(OVERLAP)
    waves = max(3, int(loop / RATE / period))
    spectrum = np.zeros(loop // 2 + 1, complex)
    spectrum[1:waves + 1] = rng.standard_normal(waves) + 1j * rng.standard_normal(waves)
    curve = np.fft.irfft(spectrum, loop)
    return np.resize(curve / curve.std(), n)


def drops(n, often, spread, pitch, decay, rough):
    """Little hits, as raindrops and embers make them: at random moments ('often' a second) or at the given ones,
    somewhere between left and right. Most are faint, a few are loud, none is out of proportion. Each has its own pitch
    and dies away in 'decay' seconds; a rough one is more noise than tone."""
    sound = np.zeros((n, 2))
    for i in often if np.iterable(often) else rng.integers(0, n, rng.poisson(often * n / RATE)):
        f, d = np.exp(rng.uniform(*np.log([pitch, decay]).T))
        t = np.arange(min(at(7 * d), n - i)) / RATE
        hit = (1 - rough) * np.sin(2 * np.pi * f * t) + rough * rng.standard_normal(len(t))
        hit *= min(rng.lognormal(0, spread), np.exp(2 * spread)) * np.exp(-t / d) * (1 - np.exp(-t * 6 / d))
        side = rng.uniform(0.02, 0.98) * np.pi / 2
        sound[i:i + len(t)] += hit[:, None] * [np.cos(side), np.sin(side)]
    return sound


def room(sound, seconds, gain):
    """The echo of a small room, a little different on both sides."""
    n = at(seconds * 1.5)
    t = np.arange(n) / RATE
    echo = np.zeros((len(sound), 2))
    echo[at(0.011):at(0.011) + n] = rng.standard_normal((n, 2)) * np.exp(-6.9 * t / seconds)[:, None]
    echo = colour(echo, gain)
    echo /= np.sqrt((echo ** 2).sum(axis=0))
    return np.fft.irfft(np.fft.rfft(sound, axis=0) * np.fft.rfft(echo, axis=0), len(sound), axis=0)


def ffmpeg(sound, *arguments):
    """Hands a sound to ffmpeg and gives back what it says."""
    return subprocess.run(["ffmpeg", "-hide_banner", "-nostdin", "-y", "-f", "f32le", "-ar", str(RATE), "-ac", "2", "-i", "-",
                           *arguments], input=sound.astype("<f4").tobytes(), stderr=subprocess.PIPE, check=True).stderr.decode()


def level(sound, loudness):
    """Makes a sound as loud as that for the ear (LUFS). In a mixture only the differences matter."""
    now = re.findall(r"I:\s+(\S+) LUFS", ffmpeg(sound, "-af", "ebur128=framelog=quiet", "-f", "null", "-"))[-1]
    return sound * db(loudness - float(now))


# ---- nature ---------------------------------------------------------------------------------------------------------

def rain():
    n = at(66)
    # Thousands of small hits, half tone and half noise. Plain noise sounds like a radio without a station.
    fall = colour(drops(n, 1700, 1.2, (640, 5600), (.0006, .0026), .58), band(250, 2900, 1.5, 1.5))
    fall = colour(level(fall, 0) + level(noise(n, band(450, 1600, 1, 1.2)), -11), band(1, 4000, 1, 1))
    gusts = db(1.4 * slow(n, 7) + .4 * slow(n, 1.5))[:, None]
    return fall * gusts + level(noise(n, band(120, 480, 1.5, 1)), -12)


def sea():
    n, waves = at(74), 9
    loop = n / RATE - OVERLAP
    t = np.arange(n) / RATE
    moments = np.cumsum(rng.uniform(6.5, 10, waves))
    moments *= loop / moments[-1]   # the waves fill the round exactly
    size, side, width = rng.uniform(.6, 1, waves), rng.uniform(.25, .75, waves), rng.uniform(.8, 1.25, waves)
    sound = np.zeros((n, 2))
    # A wave is a low swell first, then it breaks, and last its foam runs back: the higher a band, the later and shorter.
    for k, (low, high, loud) in enumerate(((70, 170, -3), (170, 450, -1.5), (450, 1100, 0), (1100, 2500, -4), (2500, 5500, -8))):
        rise, fall = 1.95 - .33 * k, 1.9 - .15 * k
        swell = np.zeros((n, 2))
        for w in range(waves):
            for turn in (-loop, 0, loop):   # what the last wave leaves behind is also there at the start
                x = (t - moments[w] - turn - .14 * k) / width[w]
                shape = np.where(x < 0, np.exp(-(x / rise) ** 2), .72 * np.exp(-np.abs(x) / fall) + .28 * np.exp(-(x / 2.4 / fall) ** 2))
                if k > 1:
                    shape += .12 * np.exp(-((x - 4.2) / 1.3) ** 2)   # the water runs back over the sand
                pan = np.clip(side[w] + .05 * x, .12, .88) * np.pi / 2   # and the wave breaks along the beach
                swell += (size[w] ** (1 + .35 * k) * shape)[:, None] * np.stack([np.cos(pan), np.sin(pan)], 1)
        far = .15 * (1 - .18 * k) * db(1.2 * slow(n, 5))[:, None]
        sound += db(loud) * noise(n, band(low, high), .3) * (swell + far)
    return colour(sound, band(1, 4000, 1, 1))


def night():
    n = at(70)
    t = np.arange(n) / RATE

    def crickets(tones, pulses, step, width, pause):
        """Each one sings short groups of pulses on its own tone, at its own speed and place, and rests now and then."""
        sound = np.zeros((n, 2))
        for k, tone in enumerate(tones):
            beat, now, speed = np.zeros(n), rng.uniform(0, pause), pause * rng.uniform(.85, 1.2)
            while now < t[-1] - .4:
                for j, pulse in enumerate(pulses):
                    i = at(now + pulse * step)
                    beat[i:i + at(width)] += np.hanning(at(width)) * rng.uniform(.8, 1) * (.6 + .4 * (j + 1) / len(pulses))
                now += speed * rng.normal(1, .02)
            song = beat * np.clip(.9 + 1.2 * slow(n, 7), 0, 1) * np.sin(2 * np.pi * (tone * t + slow(n, 3)))
            pan = rng.uniform(.1, .9) * np.pi / 2
            sound += db(-3 * k) * song[:, None] * [np.cos(pan), np.sin(pan)]
        sound /= sound.std(axis=0)   # wherever they sit, both sides are equally loud
        return level(sound, 0) + level(room(sound, 2.4, band(400, 5000)), 2)

    tree = crickets((2480, 2700, 2330), (0, 1, 2.6, 3.6, 4.6, 6.2, 7.2, 8.2), .0215, .016, .56)
    field = crickets((3780, 3940, 3640), (0, 1, 2, 3), .034, .022, .54)
    gust = slow(n, 7)
    leaves = noise(n, band(500, 2200, 1.5, 1.2), .25) * db(2.2 * gust + slow(n, 1.2))[:, None]
    wind = noise(n, band(120, 420, 1.5, 1), .4) * db(1.5 * gust + .7 * slow(n, 2))[:, None]
    return level(tree, -2) + level(field, -2) + level(leaves, -7) + level(wind, -12)


def fire():
    n = at(64)
    flicker = 1.1 * slow(n, 4) + 1.1 * slow(n, .5) + 1.3 * slow(n, .13)
    roar = noise(n, band(60, 170, 2, 1.5), .6) * db(flicker)[:, None]
    body = noise(n, band(250, 900, 1.5, 1.2), .4) * db(1.6 * flicker)[:, None]
    # Wood cracks in small groups; the embers under it never stop.
    groups = [g + np.cumsum(rng.exponential(.04, rng.poisson(4))) for g in rng.uniform(0, n / RATE - 2, int(3 * n / RATE))]
    cracks = level(drops(n, [at(x) for x in np.concatenate(groups)], .85, (900, 4500), (.0004, .0028), .85), 0)
    embers = level(drops(n, 200, .9, (1200, 4500), (.0003, .001), .85), -7.5)
    wood = colour(cracks + embers, band(200, 5000, 1.5, 1.5))
    return colour(level(roar, -2) + level(body, -11) + level(wood, 0) + level(room(wood, .35, band(200, 2500)), -17), band(1, 3800, 1, 1))


# ---- music ----------------------------------------------------------------------------------------------------------

BEAT, SWING = 60 / 72, .58   # 72 beats a minute; the second half of a beat comes a little late
# The bass note, then the hands. 60 is the C in the middle of a piano.
CHORDS = {"Abmaj9": (44, 55, 60, 63, 70), "Gm7": (43, 53, 58, 62, 67), "Fm9": (41, 51, 56, 60, 67), "Ebmaj9": (39, 50, 55, 58, 65),
          "G7": (43, 53, 59, 63, 67), "Cm9": (36, 51, 58, 62, 67), "Bbm9": (34, 49, 56, 60, 65), "Eb13": (39, 49, 55, 60, 65),
          "Bb13sus": (34, 56, 60, 63, 67), "Bb13": (34, 56, 60, 62, 67), "Eb13sus": (39, 49, 56, 60, 65), "Bb9sus": (34, 51, 56, 60, 65),
          "Fm7": (41, 51, 56, 60, 65), "Cm7": (36, 51, 58, 60, 67)}   # these two leave room for a tune on their third
VERSE = ["Abmaj9", "Gm7", "Fm9", "Ebmaj9", "Abmaj9", "G7", "Cm7", "Bbm9 Eb13"]
BRIDGE = ["Fm9", "Bb13sus Bb13", "Ebmaj9", "Cm7", "Fm7", "G7", "Cm9", "Eb13sus Eb13"]
# The tunes: bar, beat, note, how many beats.
VERSE_TUNE = [(0, 1.5, 75, .5), (0, 2, 74, .5), (0, 2.5, 70, 1.4), (1, 1.5, 72, .5), (1, 2, 70, .5), (1, 2.5, 67, 1.4),
              (2, 1, 67, .5), (2, 1.5, 70, .5), (2, 2, 72, .5), (2, 2.5, 75, 1.5), (3, .5, 74, 2.2), (3, 3, 70, .9),
              (4, 1.5, 75, .5), (4, 2, 77, .5), (4, 2.5, 79, 1.5), (5, 1, 77, .5), (5, 1.5, 75, 1), (5, 2.5, 71, 1.4),
              (6, 0, 72, 1.5), (6, 1.5, 74, .5), (6, 2, 75, 1.9), (7, .5, 72, 1), (7, 1.5, 70, .5), (7, 2, 67, 1.8)]
BRIDGE_TUNE = [(0, .5, 72, .5), (0, 1, 75, .5), (0, 1.5, 79, 2.2), (1, .5, 77, 1), (1, 1.5, 75, .5), (1, 2, 74, 1.8),
               (2, .5, 70, .5), (2, 1, 74, .5), (2, 1.5, 77, 2.2), (3, .5, 75, 1), (3, 1.5, 74, .5), (3, 2, 70, 1.8),
               (4, .5, 72, .5), (4, 1, 75, .5), (4, 1.5, 80, 1), (4, 2.5, 79, 1.4), (5, .5, 77, .5), (5, 1, 75, 1), (5, 2, 71, 1.8),
               (6, 0, 72, 1.5), (6, 1.5, 67, .5), (6, 2, 70, 1.8), (7, 1.5, 72, .5), (7, 2, 70, 1.8)]
# The whole piece: chords, how loud the drums are, the tune over them and how much of it is played. It ends on a chord
# that leads back to the first one, so it can go round for ever.
PIECE = [(VERSE[:4], 0, [], 0),
         (VERSE, .8, VERSE_TUNE, 1),
         (VERSE, 1, [note for note in VERSE_TUNE if note[0] in (3, 7)], 1),
         (BRIDGE, 1, BRIDGE_TUNE, 1),
         (VERSE[:4], 0, [note for note in VERSE_TUNE if note[0] < 4], 1),
         (VERSE, 1, VERSE_TUNE, .8),
         (BRIDGE, 1, BRIDGE_TUNE, .85),
         (["Abmaj9", "Gm7", "Fm9", "Bb9sus"], 0, [], 0)]


def music():
    bars = [(chords.split(), drums) for part, drums, _, _ in PIECE for chords in part]
    n = at(len(bars) * 4 * BEAT + OVERLAP)
    t = np.arange(n) / RATE
    # An old tape runs unevenly: every note follows this clock, so all of them bend together by a few hundredths of a semitone.
    cents = 5 * np.sin(2.7 * t) + 3 * np.sin(4.5 * t + 1) + 1.5 * np.sin(40 * t) + 3 * slow(n, 3)
    tape = np.cumsum(2 ** (cents / 1200)) / RATE
    keys, tune, bass, kicks, brushes, hats = (np.zeros((n, 2)) for _ in range(6))

    def when(bar, beat):
        whole, part = divmod(beat, 1)
        part = part * 2 * SWING if part < .5 else SWING + (part - .5) * 2 * (1 - SWING)
        return OVERLAP / 2 + (bar * 4 + whole + part) * BEAT

    def late(spread):   # nobody plays exactly on time
        return rng.normal(0, spread)

    def wave(start, note, length):
        """Where a note lies in the piece, its seconds, and its angle on the uneven tape."""
        i = at(start)
        k = min(at(length + .8), n - i)
        return slice(i, i + k), np.arange(k) / RATE, 880 * np.pi * 2 ** ((note - 69) / 12) * (tape[i:i + k] - tape[i])

    def piano(out, start, note, length, loud, side, bite):
        """An electric piano: a struck metal bar swings in front of a pickup. The harder it swings, the more overtones."""
        where, x, angle = wave(start, note + late(.025), length)
        swing = loud * (.25 * np.exp(-x / .16) + .75 * np.exp(-x / 3.4 / 2 ** ((57 - note) / 24)))   # low notes ring longer
        bar = swing * np.sin(angle) + .1 * loud * np.exp(-x / .25) * np.sin(7 * angle)
        tone = bar + bite * (bar ** 2 - swing ** 2 / 2) + .8 * bite * bar ** 3
        twin = .28 * swing * np.sin(1.0024 * angle + 1)   # a second one, a little out of tune, makes it wide
        end = np.where(x > length, np.exp(-(x - length) / .11), 1) * (1 - np.exp(-x / .004))
        pan = (1 + side) * np.pi / 4
        out[where] += (tone[:, None] * [np.cos(pan), np.sin(pan)] + twin[:, None] * [.7, -.7]) * end[:, None]

    def pluck(start, note, length, loud):
        """The bass. A TV's loudspeakers cannot play its lowest tone, so the octave above it stays strong."""
        where, x, angle = wave(start, note, length)
        tone = np.sin(angle) + (.15 + .35 * np.exp(-x / .5)) * np.sin(2 * angle) + .2 * np.exp(-x / .25) * np.sin(3 * angle)
        tone = np.tanh(1.2 * tone) * (.4 * np.exp(-x / .25) + .6 * np.exp(-x / 2.2)) * (1 - np.exp(-x / .007))
        bass[where] += (loud * tone * np.where(x > length, np.exp(-(x - length) / .06), 1))[:, None]

    def hit(out, start, sound, loud, side=0.0):
        i = at(start)
        out[i:i + len(sound)] += loud * sound[:n - i, None] * [1 - side, 1 + side]

    def puff(gain, *decays):
        """A short breath of noise."""
        x = np.arange(at(.6)) / RATE
        breath = colour(rng.standard_normal(len(x)), gain)
        return breath / breath.std() * sum(np.exp(-x / decay) * share for decay, share in decays) * (1 - np.exp(-x / .002))

    x = np.arange(at(.6)) / RATE
    kick = np.sin(2 * np.pi * (47 * x + 2 * (1 - np.exp(-x / .018)))) * np.exp(-x / .09) + .1 * puff(band(80, 700, 1, 1.5), (.012, 1))
    drum = .5 * np.sin(2 * np.pi * 190 * x) * np.exp(-x / .03)

    for bar, (names, drums) in enumerate(bars):
        hands = [CHORDS[name][1:] for name in names]
        root, second = CHORDS[names[0]][0], CHORDS[names[-1]][0]
        following = CHORDS[bars[(bar + 1) % len(bars)][0][0]][0]
        fifth = root if names[0] == "G7" else root + 7 if root < 40 else root - 5
        step = following + 1 if following + 1 < root else following - 1   # leads to the next chord
        if len(names) == 2:
            chords, line = [(hands[0], 0, 2, 1), (hands[1], 2, 2, .9)], [(0, root, 1.75, 1), (2, second, 1.75, .95)]
        elif not drums:
            chords, line = [(hands[0], 0, 4, 1)], [(0, root, 3.7, .8)] if bar > 1 else []
        else:
            chords = [[(hands[0], 0, 4, 1)], [(hands[0], 0, 2.5, 1), (hands[0][1:], 2.5, 1.5, .68)],
                      [(hands[0], 0, 1.5, .95), (hands[0][1:], 1.5, 2.5, .78)]][rng.choice(3, p=[.35, .4, .25])]
            line = [[(0, root, 2.35, 1), (2.5, fifth, 1.3, .72)], [(0, root, 1.35, 1), (1.5, root, .85, .6), (2.5, fifth, 1.35, .75)],
                    [(0, root, 3.2, 1), (3.5, step, .42, .55)]][rng.choice(3, p=[.4, .3, .3])]
        for notes, beat, beats, loud in chords:
            start, roll = when(bar, beat) + late(.006), rng.uniform(.004, .012) if drums else rng.uniform(.022, .038)
            for j, note in enumerate(notes):   # the fingers come down one after the other, the top note a little stronger
                piano(keys, start + j * roll + abs(late(.003)), note, beats * BEAT * .98 - j * roll,
                      .56 * loud * rng.uniform(.86, 1.1) * (1.1 if j == len(notes) - 1 else 1), .17 * j - .25, 1.7)
        for beat, note, beats, loud in line:
            pluck(when(bar, beat) + .006 + late(.004), note, beats * BEAT, loud * rng.uniform(.92, 1.05))
        if not drums:
            continue
        for beat, loud in [[(0, 1), (2.5, .75)], [(0, 1), (1.5, .45), (2.5, .8)], [(0, .95), (2.5, .7), (3.5, .4)]][rng.choice(3, p=[.5, .3, .2])]:
            hit(kicks, when(bar, beat) + late(.003), kick, loud * drums)
        for beat, loud in [(1, 1), (3, 1), (rng.choice([1.75, 3.75]), .25 * (rng.random() < .35))]:
            hit(brushes, when(bar, beat) + .012 + late(.004), puff(band(500, 4500, 1.5, 1.2), (.035, 1), (.11, .45)) + drum,
                loud * drums * rng.uniform(.85, 1.1), .1)
        for half in range(8):
            if rng.random() < .94:
                hit(hats, when(bar, half / 2) + late(.004), puff(band(5200, 8500, 2.5, 2), (.08 if half % 4 == 3 and rng.random() < .2 else .02, 1)),
                    drums * (1 if half % 2 else .7) * rng.uniform(.75, 1.15), -.25)
    first = 0
    for chords, _, notes, share in PIECE:
        for bar, beat, note, beats in notes:
            if rng.random() < share:
                piano(tune, when(first + bar, beat) + .012 + late(.01), note, beats * BEAT * .97, .5 * rng.uniform(.82, 1.12), .15, .6)
        first += len(chords)

    tune += .24 * np.roll(tune, at(.75 * BEAT), 0)[:, ::-1] + .08 * np.roll(tune, at(1.5 * BEAT), 0)   # an echo from side to side
    shake = .18 * np.sin(2 * np.pi * 3.4 * t)   # the tremolo of these pianos wanders between left and right
    keys = level(colour(keys * np.stack([1 + shake, 1 - shake], 1), band(110, 3400, .5, 1)), 0)
    tune = level(colour(tune, band(150, 3600, .5, 1)), -5)
    playing = np.repeat([drums for _, drums in bars], at(4 * BEAT))
    turn = .5 - .5 * np.cos(np.pi * (t - OVERLAP / 2) / BEAT)   # the brush goes round on the drum, once in two beats
    round_ = noise(n, band(900, 3800, 2, 1.5), .5) * (turn ** 1.5 + .12)[:, None]
    round_ *= np.interp(t - OVERLAP / 2, (np.arange(len(playing)) / RATE)[::4410], playing[::4410])[:, None]
    kit = level(kicks, -8) + level(brushes, -9.5) + level(hats, -13.5) + level(round_, -16.5)
    dry = keys + tune + level(bass, -4) + kit
    mix = level(colour(dry + level(room(.5 * keys + tune + kit, .9, band(250, 2600)), -8), band(38, 4200, 2, 1.2)), -20)
    mix = level(np.tanh(1.6 * mix), 0)   # an old tape also rounds off the peaks
    dust = level(drops(n, 11, 1, (1200, 3400), (.0002, .0006), .5), 0) + level(drops(n, .5, .3, (400, 1100), (.0008, .002), .4), -9)
    return mix + level(dust, -26) + level(noise(n, band(150, 3000, 1, 1), .5), -29)


# ---- files ----------------------------------------------------------------------------------------------------------

def save(name, sound, quality, folder):
    n = at(OVERLAP)
    fade = np.sin(np.linspace(0, np.pi / 2, n))[:, None]   # two different noises: their energies add up to 1
    sound = sound.copy()
    sound[:n] *= fade
    sound[-n:] *= fade[::-1]
    top = db(PEAK)
    for _ in range(3):   # the soft ceiling takes a little loudness away, so once more
        sound = level(sound, LOUDNESS)
        sound = np.where(np.abs(sound) > top / 2, np.sign(sound) * top / 2 * (1 + np.tanh(np.abs(sound) / (top / 2) - 1)), sound)
    encoders = subprocess.run(["ffmpeg", "-hide_banner", "-encoders"], capture_output=True, text=True).stdout
    codec = ["libvorbis", "-b:a", "96k"] if "libvorbis" in encoders else ["vorbis", "-strict", "experimental", "-q:a", str(quality)]
    file = folder / f"{name}.ogg"
    ffmpeg(sound, "-c:a", *codec, "-map_metadata", "-1", str(file))
    print(f"{file.name:16} {len(sound) / RATE:6.1f} s  {file.stat().st_size * 8 / (len(sound) / RATE) / 1000:4.0f} kbit/s")
    return sound


def main():
    folder = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else RAW
    global rng
    # The number behind a sound picks its random numbers, so each one is a take of its own. These were the best of many.
    for make, take, quality in ((rain, 2, 1.9), (sea, 14, 2.7), (night, 5, 1.6), (fire, 1, 2.8), (music, 76, 4.2)):
        if make.__name__ in sys.argv[2:] or not sys.argv[2:]:
            rng = np.random.default_rng(take)
            save("saver_" + make.__name__, make(), quality, folder)


if __name__ == "__main__":
    main()
