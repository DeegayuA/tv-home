#!/usr/bin/env python3
"""LEDs behind the virtual TV: python3 lights.py

They answer as a WLED controller does, as far as TV Home asks: /json/info, /json/state and the beginning of /json/cfg over HTTP
(port 80), and the colours of single LEDs over UDP (port 21324, "DNRGB"). GET /wall is for the test. It tells in one line what
is to be seen on the wall:

    on live | top green, right blue, bottom yellow, left red | first green, last red

"live" means colours for single LEDs. Else it is "sound" or another effect, and behind it stand the last live colours. The sides
are right for a strip that is set up with CORNERS.
"""
import http.server
import json
import socket
import threading
import time

LEDS = 40
# The LED at the top left, top right, bottom right and bottom left corner of the TV.
CORNERS = (0, 12, 20, 32)
NAMES = {(1, 0, 0): "red", (0, 1, 0): "green", (0, 0, 1): "blue", (1, 1, 0): "yellow", (1, 0, 1): "pink", (0, 1, 1): "cyan",
         (1, 1, 1): "white"}
# The effects with which the app lets the lights move with the sound (Lights.SOUNDS).
SOUNDS = (129, 156, 135, 130, 136, 134, 148)

info = {"ver": "16.0.1", "leds": {"count": LEDS, "rgbw": False}, "name": "Made-up lights", "udpport": 21324, "live": False,
        "liveseg": -1, "brand": "WLED", "mac": "00005e005301"}
config = {"rev": [1, 0], "id": {"mdns": "made-up-lights", "name": "Made-up lights"}}
state = {"on": False, "bri": 128, "transition": 7, "nl": {"on": False, "dur": 60, "mode": 1, "tbri": 0}, "udpn": {"send": False},
         "seg": [{"id": 0, "start": 0, "stop": LEDS, "grp": 1, "spc": 0, "of": 0, "on": True, "frz": False, "bri": 255,
                  "col": [[255, 160, 0], [0, 0, 0], [0, 0, 0]], "fx": 0, "sx": 128, "ix": 128, "pal": 0, "rev": False, "mi": False}]}
leds = [(0, 0, 0)] * LEDS
until = 0.0   # so long the colours for single LEDs count
born = time.monotonic()


def named(some):
    """The colour of these LEDs as a whole."""
    parts = [sum(led[k] for led in some) / len(some) for k in range(3)]
    if max(parts) < 4:
        return "dark"
    # An LED needs much less power for half of the light: so yellow has only a third as much green as red.
    return NAMES[tuple(int(part > 0.3 * max(parts)) for part in parts)]


def wall():
    sides = []
    for side, first, last in zip(("top", "right", "bottom", "left"), CORNERS, CORNERS[1:] + (CORNERS[0] + LEDS,)):
        corner = (last - first) // 4   # there two colours meet
        sides.append("%s %s" % (side, named([leds[i % LEDS] for i in range(first + corner, last - corner)])))
    effect = state["seg"][0]["fx"]
    look = "live" if time.monotonic() < until else "sound" if effect in SOUNDS else "effect %d" % effect
    return "%s | %s | first %s, last %s" % ("on " + look if state["on"] else "off", ", ".join(sides), named(leds[:1]), named(leds[-1:]))


def change(told):
    """A message to /json/state."""
    for segment in [told["seg"]] if isinstance(told.get("seg"), dict) else told.get("seg", []):
        if segment.get("id", 0) == 0:
            state["seg"][0].update(segment)
    state.update((key, value) for key, value in told.items() if key in ("on", "bri"))


class Handler(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path == "/wall":
            self.answer("text/plain", wall())
        elif self.path in ("/json/info", "/json/state", "/json/cfg"):
            info["uptime"] = int(time.monotonic() - born)
            told = {"/json/info": info, "/json/state": state, "/json/cfg": config}[self.path]
            self.answer("application/json", json.dumps(told, separators=(",", ":")))
        else:
            self.send_error(404)

    def do_POST(self):
        told = self.rfile.read(int(self.headers["Content-Length"])).decode()
        if self.path != "/json/state":
            self.send_error(404)
            return
        say(told)
        change(json.loads(told))
        self.answer("application/json", '{"success":true}')

    def answer(self, kind, text):
        self.send_response(200)
        self.send_header("Content-Type", kind)
        self.send_header("Content-Length", str(len(text)))
        self.end_headers()
        self.wfile.write(text.encode())

    def log_message(self, *args):
        """Its own lines are enough."""


def listen(line):
    global until
    while True:
        told = line.recv(2048)
        if len(told) < 2 or told[0] != 4:
            continue
        until = time.monotonic() + told[1]   # 0: they are over
        for i in range((len(told) - 4) // 3):
            led = (told[2] << 8 | told[3]) + i
            if led < LEDS:
                leds[led] = tuple(told[4 + 3 * i:7 + 3 * i])


def say(line):
    print("lights: %.1f %s" % (time.monotonic(), line), flush=True)


if __name__ == "__main__":
    # The virtual TV finds this computer's own address under 10.0.2.2, and nobody else can reach the lights.
    line = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    line.bind(("127.0.0.1", 21324))
    threading.Thread(target=listen, args=(line,), daemon=True).start()
    server = http.server.ThreadingHTTPServer(("127.0.0.1", 80), Handler)
    server.daemon_threads = True
    say("ready")
    server.serve_forever()
