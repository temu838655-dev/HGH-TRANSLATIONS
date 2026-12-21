"""Regenerate with Python + lxml. See SOURCES.md for attribution."""
import json
import re
import sys
from pathlib import Path
from urllib.parse import quote
from urllib.request import urlopen
from lxml import html

pages = {"ps4":["PlayStation_4_games_(A–L)", "PlayStation_4_games_(M–Z)"],
         "ps5":["PlayStation_5_games"],
         "xbox-one":["Xbox_One_games_(A–L)", "Xbox_One_games_(M–Z)"],
         "xbox-series":["Xbox_Series_X_and_Series_S_games"]}


def clean(node):
    return " ".join(re.sub(r"\[.{1,6}?\]", "", node.text_content()).split())


if __name__ == "__main__":
    result = {}
    for platform, names in pages.items():
        records = {}
        for name in names:
            encoded = quote(name, safe="()")
            if len(sys.argv) > 1:
                data = (Path(sys.argv[1]) / (encoded + ".html")).read_bytes()
            else:
                with urlopen("https://en.wikipedia.org/wiki/List_of_" + encoded, timeout=30) as response:
                    data = response.read()
            doc = html.fromstring(data.decode("utf8"))
            for node in doc.xpath("//style|//sup|//script"):
                node.drop_tree()
            rows = max((t.xpath("./tbody/tr") for t in doc.xpath("//table")), key=len)
            if len(rows) < 500:
                raise ValueError(name)
            for row in rows[2:]:
                cells = row.xpath("./th|./td")
                if len(cells) < 4:
                    continue
                title = clean(cells[0])
                genre = clean(cells[1])
                if title and len(title) < 180:
                    records[title] = genre[:120]
        print(platform, len(records))
        result[platform] = dict(sorted(records.items(), key=lambda p:p[0].casefold()))
    Path("titles.json").write_text(json.dumps(result, ensure_ascii=False, indent=1)+"\n", encoding="utf8")
