#!/usr/bin/env python3
"""Build the CleanFrame Fire TV app without Gradle or Android Studio.

Needs a JDK (javac, keytool) and the Android SDK with build-tools and one platform.
Set JAVA_HOME and ANDROID_HOME, or leave them unset to use the defaults below.

    python firetv/build.py            # build dist/CleanFrame-firetv.apk
    python firetv/build.py --install  # build, then adb install to CLEANFRAME_TV (ip:port)

The signing key is created once in .local/firetv/ (ignored by Git). Keep it: Android only
lets an app update over an install signed with the same key.
"""
import argparse
import os
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parent
BUILD = REPO / ".local" / "firetv" / "build"
KEYDIR = REPO / ".local" / "firetv"
OUT = REPO / "dist" / "CleanFrame-firetv.apk"
IS_WIN = os.name == "nt"


def sdk_paths():
    home = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or Path.home() / "Android" / "Sdk")
    java_home = os.environ.get("JAVA_HOME")
    platforms = sorted((home / "platforms").glob("android-*"), key=lambda p: int(p.name.split("-")[1]) if p.name.split("-")[1].isdigit() else 0)
    tools = sorted((home / "build-tools").glob("*"))
    if not platforms or not tools:
        sys.exit(f"Android SDK platform or build-tools missing under {home}")
    jbin = Path(java_home) / "bin" if java_home else None
    return home, platforms[-1] / "android.jar", tools[-1], jbin


def exe(folder, name):
    if folder is None:
        return name
    for suffix in ([".exe", ".bat", ""] if IS_WIN else [""]):
        p = folder / (name + suffix)
        if p.exists():
            return str(p)
    return name


def run(*args):
    print("+", " ".join(str(a) for a in args[:3]), "...")
    subprocess.run([str(a) for a in args], check=True)


def stage_assets(dst):
    if dst.exists():
        shutil.rmtree(dst)
    (dst / "wallpapers").mkdir(parents=True)
    (dst / "materials").mkdir(parents=True)
    (dst / "fonts").mkdir(parents=True)
    src = REPO / "app" / "assets"
    for jpg in (src / "wallpapers").glob("*.jpg"):
        if not jpg.stem.endswith(("-thumb", "-panel")):
            shutil.copy2(jpg, dst / "wallpapers" / jpg.name)
    for jpg in (src / "materials").glob("*-study-soft.jpg"):
        shutil.copy2(jpg, dst / "materials" / jpg.name)
    shutil.copy2(src / "fonts" / "geist" / "Geist-Variable.ttf", dst / "fonts" / "Geist-Variable.ttf")
    shutil.copy2(src / "fonts" / "geist" / "OFL.txt", dst / "fonts" / "Geist-OFL.txt")


def ensure_key(keytool):
    KEYDIR.mkdir(parents=True, exist_ok=True)
    ks = KEYDIR / "cleanframe-firetv.keystore"
    if not ks.exists():
        run(keytool, "-genkeypair", "-keystore", ks, "-alias", "cleanframe", "-keyalg", "RSA", "-keysize", "2048",
            "-validity", "10000", "-storepass", "cleanframe", "-keypass", "cleanframe",
            "-dname", "CN=CleanFrame Fire TV (personal build)")
    return ks


def build():
    home, android_jar, tools, jbin = sdk_paths()
    aapt2, d8 = exe(tools, "aapt2"), exe(tools, "d8")
    zipalign, apksigner = exe(tools, "zipalign"), exe(tools, "apksigner")
    javac, keytool = exe(jbin, "javac"), exe(jbin, "keytool")

    if BUILD.exists():
        shutil.rmtree(BUILD)
    for d in ("res", "gen", "classes", "dex", "assets"):
        (BUILD / d).mkdir(parents=True)
    stage_assets(BUILD / "assets")

    run(aapt2, "compile", "--dir", HERE / "res", "-o", BUILD / "res" / "res.zip")
    base = BUILD / "base.apk"
    run(aapt2, "link", "-o", base, "-I", android_jar, "--manifest", HERE / "AndroidManifest.xml",
        "--java", BUILD / "gen", "-A", BUILD / "assets", "--min-sdk-version", "28", "--target-sdk-version", "34",
        "-0", "jpg", "-0", "ttf", BUILD / "res" / "res.zip")

    sources = [str(p) for p in (HERE / "src").rglob("*.java")] + [str(p) for p in (BUILD / "gen").rglob("*.java")]
    run(javac, "-nowarn", "-Xlint:-options", "-source", "8", "-target", "8", "-encoding", "UTF-8",
        "-bootclasspath", android_jar, "-d", BUILD / "classes", *sources)

    # One jar keeps the d8 command short (Windows limits command lines through .bat files).
    classes_jar = BUILD / "classes.jar"
    with zipfile.ZipFile(classes_jar, "w", zipfile.ZIP_STORED) as z:
        for p in (BUILD / "classes").rglob("*.class"):
            z.write(p, p.relative_to(BUILD / "classes").as_posix())
    run(d8, "--release", "--min-api", "28", "--lib", android_jar, "--output", BUILD / "dex", classes_jar)

    unsigned = BUILD / "unsigned.apk"
    shutil.copy2(base, unsigned)
    with zipfile.ZipFile(unsigned, "a", zipfile.ZIP_DEFLATED) as z:
        z.write(BUILD / "dex" / "classes.dex", "classes.dex")
    aligned = BUILD / "aligned.apk"
    run(zipalign, "-f", "-p", "4", unsigned, aligned)

    ks = ensure_key(keytool)
    OUT.parent.mkdir(parents=True, exist_ok=True)
    run(apksigner, "sign", "--ks", ks, "--ks-pass", "pass:cleanframe", "--ks-key-alias", "cleanframe",
        "--out", OUT, aligned)
    print(f"Built {OUT} ({OUT.stat().st_size // 1024} KB)")
    return home


def install(home):
    target = os.environ.get("CLEANFRAME_TV")
    if not target:
        sys.exit("Set CLEANFRAME_TV to the TV's ip:port (for example 192.168.1.20:5555).")
    adb = exe(home / "platform-tools", "adb")
    run(adb, "connect", target)
    run(adb, "-s", target, "install", "-r", OUT)


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--install", action="store_true", help="adb install to CLEANFRAME_TV after building")
    a = ap.parse_args()
    sdk_home = build()
    if a.install:
        install(sdk_home)
