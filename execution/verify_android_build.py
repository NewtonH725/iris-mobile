#!/usr/bin/env python3
"""
Deterministic build, lint, and unit-test verification script for Iris Mobile (DOE Level 3).

Runs in strict fail-fast order:
  1. KMP isolation check (no android.*/androidx.* imports in core-photo/src/main)
  2. ./gradlew :core-photo:test
  3. ./gradlew :app:testDebugUnitTest
  4. ./gradlew :app:lintDebug
  5. ./gradlew :app:assembleDebug
"""

from __future__ import annotations

import os
import re
import subprocess
import sys
from pathlib import Path


REPO_ROOT = Path(__file__).resolve().parent.parent
CORE_MAIN_DIR = REPO_ROOT / "core-photo" / "src" / "main"
MANIFEST_PATH = REPO_ROOT / "app" / "src" / "main" / "AndroidManifest.xml"

FORBIDDEN_IMPORT_RE = re.compile(r"^\s*import\s+(?:android|androidx)\.", re.MULTILINE)
FORBIDDEN_PERMISSIONS = ("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION")


def check_kmp_isolation() -> None:
    """Ensure :core-photo remains 100% pure Kotlin without Android/AndroidX imports."""
    print("\n==> [1/5] Checking :core-photo KMP isolation (zero android.*/androidx.* imports)...")
    violations: list[str] = []
    for kt_file in sorted(CORE_MAIN_DIR.rglob("*.kt")):
        text = kt_file.read_text(encoding="utf-8")
        if FORBIDDEN_IMPORT_RE.search(text):
            violations.append(str(kt_file.relative_to(REPO_ROOT)))
    if violations:
        print(f"ERROR: Forbidden Android imports found in :core-photo: {violations}", file=sys.stderr)
        sys.exit(1)
    print("OK: :core-photo has zero android.*/androidx.* imports.")


def check_manifest_permissions() -> None:
    """Ensure AndroidManifest.xml never requests location permissions."""
    if not MANIFEST_PATH.exists():
        print(f"ERROR: Missing manifest at {MANIFEST_PATH}", file=sys.stderr)
        sys.exit(1)
    manifest_text = MANIFEST_PATH.read_text(encoding="utf-8")
    for perm in FORBIDDEN_PERMISSIONS:
        if perm in manifest_text:
            print(f"ERROR: Forbidden permission '{perm}' found in AndroidManifest.xml", file=sys.stderr)
            sys.exit(1)


def run_gradle_step(step_label: str, task: str) -> None:
    """Execute a single Gradle task via ./gradlew with fail-fast error propagation."""
    print(f"\n==> {step_label}: ./gradlew {task}")
    gradlew = REPO_ROOT / ("gradlew.bat" if os.name == "nt" else "gradlew")
    if not gradlew.exists():
        print(f"ERROR: Gradle wrapper not found at {gradlew}", file=sys.stderr)
        sys.exit(1)

    cmd = [str(gradlew), task, "--no-daemon"]
    proc = subprocess.run(cmd, cwd=str(REPO_ROOT))
    if proc.returncode != 0:
        print(f"\nFAILED: {task} exited with code {proc.returncode}", file=sys.stderr)
        sys.exit(proc.returncode)
    print(f"OK: {task}")


def main() -> int:
    check_manifest_permissions()
    check_kmp_isolation()

    steps = [
        ("[2/5] Core Photo JVM Unit Tests", ":core-photo:test"),
        ("[3/5] App Debug Unit Tests", ":app:testDebugUnitTest"),
        ("[4/5] Android Lint Debug", ":app:lintDebug"),
        ("[5/5] Assemble Debug APK", ":app:assembleDebug"),
    ]
    for label, task in steps:
        run_gradle_step(label, task)

    print("\nALL CHECKS PASSED (100% GREEN).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
