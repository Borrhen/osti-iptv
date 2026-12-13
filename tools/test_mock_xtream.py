import json
import subprocess
import sys
import time
import unittest
import urllib.request
from pathlib import Path

PORT = 8099
HERE = Path(__file__).parent


def get(path, raw=False):
    with urllib.request.urlopen(f"http://127.0.0.1:{PORT}{path}", timeout=5) as r:
        body = r.read().decode()
        return body if raw else json.loads(body)


class MockXtreamTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.proc = subprocess.Popen(
            [sys.executable, str(HERE / "mock_xtream.py"), "--port", str(PORT),
             "--live", "20", "--vod", "30", "--series", "6"])
        for _ in range(50):
            try:
                get("/player_api.php?username=test&password=test")
                return
            except Exception:
                time.sleep(0.1)
        raise RuntimeError("mock server did not start")

    @classmethod
    def tearDownClass(cls):
        cls.proc.terminate()
        cls.proc.wait(timeout=5)

    def test_live_streams_count_follows_flag(self):
        items = get("/player_api.php?username=test&password=test&action=get_live_streams")
        self.assertEqual(20, len(items))

    def test_bad_password_gives_auth_zero(self):
        info = get("/player_api.php?username=test&password=nope")
        self.assertEqual(0, info["user_info"]["auth"])

    def test_good_login_gives_auth_one_active(self):
        info = get("/player_api.php?username=test&password=test")
        self.assertEqual(1, info["user_info"]["auth"])
        self.assertEqual("Active", info["user_info"]["status"])

    def test_series_episodes_object_for_even_list_for_odd(self):
        even = get("/player_api.php?username=test&password=test&action=get_series_info&series_id=2")
        odd = get("/player_api.php?username=test&password=test&action=get_series_info&series_id=1")
        self.assertIsInstance(even["episodes"], dict)
        self.assertIsInstance(odd["episodes"], list)

    def test_messy_data_every_seventh_item(self):
        items = get("/player_api.php?username=test&password=test&action=get_live_streams")
        seventh = items[6]
        self.assertIsNone(seventh["stream_icon"])
        self.assertIsInstance(seventh["category_id"], str)

    def test_stream_path_redirects(self):
        class NoRedirect(urllib.request.HTTPRedirectHandler):
            def redirect_request(self, *a, **k):
                return None
        opener = urllib.request.build_opener(NoRedirect)
        try:
            opener.open(f"http://127.0.0.1:{PORT}/live/test/test/1.m3u8", timeout=5)
            self.fail("expected a redirect")
        except urllib.error.HTTPError as e:
            self.assertEqual(302, e.code)
            self.assertIn("m3u8", e.headers["Location"])

    def test_icon_is_a_png(self):
        with urllib.request.urlopen(f"http://127.0.0.1:{PORT}/icons/3.png", timeout=5) as r:
            self.assertEqual("image/png", r.headers["Content-Type"])
            self.assertEqual(b"\x89PNG", r.read(4))

    def test_missing_stream_id_gives_404(self):
        try:
            urllib.request.urlopen(f"http://127.0.0.1:{PORT}/live/test/test/99999.m3u8", timeout=5)
            self.fail("expected 404")
        except urllib.error.HTTPError as e:
            self.assertEqual(404, e.code)


if __name__ == "__main__":
    unittest.main()
