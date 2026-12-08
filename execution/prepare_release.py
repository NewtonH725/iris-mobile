#!/usr/bin/env python3
"""
Deterministic release preparation script for Iris Mobile (DOE Level 3).

Checks:
  1. Clean git working tree (no uncommitted changes)
  2. Full verification via execution/verify_android_build.py
  3. Reads versionName from app/build.gradle.kts
  4. Creates annotated git tag v<versionName> and pushes to origin (with --follow-tags)
  5. Optional --local-release: builds :app:assembleRelease, writes .tmp/iris-mobile-<version>-release.apk
     + .tmp/iris-mobile-<version>-release.apk.sha256, and creates a GitHub Release via `gh release create`.
"""

from __future__ import annotations

import argparse
import hashlib
import re
import shutil
import subprocess
import sys
from pathlib import Path


REPO_ROOT = Path(__file__).resolve().parent.parent
APP_GRADLE = REPO_ROOT / "app" / "build.gradle.kts"
TMP_DIR = REPO_ROOT / ".tmp"


def apk_asset_name(version: str) -> str:
    clean = version.strip().lstrip("vV")
    return f"iris-mobile-{clean}-release.apk"


def checksum_asset_name(version: str) -> str:
    return f"{apk_asset_name(version)}.sha256"


def run(cmd: list[str], cwd: Path = REPO_ROOT) -> str:
    print(f"$ {' '.join(cmd)}")
    proc = subprocess.run(cmd, cwd=str(cwd), text=True, capture_output=False)
    if proc.returncode != 0:
        sys.exit(proc.returncode)
    return ""


def read_version_name() -> str:
    text = APP_GRADLE.read_text(encoding="utf-8")
    match = re.search(r'versionName\s*=\s*"([^"]+)"', text)
    if not match:
        print(f"ERROR: Could not find versionName in {APP_GRADLE}", file=sys.stderr)
        sys.exit(1)
    return match.group(1).strip()


def ensure_clean_git() -> None:
    proc = subprocess.run(
        ["git", "status", "--porcelain"],
        cwd=str(REPO_ROOT),
        text=True,
        capture_output=True,
        check=True,
    )
    if proc.stdout.strip():
        print("ERROR: Working tree is not clean. Commit or stash changes before releasing:", file=sys.stderr)
        print(proc.stdout, file=sys.stderr)
        sys.exit(1)


def tag_exists(tag: str) -> bool:
    proc = subprocess.run(
        ["git", "tag", "--list", tag],
        cwd=str(REPO_ROOT),
        text=True,
        capture_output=True,
        check=True,
    )
    return bool(proc.stdout.strip())


def main() -> int:
    parser = argparse.ArgumentParser(description="Prepare and tag an Iris Mobile release.")
    parser.add_argument(
        "--local-release",
        action="store_true",
        help="Also assemble release APK locally and publish via `gh release create`.",
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Verify build and version without creating or pushing git tags.",
    )
    args = parser.parse_args()

    ensure_clean_git()
    version = read_version_name()
    tag = f"v{version}"
    print(f"==> Preparing release {tag}")

    run([sys.executable, str(REPO_ROOT / "execution" / "verify_android_build.py")])

    if args.dry_run:
        print(f"DRY RUN complete for {tag}. No tag or release created.")
        return 0

    if not tag_exists(tag):
        run(["git", "tag", "-a", tag, "-m", f"Release {tag}"])
    else:
        print(f"Tag {tag} already exists locally.")

    run(["git", "push", "origin", "main", "--follow-tags"])

    if args.local_release:
        run([str(REPO_ROOT / "gradlew"), ":app:assembleRelease", "--no-daemon"])
        release_dir = REPO_ROOT / "app" / "build" / "outputs" / "apk" / "release"
        apks = sorted(release_dir.glob("*.apk"))
        if not apks:
            print(f"ERROR: No release APK found in {release_dir}", file=sys.stderr)
            return 1

        TMP_DIR.mkdir(parents=True, exist_ok=True)
        apk_name = apk_asset_name(version)
        checksum_name = checksum_asset_name(version)
        out_apk = TMP_DIR / apk_name
        shutil.copy2(apks[0], out_apk)

        sha256 = hashlib.sha256(out_apk.read_bytes()).hexdigest()
        out_sha = TMP_DIR / checksum_name
        out_sha.write_text(f"{sha256}  {apk_name}\n", encoding="utf-8")
        print(f"Prepared {out_apk} (sha256={sha256})")

        run([
            "gh", "release", "create", tag,
            str(out_apk), str(out_sha),
            "--title", f"Iris Mobile {tag}",
            "--generate-notes",
        ])

    print(f"Release {tag} ready.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
