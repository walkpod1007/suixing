"""Inspect the actual Spare simulator screenshots. Never touch a handset."""
from pathlib import Path
from itertools import groupby
import re
import json
from PIL import Image

PREVIEW = Path(__file__).resolve().parents[1] / "preview"
expected = {"start": 3, "mic": 3, "answer": 6, "last": 3, "quote": 3, "wait": 2, "reply": 3, "again": 3, "follow": 3, "pause": 3, "join": 2}


def visible_bands(path):
    with Image.open(path) as shot:
        assert shot.size == (1080, 440), path.name
        # Each logical pixel is two pixels on a simulator screenshot.
        green = shot.convert("RGB").getchannel("G")
        left, _, right, lower = green.point(lambda x: 255 if x > 55 else 0).getbbox()
        assert left >= 8 and right <= 1072 and lower <= 390, (path.name, left, right, lower)
        def lit(y):
            return green.crop((0, y, green.width, y+1)).getextrema()[1] > 55
        for active, group in groupby(range(green.height), lit):
            if active:
                rows = list(group)
                yield rows[0] / 2, (rows[-1] + 1) / 2


for name, count in expected.items():
    bands = list(visible_bands(PREVIEW / ("talk-" + name + ".png")))
    assert len(bands) == count, (name, bands)
    for last, current in zip(bands, bands[1:]):
        assert current[0] - last[1] >= 4, (name, bands)
    if name == "answer":
        print("Answer rows and footer", bands)
        assert all(15 <= end - start <= 19 for start, end in bands[:5])
        assert 168 <= bands[-1][0] < bands[-1][1] <= 195
        print("Final line to footer gap", bands[-1][0] - bands[-2][1], "px")
print("All eleven Spare simulator frames passed.")

# Additional local caption screenshots exercise the five 18-pixel text
# positions. The browser uses the manifest, no physical display is captured.
for name, count in (("ready", 5), ("waiting", 5), ("source", 2),
                    ("first", 3), ("english", 3), ("stop", 3)):
    bands = list(visible_bands(PREVIEW / ("subtitle-lens-" + name + ".png")))
    assert len(bands) == count, (name, bands)
    for prev, cur in zip(bands, bands[1:]):
        assert cur[0] - prev[1] >= 4, (name, bands)
    assert 132 <= bands[-1][0] < bands[-1][1] <= 171, (name, bands)
print("Six generated caption layouts have no overlap.")

fixtures = Path(__file__).resolve().parent / "geometry"
replies = [s for s in (fixtures / "pages.txt").read_text(encoding="utf-8").splitlines()
           if s.startswith("reply ")]
assert len(replies) == 5
for number, packet in enumerate(replies, start=2):
    path = fixtures / ("page%d.png" % number)
    fields = dict(item.split("=", 1) for item in packet.split()[1:])
    assert int(fields["info"][5:9]) == number
    with Image.open(path) as screenshot:
        assert screenshot.size == (1080, 440)
        pixels = screenshot.getchannel("G").point(lambda x: 255 if x > 55 else 0)
        for i in range(5):
            band = pixels.crop((0, 6 + i * 66, pixels.width, 72 + i * 66))
            box = band.getbbox()
            assert bool(box) == bool(fields["r%d" % i]), (path, i)
            if box:
                assert 16 <= box[0] < box[2] <= 1054, (path, i, box)
print("Five additional multilingual frames fit. Source rows match visible rows.")

# This transcript is made exclusively of examples for the Spare simulator.
# The final five rows must remain unchanged as the microphone state changes.
dialogue = (fixtures / "dialogue.txt").read_text(encoding="utf-8")
assert len(re.findall(r"^dblclick$", dialogue, re.M)) == 1
assert re.findall(r"^shot (\w+)", dialogue, re.M) == [
    "join", "quote", "answer", "last", "follow", "wait", "reply", "pause", "again"]
