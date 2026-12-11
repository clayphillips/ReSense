#!/usr/bin/env python3
"""Download seasonal and holiday art for CleanFrame's Art Mode from Wikimedia Commons.

Every file on Commons carries its licence. This keeps only public-domain and Creative
Commons images (CC0, PD, CC BY, CC BY-SA), landscape, at least 2400 px wide, and saves a
3840 px (4K) JPEG for each, plus credits.json and CREDITS.md with author and licence.

    python firetv/tools/fetch_art.py scout [collections...]   # small previews to review
    python firetv/tools/fetch_art.py pick winter 1 4 7 9        # 4K downloads of chosen ones

Previews go to .local/firetv/art-candidates/<collection>/ and the chosen art to
.local/firetv/art/<collection>/ (both ignored by Git). Copy the art folders to the TV
afterwards (see firetv/README.md).
"""
import json
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
OUT = REPO / ".local" / "firetv" / "art"
API = "https://commons.wikimedia.org/w/api.php"
UA = "CleanFrame-FireTV-art/0.2 (personal TV art; python urllib)"

# collection: list of (search, how many candidates to scout). Photos come from Commons'
# Featured and Quality pictures; paintings are searched by title and are public domain.
FP = 'incategory:"Featured_pictures_on_Wikimedia_Commons"'
QI = 'incategory:"Quality_images"'
COLLECTIONS = {
    "winter": [
        ('winter snow deepcat:"Featured pictures of mountains"', 10),
        ('snow winter deepcat:"Featured pictures of landscapes"', 8),
        (f"Alps winter snow {QI}", 8),
        ("Bruegel Hunters in the Snow Google Art Project", 1),
        ("Monet The Magpie Musee d'Orsay", 1),
        ("Avercamp Winter Landscape with Ice Skaters", 1),
    ],
    "christmas": [
        ('christmas lights deepcat:"Featured pictures of Christmas"', 8),
        ('Weihnachtsmarkt deepcat:"Quality images of Christmas"', 8),
        ('christmas tree deepcat:"Quality images of Christmas"', 8),
    ],
    "newyear": [
        (f"fireworks {FP}", 12),
        (f"fireworks night city {QI}", 6),
    ],
    "valentines": [
        (f"red rose {FP}", 6),
        (f"red roses {QI}", 6),
        ("Klimt The Kiss Belvedere", 1),
        ("Renoir Dance at Bougival", 1),
    ],
    "stpatricks": [
        ('Ireland deepcat:"Featured pictures of landscapes"', 10),
        (f"Cliffs of Moher {QI}", 4),
    ],
    "easter": [
        (f"tulips {FP}", 8),
        (f"Easter eggs {QI}", 6),
    ],
    "spring": [
        (f"cherry blossom {FP}", 8),
        (f"spring blossom {FP}", 6),
        ("Almond Blossoms Van Gogh 1890", 2),
        ("Monet Poppy Field Argenteuil Orsay", 1),
    ],
    "july4": [
        ("July 4th fireworks Washington", 3),
        (f"Independence Day fireworks {FP}", 4),
        (f"fireworks United States {QI}", 6),
        (f"flag of the United States waving {QI}", 4),
    ],
    "summer": [
        ('beach deepcat:"Featured pictures of landscapes"', 8),
        (f"lavender field {FP}", 4),
        ("Monet Woman with a Parasol National Gallery of Art", 1),
        ("Sorolla Paseo a orillas del mar", 1),
    ],
    "halloween": [
        (f"jack-o'-lantern {QI}", 8),
        (f"Halloween {QI}", 8),
        (f"pumpkins {FP}", 6),
        (f"foggy forest {FP}", 6),
        (f"full moon night {FP}", 4),
    ],
    "autumn": [
        ('autumn deepcat:"Featured pictures of landscapes"', 10),
        (f"autumn forest {FP}", 6),
        ("Monet Autumn Effect at Argenteuil Courtauld", 1),
        ("Van Gogh Poplars at Saint-Remy", 1),
    ],
    "thanksgiving": [
        (f"pumpkins harvest {QI}", 6),
        (f"autumn farm {FP}", 6),
        ("Ferris The First Thanksgiving 1621", 1),
    ],
}

ALLOWED = re.compile(r"(cc0|public domain|pd|cc[- ]by(-sa)?)", re.I)


def get(url, timeout=60):
    """GET with polite pacing and backoff when Commons asks us to slow down."""
    for attempt in range(6):
        req = urllib.request.Request(url, headers={"User-Agent": UA})
        try:
            with urllib.request.urlopen(req, timeout=timeout) as r:
                data = r.read()
            time.sleep(1.0)
            return data
        except urllib.error.HTTPError as e:
            if e.code in (429, 503) and attempt < 5:
                wait = int(e.headers.get("Retry-After") or 0) or 10 * (attempt + 1)
                print(f"  ... Commons asked to slow down; waiting {wait}s")
                time.sleep(wait)
                continue
            raise


def api(params):
    params = dict(params, format="json", formatversion="2")
    return json.loads(get(API + "?" + urllib.parse.urlencode(params), timeout=30))


def strip_html(s):
    return re.sub(r"<[^>]+>", "", s or "").strip()


