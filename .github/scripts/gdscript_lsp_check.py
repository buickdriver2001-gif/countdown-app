#!/usr/bin/env python3
"""Lists every GDScript error and warning in a Godot project in one pass.

Godot prints only the first error of each script when it loads it, and a script that fails stops every script that
depends on it from loading. The editor's language server reports all of them, so this starts the editor headless
with its language server, opens each .gd file, and prints the diagnostics it sends back.

Usage: gdscript_lsp_check.py <project dir> [port]
Exit code 1 if any script has an error (or if the server never answered).
"""
import json, os, socket, subprocess, sys, time

project = os.path.realpath(sys.argv[1])
port = int(sys.argv[2]) if len(sys.argv) > 2 else 6008

files = []
for root, dirs, names in os.walk(project):
    dirs[:] = [d for d in dirs if not d.startswith(".")]
    for n in names:
        if n.endswith(".gd"):
            files.append(os.path.join(root, n))
files.sort()

log = open(os.path.join(os.path.dirname(project), "lsp-editor-log.txt"), "w")
editor = subprocess.Popen(["godot", "--headless", "--editor", "--path", project, "--lsp-port", str(port)],
                          stdout=log, stderr=subprocess.STDOUT)

def connect():
    deadline = time.time() + 180
    while time.time() < deadline:
        if editor.poll() is not None:
            print("The editor exited before its language server started (code %s)." % editor.returncode)
            sys.exit(1)
        try:
            return socket.create_connection(("127.0.0.1", port), timeout=2)
        except OSError:
            time.sleep(1)
    print("The language server did not start.")
    sys.exit(1)

sock = connect()
sock.settimeout(0.5)
buf = b""
next_id = [0]

def send(method, params, notify=False):
    msg = {"jsonrpc": "2.0", "method": method, "params": params}
    if not notify:
        next_id[0] += 1
        msg["id"] = next_id[0]
    body = json.dumps(msg).encode()
    sock.sendall(b"Content-Length: %d\r\n\r\n" % len(body) + body)

def read_messages(wait):
    """Reads whatever messages arrive within [wait] seconds."""
    global buf
    out = []
    end = time.time() + wait
    while time.time() < end:
        try:
            chunk = sock.recv(65536)
            if not chunk:
                break
            buf += chunk
        except socket.timeout:
            pass
        while True:
            head_end = buf.find(b"\r\n\r\n")
            if head_end < 0:
                break
            length = 0
            for line in buf[:head_end].split(b"\r\n"):
                if line.lower().startswith(b"content-length:"):
                    length = int(line.split(b":")[1])
            if len(buf) < head_end + 4 + length:
                break
            body = buf[head_end + 4:head_end + 4 + length]
            buf = buf[head_end + 4 + length:]
            try:
                out.append(json.loads(body))
            except ValueError:
                pass
    return out

def uri_of(path):
    return "file://" + path

send("initialize", {"processId": os.getpid(), "rootUri": uri_of(project), "rootPath": project,
                    "capabilities": {"textDocument": {"publishDiagnostics": {"relatedInformation": False}}}})
got_init = False
for _ in range(60):
    for m in read_messages(1.0):
        if m.get("id") == 1:
            got_init = True
    if got_init:
        break
if not got_init:
    print("The language server did not answer.")
    editor.kill()
    sys.exit(1)
send("initialized", {}, notify=True)
read_messages(2.0)

diags = {}
for path in files:
    with open(path, encoding="utf-8") as f:
        text = f.read()
    send("textDocument/didOpen", {"textDocument": {"uri": uri_of(path), "languageId": "gdscript", "version": 1, "text": text}}, notify=True)
    for m in read_messages(0.3):
        if m.get("method") == "textDocument/publishDiagnostics":
            diags[m["params"]["uri"]] = m["params"]["diagnostics"]

quiet_since = time.time()
deadline = time.time() + 90
while time.time() < deadline and time.time() - quiet_since < 8:
    msgs = read_messages(1.0)
    for m in msgs:
        if m.get("method") == "textDocument/publishDiagnostics":
            diags[m["params"]["uri"]] = m["params"]["diagnostics"]
            quiet_since = time.time()

send("shutdown", {})
read_messages(1.0)
send("exit", {}, notify=True)
time.sleep(1.0)
editor.kill()

errors = warnings = 0
for path in files:
    rel = os.path.relpath(path, project)
    for d in diags.get(uri_of(path), []):
        line = d["range"]["start"]["line"] + 1
        sev = d.get("severity", 1)
        kind = "ERROR" if sev == 1 else "warning" if sev == 2 else "note"
        if sev == 1:
            errors += 1
        elif sev == 2:
            warnings += 1
        print("%s %s:%d: %s" % (kind, rel, line, d["message"]))
reported = sum(1 for p in files if uri_of(p) in diags)
print("Checked %d scripts (%d reported back): %d errors, %d warnings." % (len(files), reported, errors, warnings))
if reported < len(files) * 0.9:
    print("Too few scripts reported back; the check did not run properly.")
    sys.exit(1)
sys.exit(1 if errors else 0)
