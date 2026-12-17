"""Two real clients on one dedicated server, one of them behind a latency proxy.

    python dev/playtest/mp/mp.py [--latency 75] [--target 26.4-fabric]

Builds the client and server launch files (the playtest harness's), starts a dedicated server on a fresh flat world,
a TCP proxy that holds every packet --latency ms each way, and two clients with their own game folders:
Alfa joins directly and runs dev/playtest/mp/alfa.txt, Bravo joins through the proxy and runs bravo.txt. The scripts
keep in step through a scoreboard (see make_scripts.py). The windows never take the focus or the mouse.

Results: dev/playtest/out/mp/{alfa,bravo}/results.json + shots, server.log, summary.json (both clients' checks and
the log lines that look like trouble).
"""
import argparse
import asyncio
import json
import re
import shutil
import sys
import threading
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
import playtest as pt  # noqa: E402

TROUBLE = re.compile(r"(?i)(exception|error|desync|mismatch|unknown payload|disconnect|kicked|lost connection|"
                     r"moved too quickly|moved wrongly|can't keep up)")


def proxy(listen_port: int, target_port: int, delay: float) -> threading.Thread:
    """Forwards 127.0.0.1:listen_port to target_port, every chunk delivered `delay` seconds after it arrived."""

    async def pipe(reader, writer):
        queue: asyncio.Queue = asyncio.Queue()

        async def feed():
            try:
                while data := await reader.read(65536):
                    await queue.put((time.monotonic() + delay, data))
            finally:
                await queue.put((0, None))

        async def drain():
            while True:
                due, data = await queue.get()
                if data is None:
                    break
                wait = due - time.monotonic()
                if wait > 0:
                    await asyncio.sleep(wait)
                writer.write(data)
                await writer.drain()
            writer.close()

        await asyncio.gather(feed(), drain(), return_exceptions=True)

    async def handle(cr, cw):
        sr, sw = await asyncio.open_connection("127.0.0.1", target_port)
        await asyncio.gather(pipe(cr, sw), pipe(sr, cw), return_exceptions=True)

    async def main():
        server = await asyncio.start_server(handle, "127.0.0.1", listen_port)
        async with server:
            await server.serve_forever()

    t = threading.Thread(target=lambda: asyncio.run(main()), daemon=True)
    t.start()
    return t