def search(query, want, width=3840):
    data = api({
        "action": "query", "generator": "search", "gsrnamespace": "6", "gsrsearch": query,
        "gsrlimit": "40", "prop": "imageinfo", "iiprop": "url|size|mime|extmetadata",
        "iiurlwidth": str(width),
    })
    pages = sorted(data.get("query", {}).get("pages", []), key=lambda p: p.get("index", 999))
    picked = []
    for p in pages:
        ii = (p.get("imageinfo") or [{}])[0]
        if ii.get("mime") != "image/jpeg":
            continue
        w, h = ii.get("width", 0), ii.get("height", 0)
        if w < 2400 or not h or not (1.3 <= w / h <= 2.1):
            continue
        meta = ii.get("extmetadata", {})
        lic = strip_html(meta.get("LicenseShortName", {}).get("value", ""))
        if not ALLOWED.search(lic) or re.search(r"\bnc\b|\bnd\b|fair use", lic, re.I):
            continue
        picked.append({
            "title": p["title"],
            "page": ii.get("descriptionurl"),
            "url": ii.get("thumburl") or ii.get("url"),
            "original": ii.get("url"),
            "width": w, "height": h,
            "license": lic,
            "author": strip_html(meta.get("Artist", {}).get("value", ""))[:200],
        })
        if len(picked) >= want:
            break
    return picked


def slug(title):
    t = re.sub(r"^File:", "", title)
    t = re.sub(r"\.[A-Za-z]+$", "", t)
    t = re.sub(r"[^A-Za-z0-9]+", "-", t).strip("-").lower()
    return t[:60].rstrip("-")


CANDIDATES = REPO / ".local" / "firetv" / "art-candidates"


def scout(names):
    """Save small previews of many candidates for review (about 100 KB each)."""
    for name in names:
        folder = CANDIDATES / name
        folder.mkdir(parents=True, exist_ok=True)
        found, seen = [], set()
        for query, want in COLLECTIONS[name]:
            try:
                items = search(query, want, width=640)
            except Exception as e:
                print(f"  ! search failed ({query}): {e}")
                continue
            for item in items:
                if item["title"] in seen:
                    continue
                seen.add(item["title"])
                item["id"] = len(found) + 1
                try:
                    (folder / f"{item['id']:02d}.jpg").write_bytes(get(item["url"]))
                except Exception as e:
                    print(f"  ! preview failed {item['title']}: {e}")
                    continue
                found.append(item)
        (folder / "candidates.json").write_text(json.dumps(found, indent=2))
        print(f"{name}: {len(found)} candidates")


def pick(name, ids):
    """Download the chosen candidates at 3840 px into the art folder, with credits."""
    cands = {c["id"]: c for c in json.loads((CANDIDATES / name / "candidates.json").read_text())}
    folder = OUT / name
    folder.mkdir(parents=True, exist_ok=True)
    credits_path = OUT / "credits.json"
    credits = json.loads(credits_path.read_text()) if credits_path.exists() else {}
    entries = [e for e in credits.get(name, []) if (folder / e["file"]).exists()]
    have = {e["title"] for e in entries}
    for i in ids:
        c = dict(cands[i])
        if c["title"] in have:
            continue
        # Ask Commons for a 3840 px (4K) rendition; smaller originals come back as-is.
        info = api({"action": "query", "titles": c["title"], "prop": "imageinfo",
                    "iiprop": "url", "iiurlwidth": "3840"})
        ii = (info["query"]["pages"][0].get("imageinfo") or [{}])[0]
        url = ii.get("thumburl") or ii.get("url") or c["original"]
        fname = f"{len(entries) + 1:02d}-{slug(c['title']) or name}.jpg"
        try:
            data = get(url, timeout=180)
            if len(data) < 50_000 or data[:3] != b"\xff\xd8\xff":
                raise ValueError("not a full-size JPEG")
        except Exception as e:
            print(f"  ! download failed {c['title']}: {e}")
            continue
        (folder / fname).write_bytes(data)
        c["file"], c["url"] = fname, url
        entries.append(c)
        print(f"  {name}/{fname}  {len(data)//1024} KB  [{c['license']}]")
    credits[name] = entries
    credits_path.write_text(json.dumps(credits, indent=2))
    write_credits_md(credits)


def write_credits_md(credits):
    lines = ["# Art Mode credits", "", "Pictures from Wikimedia Commons. Each keeps its own licence.", ""]
    for name, items in credits.items():
        lines += [f"## {name}", ""]
        for i in items:
            lines.append(f"- `{i['file']}`: [{i['title']}]({i['page']}) by {i['author'] or 'unknown'}, {i['license']}")
        lines.append("")
    (OUT / "CREDITS.md").write_text("\n".join(lines), encoding="utf-8")


if __name__ == "__main__":
    args = sys.argv[1:]
    if args[:1] == ["pick"] and len(args) >= 3:
        pick(args[1], [int(a) for a in args[2:]])
    else:
        names = (args[1:] if args[:1] == ["scout"] else args) or list(COLLECTIONS)
        bad = [n for n in names if n not in COLLECTIONS]
        if bad:
            sys.exit(f"Unknown collection(s): {', '.join(bad)}. Choose from: {', '.join(COLLECTIONS)}")
        scout(names)