assert re.findall(r"^reply allow=(\d+)", dialogue, re.M) == ["26441", "4727"]
for names in (("last", "follow"), ("reply", "pause", "again")):
    body, foot = [], []
    for name in names:
        with Image.open(PREVIEW / ("talk-" + name + ".png")) as shot:
            body.append(shot.crop((0, 0, 1080, 334)).tobytes())
            foot.append(shot.crop((0, 334, 1080, 390)).tobytes())
    assert len(set(body)) == 1 and len(set(foot)) == len(names), names
print("Listening, pausing and reopening leave every answer pixel unchanged.")

with Image.open(fixtures / "uniform.png") as same:
    # Five identical strings include Chinese, a Latin descender, and digits.
    samples = [same.crop((0, 6+66*i, 1080, 72+66*i)) for i in range(5)]
    assert all(row.getchannel("G").getextrema()[1] > 150 for row in samples)
    assert len({row.tobytes() for row in samples}) == 1, "font changes below line two"
    assert same.crop((854,362,974,366)).getchannel("G").getextrema()[0] > 75
    assert same.crop((854,360,974,362)).getchannel("G").getextrema()[1] < 25
    for left, right, limit in ((0,300,30),(1002,1018,22),(1018,1034,28),(1034,1050,22)):
        region=same.crop((left,342,right,390)).getchannel("G").getbbox()
        assert region and region[3]-region[1] <= limit, (region,limit)
print("5/5 rows are pixel-identical. Footer, 60x2 progress line and counter fit.")

# Field 1.0 uses a separate home screen, then frees all five text rows.
# These PNGs are Workshop renders of the four scenarios in the package.
field = PREVIEW.parent / "glasses" / "field"
manifest = json.loads((field / "app.json").read_text(encoding="utf-8"))
widgets = {node["id"]: node for node in manifest["ui"]}
assert len(widgets) == len(manifest["ui"]) <= 48
for i in range(5):
    row = widgets[f"line{i}"]
    assert tuple(row[k] for k in ("x", "y", "w", "h", "size")) == (14, 3 + i*33, 512, 33, 18)
assert widgets["statebar"]["y"] >= widgets["line4"]["y"] + widgets["line4"]["h"] + 4
assert widgets["statebar"]["h"] <= 16
assert (widgets["track"]["w"], widgets["track"]["h"]) == (60, 2)

field_frames = {"home": 3, "listen": 3, "answer": 6, "last": 3,
                "question": 3, "wait": 2, "reply": 3, "reopened": 3,
                "project": 6, "project-last": 2}
pixels = {}
for name, count in field_frames.items():
    path = PREVIEW / f"field-{name}.png"
    bands = list(visible_bands(path))
    assert len(bands) == count, (path.name, bands)
    assert all(b[0]-a[1] >= 4 for a, b in zip(bands, bands[1:])), (path.name, bands)
    with Image.open(path) as image:
        pixels[name] = image.convert("RGB").getchannel("G")
    if name in ("home", "listen"):
        assert bands[-1][1] < 164
        continue
    assert 174 <= bands[-1][0] < bands[-1][1] <= 191, (path.name, bands)
    for i, (start, end) in enumerate(bands[:-1]):
        assert 15 <= end-start <= 19 and 5 <= start-i*33 <= 11, (path.name, i, start, end)
for name in ("watch", "mark", "cell"):
    node = widgets[name]
    x, y, w, h = [node[k] * 2 for k in ("x", "y", "w", "h")]
    assert pixels["home"].crop((x, y, x+w, y+h)).getextrema()[1] > 120, name
assert pixels["reply"].tobytes() == pixels["reopened"].tobytes(), "reopen lost the last answer"
assert pixels["question"].tobytes() != pixels["answer"].tobytes()
assert pixels["project"].tobytes() != pixels["project-last"].tobytes()
print("10 new Field simulator frames passed. Five 18 px rows, compact footer, projection and reopening.")
