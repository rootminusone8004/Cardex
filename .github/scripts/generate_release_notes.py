#!/usr/bin/env python3
"""
Generate release notes from CHANGELOG.md for GitHub Actions Release pipeline.
Also ensures README.md release badge is synchronized.
"""
import os
import re
import subprocess
import sys
from pathlib import Path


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
    if not msg:
        return None
    match = re.search(r'(?:^|\b)(?:v|version)[\s:-]*([0-9]+\.[0-9]+(?:\.[0-9]+)*)', msg, re.IGNORECASE)
    if match:
        return match.group(1)
    return None


def update_readme_badge(repo_root: Path, version: str):
    readme_path = repo_root / "README.md"
    if not readme_path.exists():
        return
    content = readme_path.read_text(encoding="utf-8")
    new_content = re.sub(
        r'https://img\.shields\.io/badge/release-[^)]+-blue\.svg',
        f'https://img.shields.io/badge/release-{version}-blue.svg',
        content,
    )
    new_content = re.sub(
        r'(!\[release:)[^\]]+(\])',
        rf'\g<1> {version}\g<2>',
        new_content,
    )
    if new_content != content:
        readme_path.write_text(new_content, encoding="utf-8")
        print(f"README.md updated with release badge: {version}")


def main():
    repo_root = Path.cwd()
    changelog_path = repo_root / "CHANGELOG.md"
    if not changelog_path.exists():
        repo_root = Path(__file__).resolve().parents[2]
        changelog_path = repo_root / "CHANGELOG.md"

    if not changelog_path.exists():
        print(f"::error::CHANGELOG.md not found at {changelog_path}", file=sys.stderr)
        sys.exit(1)

    changelog_content = changelog_path.read_text(encoding="utf-8")

    # 1. Extract version from CHANGELOG.md (e.g. ## [0.10.0] - ...)
    changelog_match = re.search(r'^##\s*\[([0-9]+(?:\.[0-9]+)*)\]', changelog_content, re.MULTILINE)
    changelog_version = changelog_match.group(1) if changelog_match else "0.1.0"

    # Priority order:
    # 1) Tag push (refs/tags/v*)
    # 2) Commit message (e.g. 'v0.10.0' or 'v 0.10.0')
    # 3) CHANGELOG.md topmost entry
    github_ref = os.environ.get("GITHUB_REF", "")
    commit_msg = get_latest_commit_message(repo_root)
    commit_version = extract_version_from_message(commit_msg)

    if github_ref.startswith("refs/tags/v"):
        tag = github_ref.replace("refs/tags/", "")
        version = tag.lstrip("v")
    elif commit_version:
        version = commit_version
        tag = f"v{version}"
    else:
        version = changelog_version
        tag = f"v{version}"

    release_title = f"Cardex {tag}"

    # Keep README.md badge in sync
    update_readme_badge(repo_root, version)

    # Compute integer versionCode from semantic version (major * 10000 + minor * 100 + patch)
    try:
        parts = [int(p) for p in version.split(".")]
        major = parts[0] if len(parts) > 0 else 0
        minor = parts[1] if len(parts) > 1 else 0
        patch = parts[2] if len(parts) > 2 else 0
        version_code = major * 10000 + minor * 100 + patch
    except Exception:
        version_code = 1000

    # 2. Extract release notes for this version from CHANGELOG.md
    pattern = rf'##\s*\[{re.escape(version)}\][^\n]*\n(.*?)(?=\n##\s*\[|\Z)'
    notes_match = re.search(pattern, changelog_content, re.DOTALL)
    notes = notes_match.group(1).strip() if notes_match else ""

    # 3. Create release body encouraging reading CHANGELOG.md
    release_body = (
        f"### Cardex {tag}\n\n"
        f"{notes}\n\n"
        "---\n"
        "📖 See [CHANGELOG.md](CHANGELOG.md) for full details and change history.\n"
    )

    body_file = repo_root / "release_body.md"
    body_file.write_text(release_body, encoding="utf-8")

    # 4. Export outputs for GitHub Actions
    github_output = os.environ.get("GITHUB_OUTPUT")
    if github_output:
        with open(github_output, "a", encoding="utf-8") as f:
            f.write(f"tag_name={tag}\n")
            f.write(f"version={version}\n")
            f.write(f"version_code={version_code}\n")
            f.write(f"release_title={release_title}\n")

    print(f"Version: {version}")
    print(f"Release Tag: {tag}")
    print(f"Version Code: {version_code}")
    print(f"Release Title: {release_title}")
    print(f"Release Body written to: {body_file}")


if __name__ == "__main__":
    main()
