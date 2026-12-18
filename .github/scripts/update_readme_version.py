#!/usr/bin/env python3
"""
Automatically update the version number badge in README.md.
Can be invoked manually, from git hooks (pre-commit, post-commit), or from CI pipelines.
"""
import os
import re
import subprocess
import sys
from pathlib import Path


def get_repo_root() -> Path:
    try:
        res = subprocess.run(
            ["git", "rev-parse", "--show-toplevel"],
            capture_output=True,
            text=True,
            check=True,
        )
        return Path(res.stdout.strip())
    except Exception:
        # Fallback to relative script location
        return Path(__file__).resolve().parents[2]


def get_latest_commit_message(repo_root: Path) -> str:
    try:
        res = subprocess.run(
            ["git", "log", "-1", "--pretty=%B"],
            cwd=repo_root,
            capture_output=True,
            text=True,
            check=True,
        )
        return res.stdout.strip()
    except Exception:
        return ""


def extract_version_from_message(msg: str):
    """
    Matches versions like 'v0.10.0', 'v 0.9.1', 'version 1.0.0', 'release v0.10.0', etc.
    """
    if not msg:
        return None
    match = re.search(r'(?:^|\b)(?:v|version)[\s:-]*([0-9]+\.[0-9]+(?:\.[0-9]+)*)', msg, re.IGNORECASE)
    if match:
        return match.group(1)
    return None


def get_changelog_version(changelog_path: Path):
    if not changelog_path.exists():
        return None
    content = changelog_path.read_text(encoding="utf-8")
    match = re.search(r'^##\s*\[([0-9]+(?:\.[0-9]+)*)\]', content, re.MULTILINE)
    if match:
        return match.group(1)
    return None


def get_tag_version():
    github_ref = os.environ.get("GITHUB_REF", "")
    if github_ref.startswith("refs/tags/v"):
        return github_ref.replace("refs/tags/v", "")
    try:
        tag = subprocess.check_output(
            ["git", "describe", "--tags", "--exact-match"],
            stderr=subprocess.DEVNULL,
            text=True,
        ).strip()
        if tag.startswith("v"):
            return tag.lstrip("v")
    except Exception:
        pass
    return None


def resolve_version(mode: str, explicit_version: str | None, repo_root: Path) -> str | None:
    if explicit_version:
        return explicit_version.lstrip("v").strip()

    changelog_path = repo_root / "CHANGELOG.md"

    if mode == "pre-commit":
        # In pre-commit, the commit message doesn't exist yet, so check CHANGELOG.md
        return get_changelog_version(changelog_path)

    if mode == "post-commit":
        # In post-commit, check the latest commit message first
        msg = get_latest_commit_message(repo_root)
        version = extract_version_from_message(msg)
        if version:
            return version
        return get_changelog_version(changelog_path)

    # General / CI resolution:
    # 1. Tag
    tag_ver = get_tag_version()
    if tag_ver:
        return tag_ver

    # 2. Commit message
    msg = get_latest_commit_message(repo_root)
    commit_ver = extract_version_from_message(msg)
    if commit_ver:
        return commit_ver

    # 3. CHANGELOG.md
    changelog_ver = get_changelog_version(changelog_path)
    if changelog_ver:
        return changelog_ver

    return None


def update_readme(repo_root: Path, version: str) -> bool:
    readme_path = repo_root / "README.md"
    if not readme_path.exists():
        return False

    content = readme_path.read_text(encoding="utf-8")

    # Replace badge URL: https://img.shields.io/badge/release-<old_version>-blue.svg
    new_content = re.sub(
        r'https://img\.shields\.io/badge/release-[^)]+-blue\.svg',
        f'https://img.shields.io/badge/release-{version}-blue.svg',
        content,
    )

    # Replace alt text: ![release: <old_version>]
    new_content = re.sub(
        r'(!\[release:)[^\]]+(\])',
        rf'\g<1> {version}\g<2>',
        new_content,
    )

    if new_content != content:
        readme_path.write_text(new_content, encoding="utf-8")
        return True
    return False


def main():
    repo_root = get_repo_root()
    mode = "default"
    explicit_version = None

    for arg in sys.argv[1:]:
        if arg.startswith("--mode="):
            mode = arg.split("=", 1)[1]
        elif arg in ("pre-commit", "post-commit", "ci", "check"):
            mode = arg
        elif not arg.startswith("-"):
            explicit_version = arg

    version = resolve_version(mode, explicit_version, repo_root)

    if not version:
        print("NO_VERSION_DETECTED")
        sys.exit(0)

    if mode == "check":
        print(f"VERSION:{version}")
        sys.exit(0)

    changed = update_readme(repo_root, version)
    if changed:
        print(f"UPDATED:{version}")
    else:
        print(f"ALREADY_UP_TO_DATE:{version}")


if __name__ == "__main__":
    main()
