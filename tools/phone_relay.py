#!/usr/bin/env python3
"""Lets a real phone on your Wi-Fi reach the emulator's phone-entry page.
adb forward gives the emulator's port on 127.0.0.1 only; this relay re-exposes it on all interfaces.
Usage: python3 tools/phone_relay.py <emulator-port> [<listen-port>]   (prints the URL to type on the phone)"""
import socket, subprocess, sys, threading

emu_port = int(sys.argv[1]); listen = int(sys.argv[2]) if len(sys.argv) > 2 else emu_port + 1
local = 18000 + emu_port % 1000
subprocess.run(["adb", "forward", f"tcp:{local}", f"tcp:{emu_port}"], check=True, capture_output=True)
ip = subprocess.run("ipconfig getifaddr en0 || ipconfig getifaddr en1", shell=True, capture_output=True, text=True).stdout.strip()

def pump(a, b):
    try:
        while (d := a.recv(65536)):
            b.sendall(d)
    except OSError:
        pass
    finally:
        for s in (a, b):
            try: s.shutdown(socket.SHUT_RDWR)
            except OSError: pass

srv = socket.socket(); srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
srv.bind(("0.0.0.0", listen)); srv.listen(16)
print(f"http://{ip}:{listen}", flush=True)
while True:
    c, _ = srv.accept()
    try:
        u = socket.create_connection(("127.0.0.1", local), timeout=5)
    except OSError:
        c.close(); continue
    threading.Thread(target=pump, args=(c, u), daemon=True).start()
    threading.Thread(target=pump, args=(u, c), daemon=True).start()
