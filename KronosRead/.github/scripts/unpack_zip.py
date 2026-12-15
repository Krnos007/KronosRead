#!/usr/bin/env python3
"""Safely unpack root-level KronosRead source ZIPs into the repository."""
from pathlib import Path, PurePosixPath
import stat
import zipfile

ROOT = Path.cwd().resolve()
archives = sorted(p for p in ROOT.glob("*.zip") if p.is_file())
if not archives:
    print("No source ZIP found; nothing to do.")
    raise SystemExit(0)


def safe_parts(name: str):
    # ZIP paths must be relative POSIX paths; reject traversal and Windows paths.
    p = PurePosixPath(name)
    if p.is_absolute() or ".." in p.parts or not p.parts:
        raise ValueError(f"Unsafe archive path: {name!r}")
    if any("\\" in part or ":" in part for part in p.parts):
        raise ValueError(f"Unsafe archive path: {name!r}")
    if p.parts[0] == ".git":
        raise ValueError("Archives may not write into .git")
    return p.parts

for archive in archives:
    print(f"Processing {archive.name}")
    with zipfile.ZipFile(archive) as zf:
        entries = []
        roots = set()
        for info in zf.infolist():
            if info.is_dir():
                continue
            parts = safe_parts(info.filename)
            mode = (info.external_attr >> 16) & 0xFFFF
            if stat.S_ISLNK(mode):
                raise ValueError(f"Symbolic links are not allowed: {info.filename}")
            entries.append((info, parts))
            roots.add(parts[0])

        # Our generated ZIP contains one wrapper directory named KronosRead/.
        # Strip a single common wrapper so files land at the repository root.
        strip_wrapper = len(roots) == 1 and all(len(parts) > 1 for _, parts in entries)
        if strip_wrapper:
            wrapper = next(iter(roots))
            print(f"Removing archive wrapper directory: {wrapper}/")

        for info, parts in entries:
            relative = parts[1:] if strip_wrapper else parts
            if not relative:
                continue
            destination = (ROOT.joinpath(*relative)).resolve()
            if ROOT not in destination.parents:
                raise ValueError(f"Archive path escapes repository: {info.filename}")
            destination.parent.mkdir(parents=True, exist_ok=True)
            with zf.open(info, "r") as source, destination.open("wb") as target:
                target.write(source.read())
            print(f"Updated: {destination.relative_to(ROOT)}")

    archive.unlink()
    print(f"Deleted processed ZIP: {archive.name}")
