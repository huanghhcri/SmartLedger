"""Refresh README badge images from the GitHub Releases API."""

import json
import os
import urllib.request

REPO = "huanghhcri/SmartLedger"
ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))


def github_get(url):
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": "SmartLedger-badges",
    }
    token = os.environ.get("GH_TOKEN") or os.environ.get("GITHUB_TOKEN")
    if token:
        headers["Authorization"] = "Bearer " + token
    request = urllib.request.Request(url, headers=headers)
    with urllib.request.urlopen(request, timeout=30) as response:
        return json.load(response)


def latest_tag():
    release = github_get(f"https://api.github.com/repos/{REPO}/releases/latest")
    tag = release.get("tag_name") or "v0.0.0"
    return tag if tag.startswith("v") else "v" + tag


def total_downloads():
    total = 0
    page = 1
    while page <= 20:
        releases = github_get(
            f"https://api.github.com/repos/{REPO}/releases?per_page=100&page={page}"
        )
        if not releases:
            break
        for release in releases:
            for asset in release.get("assets") or []:
                total += int(asset.get("download_count") or 0)
        if len(releases) < 100:
            break
        page += 1
    return total


def badge(label, value, value_color, path):
    label_width = 8 * len(label) + 12
    value_width = 8 * len(value) + 12
    width = label_width + value_width
    label_x = label_width // 2
    value_x = label_width + value_width // 2
    svg = f"""<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="20" role="img" aria-label="{label}: {value}">
  <title>{label}: {value}</title>
  <linearGradient id="a" x2="0" y2="100%">
    <stop offset="0" stop-color="#bbb" stop-opacity=".1"/>
    <stop offset="1" stop-opacity=".1"/>
  </linearGradient>
  <clipPath id="r"><rect width="{width}" height="20" rx="3" fill="#fff"/></clipPath>
  <g clip-path="url(#r)">
    <rect width="{label_width}" height="20" fill="#555"/>
    <rect x="{label_width}" width="{value_width}" height="20" fill="{value_color}"/>
    <rect width="{width}" height="20" fill="url(#a)"/>
  </g>
  <g fill="#fff" text-anchor="middle" font-family="DejaVu Sans,Verdana,Geneva,sans-serif" font-size="11">
    <text x="{label_x}" y="14">{label}</text>
    <text x="{value_x}" y="14">{value}</text>
  </g>
</svg>
"""
    target = os.path.join(ROOT, path)
    previous = ""
    if os.path.exists(target):
        with open(target, "r", encoding="utf-8") as handle:
            previous = handle.read()
    if previous != svg:
        with open(target, "w", encoding="utf-8", newline="\n") as handle:
            handle.write(svg)
        print(f"updated {path}: {label} {value}")
    else:
        print(f"unchanged {path}: {label} {value}")


def main():
    tag = latest_tag()
    downloads = str(total_downloads())
    badge("release", tag, "#007ec6", "badges/release.svg")
    badge("downloads", downloads, "#4c1", "badges/downloads.svg")


if __name__ == "__main__":
    main()
