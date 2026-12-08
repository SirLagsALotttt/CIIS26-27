"""Start the JoyRun backend in the background for local development.

    python dev_server.py          start it if it isn't running yet, wait until it answers, then exit
    python dev_server.py --stop   stop the backend started by this script

Gradle runs this automatically before debug builds (see app/build.gradle.kts), so the backend is
up when the app starts. Works on Windows, macOS and Linux and uses the Python that runs it.
Per-machine settings are read from ../local.properties (never committed):
    DEMO_ROUTES=1      synthetic demo routes, no ORS key needed (not real streets)
    BACKEND_PORT=8000  port to use (the app's API_BASE_URL must match)
Output goes to backend/dev_server.log.
"""
import os
import signal
import subprocess
import sys
import time
import urllib.request
from pathlib import Path

BACKEND_DIR = Path(__file__).resolve().parent
PID_FILE = BACKEND_DIR / ".dev_server.pid"
LOG_FILE = BACKEND_DIR / "dev_server.log"
PROPERTIES_FILE = BACKEND_DIR.parent / "local.properties"


def read_properties() -> dict:
    props = {}
    if PROPERTIES_FILE.exists():
        for line in PROPERTIES_FILE.read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if line and not line.startswith("#") and "=" in line:
                key, value = line.split("=", 1)
                props[key.strip()] = value.strip()
    return props


def is_running(port: int) -> bool:
    try:
        with urllib.request.urlopen(f"http://127.0.0.1:{port}/health", timeout=1) as response:
            return response.status == 200
    except Exception:
        return False


def ensure_packages() -> bool:
    try:
        import fastapi, httpx, uvicorn  # noqa: F401
        return True
    except ImportError:
        print("Installing backend packages...", flush=True)
        result = subprocess.call([sys.executable, "-m", "pip", "install", "-q", "-r", str(BACKEND_DIR / "requirements.txt")])
        if result != 0:
            print(f"Could not install backend packages. Run: {sys.executable} -m pip install -r backend/requirements.txt",
                  file=sys.stderr)
        return result == 0


def start(port: int, props: dict) -> int:
    if is_running(port):
        print(f"Backend already running on port {port}.")
        return 0
    if not ensure_packages():
        return 1

    env = os.environ.copy()
    env.setdefault("DEMO_ROUTES", props.get("DEMO_ROUTES", "0"))
    command = [sys.executable, "-m", "uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", str(port)]
    # Detach so the backend keeps running after this script (and the Gradle build) ends.
    if os.name == "nt":
        flags = subprocess.DETACHED_PROCESS | subprocess.CREATE_NEW_PROCESS_GROUP | subprocess.CREATE_NO_WINDOW
        detach = {"creationflags": flags}
    else:
        detach = {"start_new_session": True}
    with open(LOG_FILE, "ab") as log:
        process = subprocess.Popen(command, cwd=BACKEND_DIR, env=env, stdout=log, stderr=subprocess.STDOUT,
                                   stdin=subprocess.DEVNULL, **detach)
    PID_FILE.write_text(str(process.pid))

    for _ in range(40):  # up to 20 s
        if is_running(port):
            print(f"Backend started on port {port} (log: {LOG_FILE.name}).")
            return 0
        if process.poll() is not None:
            break
        time.sleep(0.5)
    print(f"Backend did not start. See {LOG_FILE}", file=sys.stderr)
    return 1


def stop() -> int:
    if not PID_FILE.exists():
        print("No backend started by this script.")
        return 0
    pid = int(PID_FILE.read_text().strip())
    try:
        if os.name == "nt":
            subprocess.call(["taskkill", "/PID", str(pid), "/T", "/F"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        else:
            os.killpg(pid, signal.SIGTERM)
    except (ProcessLookupError, PermissionError):
        pass
    PID_FILE.unlink(missing_ok=True)
    print("Backend stopped.")
    return 0


if __name__ == "__main__":
    properties = read_properties()
    backend_port = int(properties.get("BACKEND_PORT", "8000"))
    sys.exit(stop() if "--stop" in sys.argv else start(backend_port, properties))
