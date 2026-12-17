"""Boot a fresh loopback-only Paper server, load the JAR, and exercise console reload."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import queue
import shutil
import socket
import subprocess
import tempfile
import threading
import time
from urllib.request import Request, urlopen


USER_AGENT = "BetterLocalChat-Compatibility (https://github.com/Spolkip/BetterLocalChat)"


def request(url):
    return urlopen(Request(url, headers={"User-Agent": USER_AGENT}), timeout=90)


def download_paper(version, destination):
    with request(f"https://fill.papermc.io/v3/projects/paper/versions/{version}/builds") as response:
        builds = json.load(response)
    build = next((build for build in builds if build["channel"] == "STABLE"), None)
    if build is None:
        raise RuntimeError(f"No stable Paper build for {version}")
    package = build["downloads"]["server:default"]
    print(f"Testing Paper {version} build {build['id']} ({build['channel']})", flush=True)
    with request(package["url"]) as response, destination.open("wb") as file:
        shutil.copyfileobj(response, file)
    with destination.open("rb") as file:
        checksum = hashlib.file_digest(file, "sha256").hexdigest()
    if checksum != package["checksums"]["sha256"]:
        raise RuntimeError("Paper JAR checksum mismatch")


def wait_for(lines, process, marker, timeout):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        try:
            line = lines.get(timeout=1)
        except queue.Empty:
            if process.poll() is not None:
                break
            continue
        if "[BetterLocalChat]" in line and ("Exception" in line or "ERROR" in line):
            raise RuntimeError(f"BetterLocalChat failed on Paper: {line.strip()}")
        if marker in line:
            return
    raise RuntimeError(f"Paper did not reach {marker!r}")


def run_server(version, plugin, java):
    with tempfile.TemporaryDirectory(prefix="betterlocalchat-paper-") as work:
        directory = Path(work)
        paper = directory / "paper.jar"
        download_paper(version, paper)
        (directory / "plugins").mkdir()
        shutil.copyfile(plugin, directory / "plugins" / plugin.name)
        (directory / "eula.txt").write_text("eula=true\n", encoding="ascii")
        with socket.socket() as port:
            port.bind(("127.0.0.1", 0))
            server_port = port.getsockname()[1]
        (directory / "server.properties").write_text(
            f"server-ip=127.0.0.1\nserver-port={server_port}\n"
            "enable-query=false\nenable-rcon=false\nspawn-animals=false\nspawn-monsters=false\n"
            "view-distance=3\nsimulation-distance=3\nlevel-type=minecraft:flat\ngenerate-structures=false\n"
            'generator-settings={"layers":[{"block":"minecraft:bedrock","height":1}],"biome":"minecraft:plains"}\n',
            encoding="ascii",
        )
        with subprocess.Popen(
            [java, "-Xms512m", "-Xmx1536m", "-Dterminal.jline=false", "-Dterminal.ansi=false", "-jar", "paper.jar", "nogui"],
            cwd=directory, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace", bufsize=1,
        ) as process:
            lines = queue.Queue()

            def read_output():
                for line in process.stdout:
                    print(line.rstrip(), flush=True)
                    lines.put(line)

            reader = threading.Thread(target=read_output, daemon=True)
            reader.start()
            try:
                wait_for(lines, process, "Done (", 240)
                process.stdin.write("blc reload\n")
                process.stdin.flush()
                wait_for(lines, process, "BetterLocalChat configuration reloaded.", 30)
            finally:
                if process.poll() is None:
                    try:
                        process.stdin.write("stop\n")
                        process.stdin.flush()
                        process.wait(timeout=45)
                    except (OSError, subprocess.TimeoutExpired):
                        process.kill()
                        process.wait(timeout=15)
                reader.join(timeout=5)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("version")
    parser.add_argument("plugin", type=Path)
    parser.add_argument("--java", default="java")
    args = parser.parse_args()
    if os.environ.get("ACCEPT_MINECRAFT_EULA") != "true":
        parser.error("Set ACCEPT_MINECRAFT_EULA=true only if you accept https://aka.ms/MinecraftEULA")
    run_server(args.version, args.plugin.resolve(strict=True), args.java)


if __name__ == "__main__":
    main()
