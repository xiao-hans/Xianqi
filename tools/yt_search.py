"""Loopback search bridge for ytmusicapi. Expose /search through an HTTPS proxy."""
from http.server import BaseHTTPRequestHandler, HTTPServer
import json
from urllib.parse import parse_qs, urlsplit

from ytmusicapi import YTMusic


class SearchHandler(BaseHTTPRequestHandler):
    def do_GET(self):
        request = urlsplit(self.path)
        query = parse_qs(request.query).get("q", [""])[0].strip()
        if request.path != "/search" or not 0 < len(query) <= 200:
            self.send_error(400)
            return
        try:
            results = YTMusic().search(query, filter="songs", limit=30)
            songs = [
                {"id": row["videoId"], "name": row["title"], "artists": row.get("artists", [])}
                for row in results if row.get("videoId") and row.get("title")
            ]
        except Exception:
            self.send_error(502)
            return
        body = json.dumps({"songs": songs}).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *args):
        pass


if __name__ == "__main__":
    HTTPServer(("127.0.0.1", 8791), SearchHandler).serve_forever()