def client_launch(target: str, name: str, port: int, workdir: Path, out: Path, tile: int) -> Path:
    """The client launch file, joining the server as `name` from its own game folder."""
    launch = json.loads(pt.launch_file(target, "client").read_text(encoding="utf-8"))
    args = launch["args"]
    args[args.index("--username") + 1] = name
    i = args.index("--quickPlaySingleplayer")
    args[i:i + 2] = ["--quickPlayMultiplayer", f"127.0.0.1:{port}"]
    launch["jvmArgs"] = ["-Dcomparator.playtest.remote=1", f"-Dcomparator.playtest.tile={tile}/2"] + launch["jvmArgs"]
    base = Path(launch["workingDir"])
    workdir.mkdir(parents=True, exist_ok=True)
    for f in ("options.txt",):
        if (base / f).is_file():
            shutil.copyfile(base / f, workdir / f)
    if (base / "config").is_dir():
        shutil.copytree(base / "config", workdir / "config", dirs_exist_ok=True)
    pt.merge_properties(workdir / "options.txt", {
        "pauseOnLostFocus": "false", "soundCategory_master": "0.0", "onboardAccessibility": "false", "tutorialStep": "none",
        "skipMultiplayerWarning": "true", "joinedFirstServer": "true", "renderDistance": "6", "simulationDistance": "6",
        "fullscreen": "false", "narrator": "0",
    }, ":")
    launch["workingDir"] = str(workdir)
    file = out / f"{name}.launch.json"
    file.write_text(json.dumps(launch), encoding="utf-8")
    return file


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--target", default="26.4-fabric")
    ap.add_argument("--latency", type=float, default=75, help="ms each way for Bravo (default 75: 150 ms ping)")
    ap.add_argument("--grace", type=int, default=None, help="the server's Parry Lag Grace (ms) for this run (default: the config's)")
    ap.add_argument("--timeout", type=float, default=1500)
    ap.add_argument("--no-build", action="store_true")
    a = ap.parse_args()
    target = a.target
    out = pt.OUT / "mp"
    shutil.rmtree(out, ignore_errors=True)
    out.mkdir(parents=True)
    if not a.no_build:
        pt.prepare([(target, "client"), (target, "server")])
    run = pt.ROOT / "versions" / target / "run"
    shutil.rmtree(run / "saves" / "mp", ignore_errors=True)
    port, rcon_port, lag_port = pt.free_port(), pt.free_port(), pt.free_port()
    pt.prepare_server_dir(run, port, rcon_port)
    common = run / "config" / "skirmish-common.toml"
    common_text = common.read_text(encoding="utf-8") if common.is_file() else None
    if a.grace is not None and common_text is not None:
        common.write_text(re.sub(r'("Parry Lag Grace" = )\d+', lambda m: m.group(1) + str(a.grace), common_text), encoding="utf-8")

    # the server, on its own world
    slaunch = json.loads(pt.launch_file(target, "server").read_text(encoding="utf-8"))
    sargs = slaunch["args"]
    if "--world" in sargs:
        sargs[sargs.index("--world") + 1] = "mp"
    sfile = out / "server.launch.json"
    sfile.write_text(json.dumps(slaunch), encoding="utf-8")
    real_launch_file = pt.launch_file
    pt.launch_file = lambda t, m: sfile
    server = pt.Game(target, "server", {"out": None, "script": None, "pidfile": str(out / "server.pid")}, out / "server.log")
    pt.launch_file = real_launch_file
    games = [server]
    summary = {"latency_ms_each_way": a.latency, "parry_lag_grace": a.grace, "clients": {}, "trouble": {}}
    try:
        if not server.wait_for(r"Done \(\d", 600, "waiting for the server"):
            sys.exit("the server did not start: see " + str(out / "server.log"))
        rcon = pt.Rcon(rcon_port, "playtest")
        proxy(lag_port, port, a.latency / 1000)

        clients = {}
        for tile, (name, p) in enumerate((("Alfa", port), ("Bravo", lag_port))):
            cout = out / name.lower()
            cout.mkdir()
            lf = client_launch(target, name, p, run / f"mp-{name.lower()}", out, tile)
            pt.launch_file = lambda t, m, lf=lf: lf
            clients[name] = pt.Game(target, "client", {"out": str(cout), "script": str(HERE / f"{name.lower()}.txt"),
                                                       "pidfile": str(cout / "pid")}, cout / "game.log")
            pt.launch_file = real_launch_file
            games.append(clients[name])

        # both in: make them operators (the scripts run commands) and open the scoreboard they keep in step with
        t0 = time.time()
        while time.time() - t0 < 600:
            listed = rcon.command("list")
            if "Alfa" in listed and "Bravo" in listed:
                break
            time.sleep(2)
        else:
            raise SystemExit("the clients never both joined: " + rcon.command("list"))
        for c in ("op Alfa", "op Bravo", "gamerule send_command_feedback false", "gamerule log_admin_commands false", "scoreboard objectives add step dummy", "scoreboard objectives setdisplay list step",
                  "scoreboard players set S step 0", "scoreboard players set B step 0",
                  f"scoreboard players set P step {int(a.latency * 2 * 0.75)}"):
            pt.say(f"rcon {c}: {rcon.command(c).strip()}")

        end = time.time() + a.timeout
        for name, g in clients.items():
            if not g.wait_exit(max(1, end - time.time())):
                pt.say(f"{name} still running at the timeout: stopping it")
                g.kill(out / name.lower() / "pid")
        try:
            rcon._send(2, "stop")
        except Exception:
            pass
        if not server.wait_exit(60):
            server.kill(out / "server.pid")
    finally:
        if common_text is not None:
            common.write_text(common_text, encoding="utf-8")
        for g in games:
            if g.proc.poll() is None:
                g.kill()
            g.close()

    ok = True
    for name in ("Alfa", "Bravo"):
        res = out / name.lower() / "results.json"
        checks = json.loads(res.read_text(encoding="utf-8")).get("results", []) if res.is_file() else [
            {"name": "results", "pass": False, "detail": "no results.json"}]
        summary["clients"][name] = checks
        for c in checks:
            ok &= bool(c.get("pass"))
            pt.say(f"{name:5} {'ok  ' if c.get('pass') else 'FAIL'} {c.get('name')}: {str(c.get('detail'))[:200]}")
    for label, log in (("server", out / "server.log"), ("Alfa", out / "alfa" / "game.log"), ("Bravo", out / "bravo" / "game.log")):
        lines = [l for l in log.read_text(encoding="utf-8", errors="replace").splitlines() if TROUBLE.search(l)] if log.is_file() else []
        summary["trouble"][label] = lines[:200]
        pt.say(f"{label}: {len(lines)} log lines that look like trouble")
    summary["pass"] = ok
    (out / "summary.json").write_text(json.dumps(summary, indent=2), encoding="utf-8")
    pt.say("PASSED" if ok else "FAILED")


if __name__ == "__main__":
    main()
