import json
import secrets
import socket
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer


def get_local_ip() -> str:
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        s.connect(("8.8.8.8", 80))
        return s.getsockname()[0]
    except Exception:
        return "127.0.0.1"
    finally:
        try:
            s.close()
        except Exception:
            pass


def start_bridge(brain, on_remote_cmd, port: int = 8765):
    pin = brain.cfg.get("bridge_pin", "").strip()
    if not pin:
        pin = str(1000 + secrets.randbelow(9000))
        brain.cfg["bridge_pin"] = pin
        brain.save_cfg()

    class BridgeServer(ThreadingHTTPServer):
        allow_reuse_address = True

    class Handler(BaseHTTPRequestHandler):
        def _reply(self, code: int, obj: dict):
            body = json.dumps(obj).encode("utf-8")
            self.send_response(code)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def do_POST(self):
            if self.path != "/cmd":
                self._reply(404, {"error": "Not found"})
                return
            if self.headers.get("X-Baarish-Pin", "") != pin:
                self._reply(401, {"error": "Invalid PIN"})
                return
            try:
                length = int(self.headers.get("Content-Length", "0"))
                data = json.loads(self.rfile.read(length).decode("utf-8"))
                cmd = data.get("command", "").strip()
                if not cmd:
                    self._reply(400, {"error": "Empty command"})
                    return
                ans = on_remote_cmd(cmd)
                self._reply(200, {"reply": ans})
            except Exception as e:
                self._reply(500, {"error": str(e)})

        def log_message(self, *args):
            pass

    try:
        srv = BridgeServer(("0.0.0.0", port), Handler)
        threading.Thread(target=srv.serve_forever, daemon=True).start()
        return get_local_ip(), port, pin
    except Exception:
        return None, port, pin
