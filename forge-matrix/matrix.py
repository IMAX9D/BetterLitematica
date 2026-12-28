"""Build native Forge mods from the same version overlays prepared by Loom."""

import concurrent.futures
import hashlib
import json
import os
import subprocess
import zipfile
from pathlib import Path

from mapping import merge

here = Path(__file__).resolve().parent
root = here.parent
port = root / "forge-1.20.1"
targets = json.loads((here / "targets.json").read_text())
pins = {v: info["forge"] for v, info in targets.items()}
games = {t["minecraft"]: t for t in json.loads((root / "targets.json").read_text())["targets"]}
gradle = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches"
cache = gradle / "modules-2/files-2.1"
package = Path("dev/betterlitematica")


def read(file):
    return file.read_text("utf-8-sig")


def put(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data.encode("utf8") if isinstance(data, str) else data)


def checked(cmd, log, **kwargs):
    with log.open("w", encoding="utf8") as stream:
        r = subprocess.run(list(map(str, cmd)), stdout=stream, stderr=subprocess.STDOUT, **kwargs)
    if r.returncode:
        raise RuntimeError(log.name + "\n" + log.read_bytes().decode("utf8", "replace")[:2400])


def cp(files):
    return os.pathsep.join(map(str, files))


def java(work, args, log, cmd="java"):
    file = work / (log + ".args")
    put(file, "\n".join('"' + str(a).replace("\\", "/") + '"' for a in args))
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        cmd = Path(java_home) / "bin" / (cmd + ".exe" if os.name == "nt" else cmd)
    checked([cmd, "@" + str(file)], work / (log + ".log"))


def download(url, path, sha=None):
    if not url.startswith("https://"):
        raise ValueError(url)
    path.parent.mkdir(parents=True, exist_ok=True)
    # Optional read-only mirror of the pinned installer inputs. Compiled classes,
    # intermediate game JARs and generated sources never enter this cache.
    if not path.exists() and os.environ.get("BL_FORGE_INPUTS"):
        source = Path(os.environ["BL_FORGE_INPUTS"]) / path.parent.name / path.name
        if source.is_file() and (sha or path.name == "installer.jar"):
            put(path, source.read_bytes())
    if not path.exists() or (sha and hashlib.sha1(path.read_bytes()).hexdigest() != sha):
        if os.environ.get("BL_FORGE_OFFLINE") == "1":
            raise FileNotFoundError("Missing offline Forge input: " + str(path.name))
        temp = path.with_suffix(path.suffix + ".part")
        subprocess.run(
            [
                "curl",
                "--fail",
                "--silent",
                "--show-error",
                "--location",
                "--retry",
                "4",
                "--retry-all-errors",
                "--connect-timeout",
                "15",
                "--max-time",
                "180",
                url,
                "-o",
                str(temp),
            ],
            check=True,
        )
        if sha and hashlib.sha1(temp.read_bytes()).hexdigest() != sha:
            raise ValueError("Checksum mismatch for " + str(path))
        temp.replace(path)
    return path


def install_files(base, v):
    ver = v + "-" + pins[v]
    home = base / v
    prefix = "https://maven.minecraftforge.net/net/minecraftforge/forge/" + ver + "/forge-" + ver
    jar = download(prefix + "-installer.jar", home / "installer.jar")
    if hashlib.sha256(jar.read_bytes()).hexdigest() != targets[v]["installerSha256"]:
        raise ValueError("Unexpected Forge installer for " + v)
    with zipfile.ZipFile(jar) as installer:
        profile = json.loads(installer.read("install_profile.json"))
        version = json.loads(installer.read("version.json"))
        artifacts = {}
        for lib in profile["libraries"] + version["libraries"]:
            name = lib["name"]
            meta = lib.get("downloads", {}).get("artifact", {})
            if name.endswith(":universal") and name.startswith("net.minecraftforge:forge:"):
                internal = "maven/" + meta["path"]
                if internal in installer.namelist():
                    put(home / "universal.jar", installer.read(internal))
                else:
                    download(prefix + "-universal.jar", home / "universal.jar", meta.get("sha1"))
                continue
            if not meta.get("url"):
                continue
            module = name.split(":")[1]
            if module == "mcp_config":
                if not name.endswith("@zip") or "MERGE_MAPPING" not in str(profile["processors"]):
                    continue
            elif module not in (
                "fmlcore",
                "fmlloader",
                "javafmllanguage",
                "forgespi",
                "eventbus",
                "mergetool-api",
                "mergetool",
                "maven-artifact",
                "modlauncher",
                "securejarhandler",
                "securemodules",
                "mixin",
                "bootstrap-api",
                "coremods-api",
            ):
                continue
            artifacts[base / "libs" / Path(meta["path"]).name] = (meta["url"], meta.get("sha1"))
    if not (home / "universal.jar").exists():
        download(prefix + "-universal.jar", home / "universal.jar")
    if games[v]["mappingMode"] == "yarn":
        metadata = json.loads(read(gradle / "fabric-loom" / v / "mojang_minecraft_info.json"))
        m = metadata["downloads"]["client_mappings"]
        artifacts[home / "moj.txt"] = (m["url"], m["sha1"])
    return artifacts


