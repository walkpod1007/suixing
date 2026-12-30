"""Check the five browser exports against the corresponding source trees."""
import json
import sys
import zipfile
from pathlib import Path

root = Path(__file__).resolve().parent.parent
for name in ('field', 'caption', 'turn', 'translate', 'record'):
    archive = Path(sys.argv[1]) / (sys.argv[2] + '-' + name + '.zip')
    folder = root / 'glasses' / name
    paths = {p.relative_to(folder).as_posix() for p in folder.rglob('*') if p.is_file()}
    with zipfile.ZipFile(archive) as z:
        assert z.testzip() is None
        assert paths == set(z.namelist()) and len(paths) == len(z.namelist())
        for path in paths:
            data = (folder / path).read_bytes()
            if path == 'app.json':
                manifest = json.loads(data)
                manifest['id'] = 'dev.fresh.' + name
                assert json.loads(z.read(path)) == manifest
            else:
                assert z.read(path) == data
    print(f'PASS {name}: CRCs, app ID, permissions and {len(paths)} files')
