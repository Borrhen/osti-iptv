#!/usr/bin/env python3
"""Fake Xtream Codes server for Borealis tests. Credentials: test / test.

python3 tools/mock_xtream.py --port 8080 --live 500 --vod 50000 --series 2000
Flags: --slow-ms N delays each API response; --drop-after-bytes N cuts big responses mid-body.
Messy data on purpose: every 7th item has category_id as a string and a null icon; series
episodes are an object (season -> list) for even ids and a flat list for odd ids.
"""
import argparse
import colorsys
import json
import socket
import struct
import time
import zlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

HLS_DEMO = "https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_16x9/bipbop_16x9_variant.m3u8"  # 2 audio tracks, subtitles en/fr/es/ja
LIVE_CATS, VOD_CATS, SERIES_CATS = 10, 20, 10
VOD_BASE = 100_000
MP4_DEMO = "https://storage.googleapis.com/exoplayer-test-media-0/BigBuckBunny_320x180.mp4"  # films and episodes: a real MP4 (seekable, ~10 min)
USER, PASSWORD = "test", "test"
_png_cache = {}


def short_epg(stream_id):
    """Four half-hour programmes around now, base64 like real servers. Every 7th channel has no guide."""
    if stream_id % 7 == 0:
        return {"epg_listings": []}
    import base64
    b = lambda s: base64.b64encode(s.encode()).decode()
    first = int(time.time()) // 1800 * 1800
    names = ["Journal", "Match en direct", "Documentaire", "Film du soir"]
    return {"epg_listings": [{"title": b(f"{names[(stream_id + i) % 4]} ({stream_id})"), "description": b("Description de test du programme."),
                              "start_timestamp": str(first + i * 1800), "stop_timestamp": str(first + (i + 1) * 1800)} for i in range(4)]}


def png(w, h, n):
    """Small generated PNG (no fonts, no deps): a diagonal gradient whose hue depends on n. Used for logos and posters."""
    key = (w, h, n % 360)
    if key in _png_cache:
        return _png_cache[key]
    r1, g1, b1 = [int(255 * x) for x in colorsys.hsv_to_rgb((n * 0.137) % 1.0, 0.55, 0.85)]
    r2, g2, b2 = [int(255 * x) for x in colorsys.hsv_to_rgb((n * 0.137 + 0.15) % 1.0, 0.7, 0.35)]
    rows = bytearray()
    for y in range(h):
        rows.append(0)
        for x in range(w):
            t = (x / w + y / h) / 2
            rows += bytes((int(r1 + (r2 - r1) * t), int(g1 + (g2 - g1) * t), int(b1 + (b2 - b1) * t)))

    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)
    out = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(bytes(rows), 6)) + chunk(b"IEND", b"")
    _png_cache[key] = out
    return out


class Catalog:
    def __init__(self, live, vod, series):
        self.live, self.vod, self.series = live, vod, series
        self.base = "http://10.0.2.2:8080"

    @staticmethod
    def _cat(i, ncat, messy):
        c = i % ncat + 1
        return str(c) if messy else c

    def categories(self, n, prefix):
        return [{"category_id": str(i), "category_name": f"{prefix} {i}", "parent_id": 0} for i in range(1, n + 1)]

    def live_streams(self):
        out = []
        for i in range(self.live):
            messy = i % 7 == 6
            out.append({
                "num": i + 1, "name": f"Chaine {i + 1}", "stream_type": "live", "stream_id": i + 1,
                "stream_icon": None if messy else f"{self.base}/icons/{i + 1}.png",
                "category_id": self._cat(i, LIVE_CATS, messy),
            })
        return out

    def vod_streams(self):
        out = []
        for i in range(self.vod):
            messy = i % 7 == 6
            out.append({
                "num": i + 1, "name": f"Film {i + 1}", "stream_type": "movie", "stream_id": VOD_BASE + i + 1,
                "stream_icon": None if messy else f"{self.base}/posters/{i + 1}.png",
                "rating": None if messy else str(round(5 + (i % 50) / 10, 1)),
                "category_id": self._cat(i, VOD_CATS, messy), "container_extension": "mp4",
            })
        return out

    def series_list(self):
        out = []
        for i in range(self.series):
            messy = i % 7 == 6
            out.append({
                "num": i + 1, "name": f"Serie {i + 1}", "series_id": i + 1,
                "cover": None if messy else f"{self.base}/covers/{i + 1}.png",
                "plot": "<b>Une</b> histoire &amp; des gens.", "category_id": self._cat(i, SERIES_CATS, messy),
                "genre": "Crime, Drama" if i % 2 == 0 else "Comedy", "rating": None if messy else str(round(6 + (i % 40) / 10, 1)),
            })
        return out

    def series_info(self, sid):
        def ep(s, e):
            return {"id": str(sid * 100 + s * 10 + e), "episode_num": e, "season": s, "title": f"S{s}E{e}",
                    "container_extension": "mp4"}
        seasons = {str(s): [ep(s, e) for e in range(1, 4)] for s in (1, 2)}
        episodes = seasons if sid % 2 == 0 else [x for v in seasons.values() for x in v]
        return {"info": {"name": f"Serie {sid}", "plot": "Synopsis", "genre": "Crime, Drama", "releaseDate": "2023-04-02"}, "episodes": episodes}

    def vod_info(self, vid):
        return {"info": {"plot": f"Synopsis du film {vid}", "rating": "7.5"},
                "movie_data": {"stream_id": vid, "container_extension": "mp4"}}


