"""Refresh the web picker's Korean Pokédex. Uses only the standard library."""

import json
import re
from html.parser import HTMLParser
from pathlib import Path
from urllib.request import Request, urlopen


URL = "https://op.gg/ko/pokemon-champions/pokedex"
DEST = Path(__file__).resolve().parents[1] / "pokedex.json"
TYPES = set("normal fire water electric grass ice fighting poison ground flying psychic bug rock ghost dragon dark steel fairy".split())

# Existing builds, teams and pinned slots reference these forms by display name.
LEGACY_NAMES = {
    "arcanine": ("윈디 (불꽃)", "윈디"),
    "arcanine-hisui": ("윈디", "윈디"),
    "typhlosion-hisui": ("블레이범 (불꽃/고스트)", "블레이범"),
    "samurott-hisui": ("대검귀 (물/악)", "대검귀"),
    "zoroark-hisui": ("조로아크 (노말/고스트)", "조로아크"),
    "goodra-hisui": ("미끄래곤 (강철/드래곤)", "미끄래곤"),
    "avalugg-hisui": ("크레베이스 (얼음/바위)", "크레베이스"),
    "decidueye-hisui": ("모크나이퍼 (풀/격투)", "모크나이퍼"),
}


class PageData(HTMLParser):
    def __init__(self):
        super().__init__()
        self.parts = []
        self.count = None
        self.in_script = False

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if tag == "script":
            self.in_script = True
        if attrs.get("role") == "table" and "aria-rowcount" in attrs:
            self.count = int(attrs["aria-rowcount"])

    def handle_endtag(self, tag):
        if tag == "script":
            self.in_script = False

    def handle_data(self, data):
        if self.in_script and data.startswith("self.__next_f.push("):
            packet, _ = json.JSONDecoder().raw_decode(data[len("self.__next_f.push("):])
            if packet[0] == 1 and isinstance(packet[1], str):
                self.parts.append(packet[1])


def label(value):
    # The picker uses these labels in HTML text and quoted attributes.
    if not isinstance(value, str) or not value.strip() or re.search(r"""[<>&"']""", value):
        raise ValueError(f"Unexpected display label: {value!r}")
    return value


def extract(html):
    page = PageData()
    page.feed(html)
    stream = "".join(page.parts)
    match = re.search(r'\{\s*"pokemon"\s*:\s*\[\s*\{', stream)
    if not match:
        raise ValueError("Full Pokédex payload missing")
    props, _ = json.JSONDecoder().raw_decode(stream[match.start():])
    rows = props["pokemon"]
    if props["lang"] != "ko" or not rows or len(rows) != page.count:
        raise ValueError(f"Unexpected language or incomplete roster: {len(rows)} / {page.count}")
    translations = props["buildMetadata"]["abilityTranslations"]
    dex = {}
    for row in rows:
        name = label(row["name"])
        name, base = LEGACY_NAMES.get(row["key"], (name, name))
        types, speed, number = row["types"], row["stats"]["speed"], row["id"]
        if not (1 <= len(types) <= 2 and set(types) <= TYPES and type(speed) is int and speed > 0):
            raise ValueError(f"Invalid type or speed for {name}")
        if name in dex or type(number) is not int or number <= 0 or not row["abilities"]:
            raise ValueError(f"Invalid or duplicate Pokémon: {name}")
        dex[name] = {
            "name": name, "base": base, "types": [t.title() for t in types], "spe": speed,
            "img": f"https://s-stats-platform-cdn.op.gg/pokemon/images/pokemon/{number}.png",
            "abilities": [label(translations[key]["name"]) for key in row["abilities"]],
        }
    return {"dex": dex}


def main():
    request = Request(URL, headers={"User-Agent": "pokemon-picker/1.0 (github.com/hchee99/pokemon-picker)"})
    with urlopen(request, timeout=45) as response:
        catalog = extract(response.read().decode("utf-8"))
    old = json.loads(DEST.read_text(encoding="utf-8"))
    if catalog != old:
        temp = DEST.with_suffix(".json.tmp")
        temp.write_text(json.dumps(catalog, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        temp.replace(DEST)
    print(f"{len(catalog['dex'])} Pokémon; {'updated' if catalog != old else 'unchanged'}")


if __name__ == "__main__":
    main()