def tools(base):
    libs = []
    for group, name, ver in [
        ("net.fabricmc", "tiny-remapper", "0.14.0"),
        ("net.fabricmc", "mapping-io", "0.8.0"),
        *[
            ("org.ow2.asm", n, "9.10.1")
            for n in ("asm", "asm-commons", "asm-tree", "asm-util", "asm-analysis")
        ],
    ]:
        filename = name + "-" + ver + ".jar"
        local = next((cache / group / name / ver).glob("*/" + filename), None)
        if not local:
            repo = (
                "https://maven.fabricmc.net/"
                if group == "net.fabricmc"
                else "https://repo.maven.apache.org/maven2/"
            )
            local = download(
                repo + group.replace(".", "/") + "/" + name + "/" + ver + "/" + filename,
                base / "libs" / filename,
            )
        libs.append(local)
    output = base / "tools"
    output.mkdir(exist_ok=True)
    java(
        base,
        [
            "-proc:none",
            "-encoding",
            "UTF-8",
            "-d",
            output,
            "-cp",
            cp(libs),
            port / "tools/ForgeMappings.java",
            port / "tools/ForgeChecks.java",
        ],
        "tools",
        "javac",
    )
    return [output] + libs


class Target:
    def __init__(self, base, v, classpath):
        self.game = v
        self.major = int(pins[v].split(".")[0])
        self.java = games[v]["java"]
        self.official = games[v]["mappingMode"] == "official"
        self.work = base / v
        self.build = base / "build" / ("fabric-" + v)
        self.sources = self.build / "generated/sources/adapter"
        self.resources = self.build / "generated/resources/adapter"
        self.output = self.work / "src"
        self.libs = install_files(base, v)
        self.tools = classpath
        self.api = self.work / "universal.jar" if self.official else self.work / "named.jar"
        self.access = self.resources / "betterlitematica.accesswidener"
        self.at = self.work / "accesstransformer.cfg"
        self.gamecp = [Path(x) for x in read(self.build / "cp.txt").split(os.pathsep)]
        self.tiny = None if self.official else Path(read(self.build / "mapping.txt").strip())
        self.map = self.work / "merged.tsrg"

    def remap(self, reverse):
        args = [
            "-Xmx1300m",
            "-cp",
            cp(self.tools),
            "ForgeMappings",
            "api" if reverse else "mod",
            self.tiny,
            self.map,
        ]
        if reverse:
            args.extend([self.work / "universal.jar", self.api])
        else:
            args.extend([self.work / "classes", self.work / "srg.jar", self.access, self.at, self.api])
            args.extend(p for p in self.gamecp if p.name.startswith("minecraft-") and p.suffix == ".jar")
        java(self.work, args, "api" if reverse else "remap")

    def prepare(self):
        if not self.official and not self.api.exists():
            mcp = next((p for p in self.libs if p.suffix == ".zip"), None)
            merge(self.work / "moj.txt", mcp, self.map)
            self.remap(True)

    def compile(self, extra):
        paths = [self.api, extra] + [p for p in self.libs if p.suffix == ".jar"] + self.gamecp
        args = [
            "-encoding",
            "UTF-8",
            "--release",
            self.java,
            "-proc:none",
            "-Xmaxerrs",
            "300",
            "-cp",
            cp(paths),
            "-d",
            self.work / "classes",
            *self.output.rglob("*.java"),
        ]
        java(self.work, args, "compile", "javac")


def official_at(t):
    rules = []
    for line in read(t.access).splitlines():
        parts = line.split()
        if not parts or parts[0].startswith("#") or parts[0] == "accessWidener":
            continue
        if parts[0] != "accessible":
            raise ValueError(line)
        owner = "public " + parts[2].replace("/", ".")
        if parts[1] == "class":
            rules.append(owner)
        else:
            if parts[3] == "<init>" and owner not in rules:
                rules.append(owner)
            rules.append(owner + " " + parts[3] + (parts[4] if parts[1] == "method" else ""))
    put(t.at, "\n".join(rules) + "\n")


