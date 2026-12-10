"""Publish the existing editorial Markdown manuals to the signed-in HTML handbook.
Author: Tinashe K
Requires Python 3 and Pandoc. Run from any directory.
"""
from hashlib import sha256
from html import escape
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "docs/guides"
HANDBOOK = ROOT / "services/documents-reporting-service/src/main/resources/handbook"


def render_manual(source):
    original = source.read_bytes()
    title, body = original.decode().split("\n", 1)
    title = escape(title.removeprefix("# ").strip())
    rendered = subprocess.run(
        ["pandoc", "--from=gfm", "--to=html5", "--wrap=none", "--no-highlight"],
        input=body, capture_output=True, text=True, check=True,
    ).stdout
    # The architecture decision is identified in prose. The development tree is outside the portal.
    rendered = re.sub(r'<a href="\.\./\.\./fresh-design/[^"]+">([^<]+)</a>', r'\1', rendered)
    parts = re.split(r'<h2(?: [^>]*)?>(.*?)</h2>', rendered, flags=re.S)
    chapters = list(zip(parts[1::2], parts[2::2]))
    contents = ''.join(f'<li><a href="#step-{i}">{heading}</a></li>'
                       for i, (heading, _) in enumerate(chapters, 1))
    sections = []
    for i, (heading, content) in enumerate(chapters, 1):
        previous = f'<a href="#step-{i-1}">Previous section</a>' if i > 1 else ''
        following = f'<a href="#step-{i+1}">Next section</a>' if i < len(chapters) else ''
        sections.append(f'<section id="step-{i}" tabindex="-1"><h2>{heading}</h2>{content}'
                        f'<nav aria-label="Section navigation">{previous}<a href="#contents">Back to contents</a>{following}</nav></section>')
    publication = f'''<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="author" content="Tinashe K"><meta name="source-sha256" content="{sha256(original).hexdigest()}">
<title>{title} · eMhare</title><link rel="stylesheet" href="../styles/guide.css"></head>
<body><main><header><p class="eyebrow">University of Zimbabwe · eMhare staff handbook</p>
<h1>{title}</h1>{parts[0]}</header><nav id="contents" aria-label="Guide contents"><h2>On this page</h2>
<ol>{contents}</ol></nav>{''.join(sections)}</main></body></html>
'''
    folder = HANDBOOK / (source.stem + "-guide")
    folder.mkdir(exist_ok=True)
    (folder / "guide.html").write_text(publication)


if __name__ == "__main__":
    for manual in sorted(SOURCE.glob("*.md")):
        render_manual(manual)
