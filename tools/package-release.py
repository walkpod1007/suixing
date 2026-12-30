"""Stage a signed APK and an offline, credential-free Workshop kit in dist/."""
import hashlib
import json
from pathlib import Path
from shutil import copyfile
from zipfile import ZipFile, ZIP_DEFLATED, ZipInfo

ROOT = Path(__file__).resolve().parent.parent
DIST = ROOT / "dist"
DIST.mkdir(exist_ok=True)

def sha(path):
    h = hashlib.sha256()
    with path.open("rb") as stream:
        for part in iter(lambda: stream.read(1024 * 1024), b""):
            h.update(part)
    return h.hexdigest()

apk = ROOT / "release" / "RayNeo-Field.apk"
expected = (apk.parent / "SHA256SUMS").read_text("ascii").strip().split()
if expected != [sha(apk),apk.name]:
    raise ValueError("APK differs from the verified build output")
with ZipFile(apk) as payload:
    for required in ("classes.dex","assets/interpreter/NOTICE","assets/speech/NOTICE",
                     "assets/opencc/NOTICE","assets/Suixing-LICENSE.txt","assets/spare-io/NOTICE",
                     "assets/spare-io/LICENSE","assets/spare-io/TRADEMARKS.md"):
        if not payload.getinfo(required).file_size:
            raise ValueError("Missing "+required)

kit = DIST / "Suixing-Workshop.zip"
entries = {}
def add(path):
    if path.is_symlink() or not path.is_file():
        raise ValueError("Expected a regular file")
    entries[path.relative_to(ROOT).as_posix()]=path.read_bytes()

for name in ("field","translate","record","caption","turn","talk"):
    folder=ROOT/"glasses"/name
    manifest=json.loads((folder/"app.json").read_bytes())
    if manifest["id"]!="dev.fixture."+name:
        raise ValueError("Unredacted workshop ID")
    for item in ("app.json","main.ss","icon.png"):
        add(folder/item)
    for pattern in ("assets/*.png","scenarios/*.txt"):
        for file in folder.glob(pattern):
            add(file)

for name in ("style.css","preview.html","index.html","practice.html","workshop.html","check.html","site.js",
             "kit.js","workshop.js","glasses.svg","phone.svg","chat.webp","maps.webp","movie.webp","notes.webp",
             "notices.webp","panel.webp","sapporo.webp","caption.webp","translate.webp"):
    add(ROOT/"web"/name)

for name in ("LICENSE","docs/workshop.md","docs/privacy.md","docs/install.md",
             "spare-io/NOTICE","spare-io/LICENSE","spare-io/TRADEMARKS.md","tools/build-kit.mjs"):
    add(ROOT/name)
entries["README.txt"]=("""隨行 Suixing · SpareScript 工具包

解壓縮整份工具包，使用電腦瀏覽器開啟 web/workshop.html。
從你自己的工坊專案複製 app.json 的 id，選取功能並下載相對應的小程式 ZIP。
glasses 下的 dev.fixture.* 為範例 ID，不可直接用於真機。
把產生的 ZIP 解開，將檔案放回你的工坊專案，先編譯、模擬，再在自己的眼鏡安裝。
手機「設定眼鏡小程式 ID」填入相同 ID，重新啟動眼鏡連線。
詳細步驟請見 docs/workshop.md 或 web/index.html。
本工具包不含 Android 安裝檔或個人金鑰，無需上傳你的開發者網址。

https://github.com/walkpod1007/suixing
Required Notice: Copyright (c) 2026 Technologie Spare inc. (https://spare.cool)
""").encode("utf-8")
with ZipFile(kit,"w") as archive:
    for name,data in sorted(entries.items()):
        info=ZipInfo(name)
        info.compress_type=ZIP_DEFLATED
        info.external_attr=0o100644 << 16
        archive.writestr(info,data)
with ZipFile(kit) as archive:
    if archive.testzip() is not None or any(archive.read(name)!=data for name,data in entries.items()):
        raise ValueError("Archive verification failed")
staged=DIST/apk.name
copyfile(apk,staged)
if sha(staged)!=expected[0]:
    raise ValueError("Staged APK differs from build")
(DIST/"SHA256SUMS").write_bytes("".join(sha(p)+"  "+p.name+"\n" for p in (staged,kit)).encode("ascii"))
print("Workshop files",len(entries))
print((DIST/"SHA256SUMS").read_text("ascii"))