def check_terrain(t, meta):
    # The version overlay selects a complete, mutually dependent set of hooks.
    # Check the packaged config against the source files, not just its own entries.
    sources = t.sources / package / "fabric/mixin"
    expected = sorted(p.stem for p in sources.glob("Terrain*.java"))
    actual = sorted(n for n in meta["client"] if n.startswith("Terrain"))
    if not expected or actual != expected:
        raise ValueError(f"{t.game}: expected terrain hooks {expected}, packaged {actual}")
    if (
        meta.get("plugin") != "dev.betterlitematica.fabric.OptionalMixins"
        or not meta.get("required")
        or meta.get("injectors", {}).get("defaultRequire") != 1
    ):
        raise ValueError(f"{t.game}: missing terrain compatibility filter or strict injection checks")


def pack(t, extra):
    import io

    if t.official:
        official_at(t)
    v = t.game
    ver = json.loads(read(t.resources / "fabric.mod.json"))["version"]
    target = t.work / f"betterlitematica-forge-{v}-{ver}.jar"
    minimum = "47.2.0" if t.major == 47 else pins[v]
    toml = read(port / "src/main/resources/META-INF/mods.toml").replace("$" + "{version}", ver)
    toml = (
        toml.replace("[47,48)", f"[{t.major},{t.major + 1})")
        .replace("[47.2.0,48)", f"[{minimum},{t.major + 1})")
        .replace("[1.20.1]", f"[{v}]")
    )
    place = "betterlitematica.placement.mixins.json"
    mixins = ["betterlitematica.mixins.json"]
    if (t.resources / place).exists():
        mixins.append(place)
    attrs = ["Manifest-Version: 1.0", "Implementation-Version: " + ver, "MixinConfigs: " + ",".join(mixins)]
    manifest = (
        "".join("\r\n ".join(a[i : i + 68] for i in range(0, len(a), 68)) + "\r\n" for a in attrs) + "\r\n"
    )
    with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as out:

        def write(name, data):
            if name in out.NameToInfo:
                raise ValueError("Duplicate entry " + name)
            if name.startswith("dev/") and name.endswith(".class"):
                if b"net/fabricmc/" in data or b"net.fabricmc." in data:
                    raise ValueError("Unexpected Fabric API dependency " + name)
                if int.from_bytes(data[6:8], "big") > t.java + 44:
                    raise ValueError("Unsupported bytecode " + name)
            info = zipfile.ZipInfo(name)
            info.compress_type = zipfile.ZIP_DEFLATED
            out.writestr(info, data)

        write("META-INF/MANIFEST.MF", manifest)
        write("META-INF/mods.toml", toml)
        write("META-INF/accesstransformer.cfg", t.at.read_bytes())
        mix = json.loads(read(t.work / mixins[0]))
        if t.major == 50:
            # This Forge line runs Java 21 but still bundles Mixin 0.8.5.
            mix["compatibilityLevel"] = "JAVA_17"
        elif t.java > 21:
            mix["compatibilityLevel"] = "JAVA_21"
        write(mixins[0], json.dumps(mix, indent=2))
        if len(mixins) > 1:
            placement = json.loads(read(t.resources / place))
            placement["minVersion"] = "0.8.5"
            placement["compatibilityLevel"] = mix["compatibilityLevel"]
            write(place, json.dumps(placement, indent=2))
        # Forge reads the same metadata as a resource pack and a data pack.
        # Its hidden client pack supplies the client format. Use the loader's
        # own format declarations, including the older split Forge keys.
        with zipfile.ZipFile(t.work / "universal.jar") as forge:
            spec = json.loads(forge.read("pack.mcmeta"))["pack"]
        pack = {"description": "BetterLitematica"}
        if "min_format" in spec:
            pack.update(min_format=spec["min_format"], max_format=spec["max_format"])
        else:
            pack["pack_format"] = spec["pack_format"]
            for key in ("forge:resource_pack_format", "forge:data_pack_format", "forge:server_data_pack_format"):
                if key in spec:
                    pack[key] = spec[key]
        write("pack.mcmeta", json.dumps({"pack": pack}))
        for p in sorted((t.resources / "assets").rglob("*")):
            if p.is_file():
                write(p.relative_to(t.resources).as_posix(), p.read_bytes())
        for module in ("core", "blueprint-io", "runtime"):
            classes = t.build.parent / module / "classes/java/main"
            for p in sorted(classes.rglob("*.class")):
                if p.name == "SchematicReadLimits.class":
                    continue
                write(p.relative_to(classes).as_posix(), p.read_bytes())
        if t.official:
            classes = t.work / "classes"
            for p in sorted(classes.rglob("*.class")):
                write(p.relative_to(classes).as_posix(), p.read_bytes())
        else:
            with zipfile.ZipFile(t.work / "srg.jar") as z:
                for n in sorted(z.namelist()):
                    if n.endswith(".class"):
                        write(n, z.read(n))
        nested = []
        if games[v].get("bundledJoml"):
            joml = next(p for p in t.gamecp if p.name == "joml-1.10.5.jar")
            nested.append(("org.joml", "joml", "1.10.5", joml))
        nested.append(("io.github.llamalad7", "mixinextras-forge", "0.5.0", extra))
        entries = []
        for group, name, version, jar in nested:
            if t.major <= 42:
                # Pre-JarJar loaders require the library on the mod class path.
                with zipfile.ZipFile(jar) as source:
                    if name == "mixinextras-forge":
                        write("LICENSE_MixinExtras", source.read("LICENSE_MixinExtras"))
                        inner = io.BytesIO(source.read("META-INF/jars/MixinExtras-0.5.0.jar"))
                        with zipfile.ZipFile(inner) as z:
                            for n in z.namelist():
                                if n.startswith("com/llamalad7/") and n.endswith(".class"):
                                    write(n, z.read(n))
                    else:
                        write("LICENSE_JOML", source.read("META-INF/LICENSE"))
                        for n in source.namelist():
                            if n.startswith("org/joml/") and n.endswith(".class"):
                                write(n, source.read(n))
            else:
                path = f"META-INF/jarjar/{name}-{version}.jar"
                write(path, jar.read_bytes())
                entries.append(
                    dict(
                        identifier=dict(group=group, artifact=name),
                        version=dict(range=f"[{version},)", artifactVersion=version),
                        path=path,
                        isObfuscated=False,
                    )
                )
        if entries:
            write("META-INF/jarjar/metadata.json", json.dumps(dict(jars=entries)))
    with zipfile.ZipFile(target) as z:
        if z.testzip() or len(z.namelist()) < 450:
            raise ValueError("Bad archive " + str(target))
        for config in mixins:
            meta = json.loads(z.read(config))
            if config == mixins[0]:
                check_terrain(t, meta)
            for n in meta.get("mixins", []) + meta.get("client", []):
                z.getinfo((meta["package"] + "." + n).replace(".", "/") + ".class")
    return target


