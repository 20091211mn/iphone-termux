#!/usr/bin/env python3
"""Turn a termux-app checkout into the "Termux 2" project (run in CI).

Keeps Termux's two terminal libraries, replaces its app with android/lite, and
downloads proot (Termux packages) and the Alpine minirootfs, checking both
against the published SHA-256 sums.

Usage: prepare.py <termux-app directory> <work directory>
"""
import glob
import hashlib
import importlib.util
import os
import re
import shutil
import subprocess
import sys
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
TERMUX = "https://packages.termux.dev/apt/termux-main/"
ALPINE = "https://dl-cdn.alpinelinux.org/alpine/latest-stable/releases/"
ABIS = {"arm64": ("aarch64", "aarch64"), "arm32": ("arm", "armv7")}  # flavor: termux, alpine


def fetch(url, sha256=None):
    request = urllib.request.Request(url, headers={"User-Agent": "termux2-build"})
    with urllib.request.urlopen(request, timeout=120) as response:
        data = response.read()
    if sha256 and hashlib.sha256(data).hexdigest() != sha256:
        sys.exit("checksum mismatch: " + url)
    return data


def write(path, data, mode="wb"):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, mode) as f:
        f.write(data)


def proot(arch, work, out):
    index = fetch(TERMUX + "dists/stable/main/binary-%s/Packages" % arch).decode()
    packages = {}
    for block in index.split("\n\n"):
        fields = dict(re.findall(r"^([A-Za-z0-9-]+): (.*)$", block, re.M))
        if "Package" in fields:
            packages[fields["Package"]] = fields
    wanted, seen = ["proot"], set()
    root = os.path.join(work, "deb-" + arch)
    while wanted:
        name = wanted.pop()
        if name in seen:
            continue
        seen.add(name)
        info = packages[name]
        deb = os.path.join(work, "%s-%s.deb" % (name, arch))
        write(deb, fetch(TERMUX + info["Filename"], info["SHA256"]))
        subprocess.run(["dpkg-deb", "-x", deb, root], check=True)
        for dependency in info.get("Depends", "").split(","):
            dependency = dependency.split("|")[0].split("(")[0].strip()
            if dependency:
                wanted.append(dependency)
    usr = os.path.join(root, "data/data/com.termux/files/usr")
    os.makedirs(out, exist_ok=True)
    shutil.copy(os.path.join(usr, "bin/proot"), os.path.join(out, "proot"))
    shutil.copy(os.path.join(usr, "libexec/proot/loader"), os.path.join(out, "loader"))
    for library in glob.glob(os.path.join(usr, "lib/*.so*")):
        shutil.copy(library, os.path.join(out, os.path.basename(library)))  # follows links
    print(arch, "proot files:", sorted(os.listdir(out)), "from", sorted(seen))


def rootfs(arch, work):
    listing = fetch(ALPINE + arch + "/latest-releases.yaml").decode()
    for block in re.split(r"^-", listing, flags=re.M):
        name = re.search(r"file: (alpine-minirootfs-\S+\.tar\.gz)", block)
        digest = re.search(r"sha256: ([0-9a-f]{64})", block)
        if name and digest:
            path = os.path.join(work, name.group(1))
            write(path, fetch(ALPINE + arch + "/" + name.group(1), digest.group(1)))
            return path
    sys.exit("no minirootfs listed for " + arch)


def customizer():
    """The same customisation as the iPhone build, with Android wording."""
    spec = importlib.util.spec_from_file_location("customize", os.path.join(REPO, "scripts/customize-rootfs.py"))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)

    def swap(text, old, new):
        if old not in text:
            sys.exit("text not found in customize-rootfs.py: " + old)
        return text.replace(old, new)

    module.MOTD_EN = swap(module.MOTD_EN, "iPhone Settings > Termux", "the ☰ key")
    module.MOTD_AR = swap(module.MOTD_AR, "إعدادات الآيفون ← Termux", "زر ☰")
    module.STORAGE = """#!/bin/sh
# First allow access from the app's menu (the \u2630 key).
mkdir -p "$HOME/storage" && ln -sfn /sdcard "$HOME/storage/shared"
if [ "$TERMUX_LANG" = ar ]; then
    echo "تم. ملفات الهاتف في ~/storage/shared (اسمح بالوصول من زر \u2630 أولاً)."
else
    echo "Done. Phone files are at ~/storage/shared (allow access with the \u2630 key first)."
fi
"""
    return module


def main(termux, work):
    os.makedirs(work, exist_ok=True)
    lite = os.path.join(termux, "lite")
    shutil.copytree(os.path.join(HERE, "src"), os.path.join(lite, "src"))
    shutil.copy(os.path.join(HERE, "build.gradle"), lite)
    shutil.copy(os.path.join(termux, "app/testkey_untrusted.jks"), lite)

    # Same icon as the iPhone app.
    res = os.path.join(termux, "app/src/main/res")
    for path in glob.glob(res + "/*/ic_launcher*") + glob.glob(res + "/*/ic_foreground*"):
        target = os.path.join(lite, "src/main/res", os.path.relpath(path, res))
        os.makedirs(os.path.dirname(target), exist_ok=True)
        shutil.copy(path, target)

    # The in-app updater of the other Android build, pointed at "lite-N" releases.
    with open(os.path.join(REPO, "android/app/java/AppUpdater.java"), encoding="utf-8") as f:
        updater = f.read()
    for old, new in (("package com.termux.app;", "package io.github.termuxtwo;"),
                     ("import com.termux.BuildConfig;\n\n", ""),
                     ('TAG_PREFIX = "android-"', 'TAG_PREFIX = "lite-"'),
                     ('"Termux " + build', '"Termux 2 (" + build + ")"')):
        if old not in updater:
            sys.exit("text not found in AppUpdater.java: " + old)
        updater = updater.replace(old, new)
    write(os.path.join(lite, "src/main/java/io/github/termuxtwo/AppUpdater.java"), updater, "w")

    module = customizer()
    for flavor, (termux_arch, alpine_arch) in ABIS.items():
        assets = os.path.join(lite, "src", flavor, "assets")
        proot(termux_arch, work, os.path.join(assets, "proot"))
        archive = rootfs(alpine_arch, work)
        module.main(archive)
        # ".bin": the build tools would otherwise unpack a ".gz" asset.
        shutil.copy(archive, os.path.join(assets, "rootfs.bin"))

    write(os.path.join(termux, "settings.gradle"),
          "include ':lite', ':terminal-emulator', ':terminal-view'\n", "w")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
