#!/usr/bin/env python3
"""
Lists, marks and unmarks AI-generated art, all of which is to be replaced before full release (docs/AI-ART.md).

    python3 tools/ai_art.py                   # list the marked textures
    python3 tools/ai_art.py --mark FILE...    # mark textures an AI drew
    python3 tools/ai_art.py --unmark FILE...  # clear the mark from art that replaced one

The mark is a PNG text chunk (`Comment`), which the game ignores. A new file saved over a marked one normally has no
mark; an editor that keeps a file's comments keeps it, hence --unmark. gen_assets.py marks what it draws and never
overwrites a texture that has lost its mark.
"""
import os
import struct
import sys
import zlib

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
RESOURCES = os.path.join(ROOT, "src", "main", "resources")
SIGNATURE = b"\x89PNG\r\n\x1a\n"
MARK = b"Comment\x00AI-generated art: replace before full release"


def chunk(kind, data):
    return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF)


MARK_CHUNK = chunk(b"tEXt", MARK)


def read(path):
    with open(path, "rb") as f:
        data = f.read()
    if not data.startswith(SIGNATURE):
        raise SystemExit(f"{path}: not a PNG")
    return data


def is_marked(path):
    return MARK_CHUNK in read(path)


def with_mark(data):
    """PNG bytes with the mark right after the header chunk."""
    end = len(SIGNATURE) + 25
    return data if MARK_CHUNK in data else data[:end] + MARK_CHUNK + data[end:]


def marked():
    """Every marked texture, relative to the repo root."""
    found = [os.path.join(d, f) for d, _, files in os.walk(RESOURCES) for f in files if f.endswith(".png")]
    return sorted(os.path.relpath(p, ROOT).replace(os.sep, "/") for p in found if is_marked(p))


def main(args):
    if not args:
        print("\n".join(marked()))
    elif args[0] in ("--mark", "--unmark") and args[1:]:
        for path in args[1:]:
            data = read(path)
            with open(path, "wb") as f:
                f.write(with_mark(data) if args[0] == "--mark" else data.replace(MARK_CHUNK, b""))
        print("Now update the table in docs/AI-ART.md to match (AiArtTest compares them).")
    else:
        raise SystemExit(__doc__)


if __name__ == "__main__":
    main(sys.argv[1:])