def verify(t, jar):
    args = [
        "-Xmx768m",
        "-cp",
        cp(t.tools),
        "ForgeChecks",
        jar,
        "--matrix",
        t.java,
        gradle / "fabric-loom" / t.game / "minecraft-client.jar",
        "-" if t.official else t.map,
        t.work / "universal.jar",
        *[p for p in t.libs if p.suffix == ".jar"],
    ]
    java(t.work, args, "verify")


def build_all(base, extra=None, *, versions=None):
    """Use a single, disposable dependency tree. No local game installation is modified."""
    import adapters

    selected = tuple(pins if versions is None else dict.fromkeys(versions))
    if not selected or not set(selected).issubset(pins):
        raise ValueError(f"Unknown or empty Forge selection: {selected}")
    if not extra:
        location = "io/github/llamalad7/mixinextras-forge/0.5.0/mixinextras-forge-0.5.0.jar"
        extra = next(
            (cache / "io.github.llamalad7/mixinextras-forge/0.5.0").glob("*/mixinextras-forge-0.5.0.jar"),
            None,
        )
        if not extra:
            extra = download(
                "https://repo.maven.apache.org/maven2/" + location, base / "libs" / Path(location).name
            )
    if (
        hashlib.sha256(extra.read_bytes()).hexdigest()
        != "12eed47509e3733a59135a52edd8a90807332248d292b7f1668afd42407ca01d"
    ):
        raise ValueError("Unexpected MixinExtras version")
    classpath = tools(base)
    with concurrent.futures.ThreadPoolExecutor(4) as pool:
        all_files = {}
        for entries in pool.map(lambda v: install_files(base, v), selected):
            all_files.update(entries)

        def fetch(item):
            file, (url, sha) = item
            return download(url, file, sha)

        list(pool.map(fetch, all_files.items()))

    def build(v):
        t = Target(base, v, classpath)
        t.prepare()
        adapters.generate(t)
        t.compile(extra)
        if not t.official:
            t.remap(False)
        jar = pack(t, extra)
        verify(t, jar)
        print(v, read(t.work / "verify.log").strip(), flush=True)
        return v, jar

    with concurrent.futures.ThreadPoolExecutor(2) as pool:
        return dict(pool.map(build, selected))
