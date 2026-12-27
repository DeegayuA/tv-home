#!/usr/bin/env python3
"""A camera in the home network that looks at the virtual TV: python3 camera.py PORT

GET /video    one JPEG after the other (multipart/x-mixed-replace), as an old phone or a cheap camera sends them
GET /picture  the last one of them, for whoever wants to see what the camera saw

Each picture is the TV's own screen, in perspective as from a camera that stands at the side, on a dark wall. The picture is as
bright as the camera likes, as with a webcam: that follows the screen slowly.
"""
import http.server
import io
import socket
import subprocess
import sys
import threading
import time

import numpy as np
from PIL import Image

WIDE, HIGH = 960, 540
# Where the camera sees the corners of the screen: top left, bottom left, bottom right, top right. 75 percent of the width.
CORNERS = ((110, 62), (128, 452), (826, 502), (836, 34))
WALL = (34, 34, 36)
# The exposure aims at this average (of 255), and comes nearer to it with this time in seconds.
AIM, SLOW = 80.0, 0.5
BOUNDARY = "picture"


def screen(raw):
    """The bytes of screencap: a header of 12 bytes, or 16 with the colour space (Android 9 and later), and then RGBA."""
    wide, high = (int(n) for n in np.frombuffer(raw[:8], "<u4"))
    header = len(raw) - wide * high * 4
    if wide < 1 or high < 1 or header not in (12, 16):
        raise ValueError("no screenshot: %d bytes" % len(raw))
    return Image.frombuffer("RGBA", (wide, high), raw[header:], "raw", "RGBA", 0, 1).convert("RGB")


def perspective(wide, high):
    """The eight numbers of Image.transform: they lead from each pixel of the camera to its place on the screen."""
    rows, right = [], []
    for (x, y), (u, v) in zip(CORNERS, ((0, 0), (0, high), (wide, high), (wide, 0))):
        rows.append([x, y, 1, 0, 0, 0, -u * x, -u * y])
        rows.append([0, 0, 0, x, y, 1, -v * x, -v * y])
        right += [u, v]
    return np.linalg.solve(np.array(rows, float), np.array(right, float)).tolist()


def corners_dark():
    """How much light the lens lets through: less towards the corners."""
    y, x = np.mgrid[0:HIGH, 0:WIDE]
    far = ((x - WIDE / 2) / (WIDE / 2)) ** 2 + ((y - HIGH / 2) / (HIGH / 2)) ** 2
    return (1 - 0.18 * far)[..., None].astype(np.float32)


class Camera:
    """What one listener sees. Each has its own exposure."""

    lens = corners_dark()
    wall = Image.new("RGB", (WIDE, HIGH), WALL)
    mask = {}   # per size of the screen: its perspective, and where it is in the picture

    def __init__(self):
        self.gain, self.at = 1.0, None

    def picture(self, tv, now):
        """The JPEG of this screen at this time (in seconds)."""
        tv = tv.reduce(2)   # a pixel of the camera sees several of the TV, and BILINEAR would only look at four of them
        if tv.size not in self.mask:
            to = perspective(*tv.size)
            white = Image.new("L", tv.size, 255)
            self.mask[tv.size] = to, white.transform((WIDE, HIGH), Image.Transform.PERSPECTIVE, to, Image.Resampling.BILINEAR)
        to, mask = self.mask[tv.size]
        seen = tv.transform((WIDE, HIGH), Image.Transform.PERSPECTIVE, to, Image.Resampling.BILINEAR)
        light = np.asarray(Image.composite(seen, self.wall, mask), np.float32) * self.lens
        wanted = min(1.6, max(0.5, AIM / max(1.0, float(light.mean()))))
        if self.at is None:
            self.gain = wanted
        else:
            self.gain += (wanted - self.gain) * (1 - np.exp((self.at - now) / SLOW))
        self.at = now
        out = io.BytesIO()
        Image.fromarray(np.clip(light * self.gain, 0, 255).astype(np.uint8)).save(out, "JPEG", quality=85)
        return out.getvalue()


class Handler(http.server.BaseHTTPRequestHandler):
    last = b""

    def do_GET(self):
        if self.path == "/picture" and Handler.last:
            self.answer("image/jpeg", len(Handler.last))
            self.wfile.write(Handler.last)
        elif self.path == "/video":
            self.answer("multipart/x-mixed-replace; boundary=" + BOUNDARY)
            self.video()
        else:
            self.send_error(404)

    def answer(self, kind, length=None):
        self.send_response(200)
        self.send_header("Content-Type", kind)
        if length is not None:
            self.send_header("Content-Length", str(length))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()

    def video(self):
        camera, count, began, missed = Camera(), 0, time.monotonic(), 0
        self.connection.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
        self.connection.setsockopt(socket.SOL_SOCKET, socket.SO_SNDBUF, 65536)   # pictures that wait here would come late
        say("somebody looks: %s" % self.client_address[0])
        try:
            while True:
                try:
                    raw = subprocess.run(["adb", "exec-out", "screencap"], stdin=subprocess.DEVNULL, capture_output=True,
                                         timeout=10, check=True).stdout
                    tv = screen(raw)
                except (OSError, ValueError, subprocess.SubprocessError) as problem:
                    missed += 1
                    if missed % 20 == 1:
                        say("no picture of the TV: %s" % problem)
                    time.sleep(0.1)   # only here: a TV that is gone must not cost a whole processor
                    continue
                jpeg = Handler.last = camera.picture(tv, time.monotonic())
                self.wfile.write(b"--%s\r\nContent-Type: image/jpeg\r\nContent-Length: %d\r\n\r\n%s\r\n"
                                 % (BOUNDARY.encode(), len(jpeg), jpeg))
                self.wfile.flush()
                count += 1
        except OSError:   # nobody listens any more
            pass
        seconds = time.monotonic() - began
        say("nobody looks any more: %d pictures in %.0f s, %.1f in a second, %d missed" % (count, seconds, count / max(seconds, 0.001), missed))

    def log_message(self, *args):
        """Its own lines are enough."""


def say(line):
    print("camera: " + line, flush=True)


if __name__ == "__main__":
    # The virtual TV finds this computer's own address under 10.0.2.2, and nobody else can look.
    server = http.server.ThreadingHTTPServer(("127.0.0.1", int(sys.argv[1])), Handler)
    server.daemon_threads = True
    say("ready")
    server.serve_forever()
