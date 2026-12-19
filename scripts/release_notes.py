#!/usr/bin/env python3
"""Builds release notes listing merged pull requests and commits since the previous release.

Usage: release_notes.py --repo owner/name --tag v0.1.0-build.7 --sha <commit> --output notes.md

Uses the GitHub REST API. Set GH_TOKEN/GITHUB_TOKEN for authenticated requests.
"""

from __future__ import annotations

import argparse
import json
import os
import urllib.error
import urllib.request


def api(repo: str, path: str, token: str | None) -> object | None:
    url = f"https://api.github.com/repos/{repo}{path}"
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": "ani-tupi-release-notes",
        "X-GitHub-Api-Version": "2022-11-28",
    }
    if token:
        headers["Authorization"] = f"Bearer {token}"
    request = urllib.request.Request(url, headers=headers)
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            return json.load(response)
    except urllib.error.HTTPError as error:
        if error.code == 404:
            return None
        raise
    except urllib.error.URLError:
        return None


def build_notes(repo: str, tag: str, sha: str, base_url: str, token: str | None) -> str:
    latest = api(repo, "/releases/latest", token)
    previous_tag = None
    previous_published_at = None
    if isinstance(latest, dict) and latest.get("tag_name") != tag:
        previous_tag = latest.get("tag_name")
        previous_published_at = latest.get("published_at")

    # Merged pull requests whose merge happened after the previous release.
    prs: list[dict] = []
    pulls = api(repo, "/pulls?state=closed&base=main&sort=updated&direction=desc&per_page=100", token)
    if isinstance(pulls, list):
        for pull in pulls:
            merged_at = pull.get("merged_at")
            if not merged_at:
                continue
            if previous_published_at and merged_at <= previous_published_at:
                continue
            prs.append(pull)

    # Commits included between the previous release and this commit.
    commits: list[dict] = []
    if previous_tag:
        comparison = api(repo, f"/compare/{previous_tag}...{sha}", token)
        if isinstance(comparison, dict):
            commits = comparison.get("commits", []) or []
    else:
        history = api(repo, f"/commits?sha={sha}&per_page=30", token)
        if isinstance(history, list):
            commits = history

    lines: list[str] = []
    if previous_tag:
        lines.append(f"## O que mudou desde {previous_tag}")
    else:
        lines.append("## O que mudou")
    lines.append("")

    if prs:
        lines.append("### Pull requests")
        lines.append("")
        for pull in prs:
            title = (pull.get("title") or "").strip()
            number = pull.get("number")
            author = (pull.get("user") or {}).get("login", "")
            url = pull.get("html_url", "")
            lines.append(f"- {title} (#{number}) por @{author} — {url}")
        lines.append("")
    else:
        lines.append("### Pull requests")
        lines.append("")
        lines.append("- Nenhuma pull request mesclada neste intervalo.")
        lines.append("")

    pr_numbers = {f"(#{pull.get('number')})" for pull in prs}
    other_commits: list[str] = []
    for commit in commits:
        message = ((commit.get("commit") or {}).get("message") or "").strip()
        if not message:
            continue
        subject = message.splitlines()[0].strip()
        if any(marker in subject for marker in pr_numbers):
            continue
        short_sha = (commit.get("sha") or "")[:7]
        url = commit.get("html_url") or ""
        other_commits.append(f"- {subject} ({short_sha}) — {url}")

    if other_commits:
        lines.append("### Commits")
        lines.append("")
        lines.extend(other_commits)
        lines.append("")

    if previous_tag:
        lines.append(
            f"**Full Changelog**: {base_url}/{repo}/compare/{previous_tag}...{tag}",
        )
    else:
        lines.append(f"**Commits**: {base_url}/{repo}/commits/{tag}")
    lines.append("")
    return "\n".join(lines)


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--repo", required=True)
    parser.add_argument("--tag", required=True)
    parser.add_argument("--sha", required=True)
    parser.add_argument("--base-url", default="https://github.com")
    parser.add_argument("--output", required=True)
    args = parser.parse_args()
    token = os.environ.get("GH_TOKEN") or os.environ.get("GITHUB_TOKEN")
    notes = build_notes(args.repo, args.tag, args.sha, args.base_url.rstrip("/"), token)
    with open(args.output, "w", encoding="utf-8") as handle:
        handle.write(notes)
    print(notes)


if __name__ == "__main__":
    main()
