#!/usr/bin/env python3
"""A stand-in for the Gemini API and the GTA Wiki, for checking Ride or Die without a real key.

Answers like the real services do (same paths, JSON shapes and errors) with canned replies chosen from what the
player said, and logs every request (one JSON line each) so a check can see what the app sent.

Usage: sidekick_mock.py <port> <log file>
"""
import json
import sys
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

KEY = "test-key-123"
PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8765
LOG = sys.argv[2] if len(sys.argv) > 2 else "mock-log.jsonl"

PAGE = """<div class="mw-parser-output"><p><b>Jason Duval</b> is one of the two protagonists of Grand Theft Auto VI,
a former soldier who works for drug runners in the Leonida Keys.</p><h2>Vehicles</h2><p>He drives a pickup truck.</p></div>"""


def answer(obj):
    text = json.dumps(obj)
    return {"candidates": [{"content": {"role": "model", "parts": [{"text": text}]}, "finishReason": "STOP"}],
            "usageMetadata": {"promptTokenCount": 120, "candidatesTokenCount": 24}}


def error(code, status, message, details=None):
    return code, {"error": {"code": code, "message": message, "status": status, "details": details or []}}


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *args):
        pass

    def _send(self, code, obj, headers=None):
        body = json.dumps(obj).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=UTF-8")
        self.send_header("Content-Length", str(len(body)))
        for k, v in (headers or {}).items():
            self.send_header(k, v)
        self.end_headers()
        self.wfile.write(body)

    def _log(self, entry):
        with open(LOG, "a") as f:
            f.write(json.dumps(entry) + "\n")

    def do_GET(self):
        url = urllib.parse.urlparse(self.path)
        q = urllib.parse.parse_qs(url.query)
        self._log({"method": "GET", "path": url.path, "query": url.query, "ua": self.headers.get("User-Agent", "")})
        if url.path == "/v1beta/models":
            if self.headers.get("x-goog-api-key") != KEY:
                return self._send(*error(400, "INVALID_ARGUMENT", "API key not valid. Please pass a valid API key.",
                                         [{"@type": "type.googleapis.com/google.rpc.ErrorInfo", "reason": "API_KEY_INVALID"}]))
            return self._send(200, {"models": [
                {"name": "models/gemini-3.8-flash", "displayName": "Gemini 3.8 Flash", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemma-4-26b-a4b-it", "displayName": "Gemma 4 26B", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/text-embedding-9", "displayName": "Embedding", "supportedGenerationMethods": ["embedContent"]},
            ]})
        if url.path == "/api.php":
            if q.get("list") == ["search"]:
                return self._send(200, {"query": {"search": [{"title": "Jason Duval", "pageid": 7}]}})
            if q.get("action") == ["parse"]:
                return self._send(200, {"parse": {"title": "Jason Duval", "text": PAGE}})
        self._send(404, {"error": "not found"})

    def do_POST(self):
        length = int(self.headers.get("Content-Length", "0"))
        raw = self.rfile.read(length) if length else b""
        url = urllib.parse.urlparse(self.path)
        try:
            body = json.loads(raw or b"{}")
        except ValueError:
            body = {}
        contents = body.get("contents", [])
        last = contents[-1] if contents else {}
        parts = last.get("parts", [])
        text = "\n".join(p.get("text", "") for p in parts if "text" in p)
        has_image = any("inline_data" in p or "file_data" in p for p in parts)
        system = "".join(p.get("text", "") for p in body.get("systemInstruction", {}).get("parts", []))
        self._log({"method": "POST", "path": url.path, "key_ok": self.headers.get("x-goog-api-key") == KEY,
                   "text": text[:400], "image": has_image, "turns": len(contents), "system": system[:300],
                   "image_bytes": sum(len(p.get("inline_data", {}).get("data", "")) for p in parts) * 3 // 4})
        if not url.path.startswith("/v1beta/models/") or not url.path.endswith(":generateContent"):
            return self._send(404, {"error": {"code": 404, "message": "not found", "status": "NOT_FOUND"}})
        if self.headers.get("x-goog-api-key") != KEY:
            return self._send(*error(400, "INVALID_ARGUMENT", "API key not valid. Please pass a valid API key.",
                                     [{"@type": "type.googleapis.com/google.rpc.ErrorInfo", "reason": "API_KEY_INVALID"}]))
        low = text.lower()
        if "[watch mode" in low:
            return self._send(200, answer({"say": "Clean drift. Keep it moving!"}))
        if "wiki notes" in low:
            return self._send(200, answer({"say": "Wiki says Jason's an ex-soldier from the Keys. Drives a pickup."}))
        if has_image:
            return self._send(200, answer({"say": "I can see your screen. Looks like a test pattern, not Vice City."}))
        if "slow down test" in low:
            return self._send(*error(429, "RESOURCE_EXHAUSTED", "Resource has been exhausted (e.g. check quota).", [
                {"@type": "type.googleapis.com/google.rpc.QuotaFailure",
                 "violations": [{"quotaId": "GenerateRequestsPerMinutePerProjectPerModel-FreeTier"}]},
                {"@type": "type.googleapis.com/google.rpc.RetryInfo", "retryDelay": "4s"}]))
        if "screen" in low or "going on" in low:
            return self._send(200, answer({"say": "Hold up, let me look.", "look": True}))
        if "who is" in low:
            return self._send(200, answer({"say": "One sec.", "lookup": "Jason Duval"}))
        if "made" in low and any(c.isdigit() for c in low):
            return self._send(200, answer({"say": "Twelve grand. We're stacking it.",
                                           "actions": [{"type": "money", "op": "add", "amount": 12000}]}))
        if "speedboat" in low:
            return self._send(200, answer({"say": "Speedboat's on the list.",
                                           "actions": [{"type": "goal_add", "text": "Buy a speedboat"}]}))
        if "remind" in low:
            return self._send(200, answer({"say": "I'll remind you.",
                                           "actions": [{"type": "remind", "text": "Check the stash", "minutes": 1}]}))
        if "watch" in low:
            return self._send(200, answer({"say": "Eyes on the TV.", "actions": [{"type": "watch", "on": True}]}))
        return self._send(200, answer({"say": "Copy that: " + text.strip()[:40]}))


if __name__ == "__main__":
    open(LOG, "w").close()
    ThreadingHTTPServer(("0.0.0.0", PORT), Handler).serve_forever()
