"""Join the game's official class names to Forge runtime members. No tables are distributed."""

import re
import zipfile


def merge(mojmap, mcp, destination):
    lines = mojmap.read_text(encoding="utf8").splitlines()
    classes = {}
    for line in lines:
        if line.endswith(":") and " -> " in line and not line.startswith((" ", "#")):
            name, raw = line[:-1].split(" -> ")
            classes[name.replace(".", "/")] = raw.replace(".", "/")
    names = {raw: name for name, raw in classes.items()}
    if mcp:
        with zipfile.ZipFile(mcp) as archive:
            tsrg = archive.read("config/joined.tsrg").decode("utf8").splitlines()
        with destination.open("w", encoding="utf8") as out:
            for line in tsrg:
                if line.startswith(("tsrg2", "\t\t")) or not line.strip():
                    continue
                parts = line.split()
                if not line.startswith("\t"):
                    print(parts[0], names.get(parts[0], parts[1]), file=out)
                elif len(parts) >= 3:
                    print("\t" + " ".join(parts[: 3 if parts[1].startswith("(") else 2]), file=out)
        return

    primitives = dict(zip("void boolean byte char short int long float double".split(), "VZBCSIJFD"))

    def descriptor(t):
        arrays = t.count("[]")
        t = t.replace("[]", "").replace(".", "/")
        return "[" * arrays + primitives.get(t, "L" + classes.get(t, t) + ";")

    with destination.open("w", encoding="utf8") as out:
        for line in lines:
            if " -> " not in line or line.startswith("#"):
                continue
            if not line.startswith(" "):
                raw = line[:-1].split(" -> ")[1].replace(".", "/")
                print(raw, names[raw], file=out)
                continue
            value, obf = line.strip().split(" -> ")
            typ, name = re.sub(r"^\d+:\d+:", "", value).split(" ", 1)
            if "(" in name:
                method, args = name.split("(", 1)
                params = args.split(")")[0]
                desc = "(" + "".join(descriptor(p) for p in params.split(",") if p) + ")" + descriptor(typ)
                print("\t" + obf, desc, method, file=out)
            else:
                print("\t" + obf, name, file=out)
