"""Build matching client/server JARs into one verified distribution, with disposable intermediates."""

import argparse
import hashlib
import json
import os
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = "dev/betterlitematica/"


def check_jar(path, version, role):
    with zipfile.ZipFile(path) as jar:
        entries = set(jar.namelist())
        if jar.testzip() or len(entries) != len(jar.namelist()):
            raise ValueError(f"Corrupt or duplicate entries in {path}")
        required = {BASE + "team/" + name + ".class" for name in ("CrewBoard", "CrewServer", "CrewPackets")}
        if role != "server":
            required.update(
                BASE + "fabric/" + name + ".class"
                for name in ("CrewClient", "CrewWork", "ConstructionPlan", "PrinterEngine")
            )
        elif any(name.startswith(BASE + "fabric/") for name in entries):
            raise ValueError(f"Client classes on dedicated server: {path}")
        if role == "Forge":
            required.add("META-INF/mods.toml")
            metadata = jar.read("META-INF/mods.toml").decode("utf8")
            if f'versionRange="[{version}]"' not in metadata or "fabric.mod.json" in entries:
                raise ValueError(f"Wrong Forge target: {path}")
        else:
            meta = json.loads(jar.read("fabric.mod.json"))
            if meta["depends"]["minecraft"] != version or meta["environment"] != role:
                raise ValueError(f"Wrong target: {path}")
            required.update(meta["mixins"])
        if required - entries:
            raise ValueError(f"Missing entries in {path}: {required - entries}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    forge = parser.add_mutually_exclusive_group()
    forge.add_argument("--forge-home", type=Path)
    forge.add_argument(
        "--forge-all",
        action="store_true",
        help="Build each pinned native Forge target from its official installer",
    )
    parser.add_argument("--forge-version", default="47.4.28")
    parser.add_argument("--mixin-extras", type=Path)
    parser.add_argument("--offline", action="store_true")
    parser.add_argument("--output-dir", type=Path, default=ROOT / "build/distributions")
    args = parser.parse_args()
    out = args.output_dir.resolve()
    out.mkdir(parents=True, exist_ok=True)
    games = [item["minecraft"] for item in json.loads((ROOT / "targets.json").read_text("utf8"))["targets"]]
    launcher = (
        [
            shutil.which("pwsh") or "powershell.exe",
            "-NoProfile",
            "-Command",
            "& ./scripts/build.ps1 -Tasks ([string[]]($env:BL_BUNDLE_ARGS | ConvertFrom-Json))",
        ]
        if os.name == "nt"
        else ["bash", "scripts/build.sh"]
    )
    with tempfile.TemporaryDirectory(prefix="bl-", dir=out) as scratch:
        stage = Path(scratch) / "build"
        flags = [f"-PbuildRoot={stage}"]
        if args.offline:
            flags.append("--offline")
        jobs = [f":fabric-{v}:build" for v in games]
        if args.forge_all:
            flags.extend(["-I", str(ROOT / "forge-matrix/stage.gradle")])
            jobs.append("stageMatrix")
        if args.forge_home:
            flags.extend([f"-PforgeHome={args.forge_home.resolve()}", f"-PforgeVersion={args.forge_version}"])
            if args.mixin_extras:
                flags.append(f"-PforgeExtras={args.mixin_extras.resolve()}")
            jobs.append(":fabric-1.20.1:forgeCheck")
        # Keep drive letters and spaces intact across the PowerShell script boundary.
        if os.name == "nt":
            env = dict(os.environ, BL_BUNDLE_ARGS=json.dumps(flags + jobs))
            subprocess.run(launcher, cwd=ROOT, env=env, check=True)
        else:
            subprocess.run(launcher + flags + jobs, cwd=ROOT, check=True)
        meta = stage / "fabric-1.20.1/generated/resources/adapter/fabric.mod.json"
        version = json.loads(meta.read_text("utf8"))["version"]
        forge_jars = {}
        if args.forge_all:
            sys.dont_write_bytecode = True
            sys.path.insert(0, str(ROOT / "forge-matrix"))
            import matrix

            if args.offline:
                os.environ["BL_FORGE_OFFLINE"] = "1"
            forge_jars = matrix.build_all(Path(scratch), args.mixin_extras)
        elif args.forge_home:
            forge_jars["1.20.1"] = (
                stage / f"fabric-1.20.1/forge/libs/betterlitematica-forge-1.20.1-{version}.jar"
            )
        suffix = "" if args.forge_all else "-Forge1201" if args.forge_home else "-Fabric"
        dest = out / f"BetterLitematica-{version}{suffix}.zip"
        package = stage / "package.zip"
        hashes = []
        with zipfile.ZipFile(package, "w", zipfile.ZIP_DEFLATED) as archive:

            def include(path, folder, game, role):
                check_jar(path, game, role)
                key = f"{folder}/{path.name}"
                hashes.append(hashlib.sha256(path.read_bytes()).hexdigest() + "  " + key)
                archive.write(path, key)

            for game in games:
                build = stage / f"fabric-{game}"
                include(
                    build / f"libs/betterlitematica-fabric-{game}-{version}.jar",
                    "Fabric/client",
                    game,
                    "client",
                )
                include(
                    build / f"server/betterlitematica-crew-server-{game}-{version}.jar",
                    "Fabric/server",
                    game,
                    "server",
                )
            for game, path in forge_jars.items():
                include(path, "Forge", game, "Forge")
            if args.forge_all:
                archive.write(ROOT / "forge-matrix/targets.json", "Forge/targets.json")
            archive.writestr("SHA256SUMS.txt", "\n".join(hashes) + "\n")
            archive.write(ROOT / "THIRD_PARTY_NOTICES.md", "THIRD_PARTY_NOTICES.md")
            guide = (ROOT / "docs/施工计划.md").read_text("utf8")
            intro = f"BetterLitematica {version}\n\n先解压，移出旧版，只选一个与游戏版本、加载器和用途匹配的 JAR 放入 mods。\n"
            intro += "Fabric/client 是客户端，Fabric/server 是可选独立服组件。两端都需要对应游戏版本的 Fabric API。\n"
            if args.forge_all:
                intro += "Forge 客户端和服务器使用同一个对应版本的 JAR，不需要 Fabric API。具体 Forge 版本见 Forge/targets.json。\n"
                intro += "Forge 未发布 Minecraft 1.20.5 和 1.21.2 的加载器，这两版仅提供 Fabric。\n"
            elif args.forge_home:
                intro += (
                    "Forge 目录适用于 1.20.1 的 Forge 47.2.0 及以上 47.x，客户端和服务器使用同一个 JAR。\n"
                )
            intro += "仅在允许打印的服务器使用。按 Z + X 加载投影，确保队友对齐同一份图纸。\n\n"
            instructions = guide[guide.index("### 整图合作") : guide.index("### 安装和同步")]
            archive.writestr(
                "安装与合作打印.txt",
                (intro + instructions.replace("**", "").replace("### ", "")).encode("utf-8-sig"),
            )
        with zipfile.ZipFile(package) as archive:
            if archive.testzip():
                raise ValueError("Distribution CRC check failed")
        os.replace(package, dest)
    print(dest)


if __name__ == "__main__":
    main()