def make_handler(cat, slow_ms, drop_after):
    class H(BaseHTTPRequestHandler):
        def log_message(self, *a):
            pass

        def _send(self, obj, status=200):
            body = json.dumps(obj, separators=(",", ":")).encode()
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            if drop_after and len(body) > drop_after:
                self.wfile.write(body[:drop_after])
                self.wfile.flush()
                self.connection.shutdown(socket.SHUT_RDWR)
                self.close_connection = True
                return
            self.wfile.write(body)

        def do_GET(self):
            u = urlparse(self.path)
            q = {k: v[0] for k, v in parse_qs(u.query).items()}
            if u.path == "/player_api.php":
                if slow_ms:
                    time.sleep(slow_ms / 1000)
                if q.get("username") != USER or q.get("password") != PASSWORD:
                    return self._send({"user_info": {"auth": 0}})
                a = q.get("action")
                if a is None:
                    return self._send({"user_info": {"auth": 1, "status": "Active", "username": USER,
                                                     "exp_date": "1804000000", "max_connections": "1", "active_cons": "0", "is_trial": "0"},
                                       "server_info": {"url": "mock", "port": "8080"}})
                table = {
                    "get_live_categories": lambda: cat.categories(LIVE_CATS, "Live"),
                    "get_vod_categories": lambda: [dict(c, category_name={1: "FR - Drame", 2: "TR - Thriller", 3: "EN - Crime"}.get(i, c["category_name"]))
                                                   for i, c in enumerate(cat.categories(VOD_CATS, "Films"))],
                    "get_series_categories": lambda: cat.categories(SERIES_CATS, "Series"),
                    "get_live_streams": cat.live_streams,
                    "get_vod_streams": cat.vod_streams,
                    "get_series": cat.series_list,
                    "get_series_info": lambda: cat.series_info(int(q.get("series_id", "1"))),
                    "get_vod_info": lambda: cat.vod_info(int(q.get("vod_id", "1"))),
                    "get_short_epg": lambda: short_epg(int(q.get("stream_id", "1"))),
                }
                if a in table:
                    return self._send(table[a]())
                return self._send({"error": "unknown action"}, 400)
            parts = u.path.strip("/").split("/")
            if len(parts) == 2 and parts[0] in ("icons", "posters", "covers") and parts[1].endswith(".png") and parts[1][:-4].isdigit():
                n = int(parts[1][:-4])
                body = png(160, 120, n) if parts[0] == "icons" else png(240, 360, n)
                self.send_response(200)
                self.send_header("Content-Type", "image/png")
                self.send_header("Content-Length", str(len(body)))
                self.send_header("Cache-Control", "max-age=3600")
                self.end_headers()
                self.wfile.write(body)
                return
            if len(parts) == 4 and parts[0] in ("live", "movie", "series") and parts[1:3] == [USER, PASSWORD]:
                sid = int(parts[3].split(".")[0]) if parts[3].split(".")[0].isdigit() else -1
                ok = {"live": 1 <= sid <= cat.live,
                      "movie": VOD_BASE < sid <= VOD_BASE + cat.vod,
                      "series": sid > 0}[parts[0]]
                if ok:
                    self.send_response(302)
                    self.send_header("Location", HLS_DEMO if parts[0] == "live" else MP4_DEMO)
                    self.send_header("Content-Length", "0")
                    self.end_headers()
                    return
            self.send_response(404)
            self.send_header("Content-Length", "0")
            self.end_headers()
    return H


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--port", type=int, default=8080)
    p.add_argument("--live", type=int, default=500)
    p.add_argument("--vod", type=int, default=50_000)
    p.add_argument("--series", type=int, default=2_000)
    p.add_argument("--slow-ms", type=int, default=0)
    p.add_argument("--drop-after-bytes", type=int, default=0)
    a = p.parse_args()
    cat = Catalog(a.live, a.vod, a.series)
    cat.base = f"http://10.0.2.2:{a.port}"  # how the Android emulator reaches this machine
    srv = ThreadingHTTPServer(("0.0.0.0", a.port), make_handler(cat, a.slow_ms, a.drop_after_bytes))
    print(f"mock xtream on :{a.port} live={a.live} vod={a.vod} series={a.series}", flush=True)
    srv.serve_forever()


if __name__ == "__main__":
    main()
