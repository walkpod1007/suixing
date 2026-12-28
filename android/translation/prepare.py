"""Build offline Japanese/English to Chinese translation assets.

Only pinned data files are consumed. No model repository code is executed.
Run from android/build.ps1 or with Python 3.9+ and a separate build root.
"""
import concurrent.futures
import hashlib
import json
import os
import shutil
import struct
import sys
import tempfile
import urllib.request
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent


def sha(path):
    digest = hashlib.sha256()
    with path.open('rb') as fd:
        for data in iter(lambda: fd.read(1024 * 512), b''):
            digest.update(data)
    return digest.hexdigest()


def cache_file(item):
    path = CACHE / item['file']
    path.parent.mkdir(exist_ok=True, parents=True)
    if not path.exists():
        for attempt in range(3):
            scratch = None
            try:
                with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as fd:
                    scratch = Path(fd.name)
                    with urllib.request.urlopen(item['url'], timeout=75) as req:
                        if not req.geturl().startswith('https://'):
                            raise ValueError('Insecure model source')
                        shutil.copyfileobj(req, fd, 1024 * 128)
                if sha(scratch) != item['sha256']:
                    raise ValueError('Unexpected translation asset ' + item['file'])
                scratch.replace(path)
                break
            except (OSError, TimeoutError):
                if attempt == 2:
                    raise
            finally:
                if scratch and scratch.exists():
                    scratch.unlink()
    if sha(path) != item['sha256']:
        raise ValueError('Translation checksum mismatch on ' + item['file'])


def varint(data, at):
    value = 0
    for shift in range(0, 64, 7):
        b = data[at]
        at += 1
        value |= (b & 127) << shift
        if b < 128:
            return value, at
    raise ValueError('Invalid protobuf integer')


def fields(data):
    # Read just the piece strings, float scores and types in the two pinned
    # SentencePiece ModelProto files. There is no pickle or external converter.
    at = 0
    while at < len(data):
        tag, at = varint(data, at)
        wire = tag & 7
        if wire == 0:
            value, at = varint(data, at)
        else:
            if wire == 2:
                length, at = varint(data, at)
            elif wire in (1, 5):
                length = 8 if wire == 1 else 4
            else:
                raise ValueError('Invalid wire type')
            value = data[at:at + length]
            at += length
        yield tag >> 3, value


def vocabulary(folder, dest, bpe):
    tokens = json.loads((folder / 'vocab.json').read_bytes())
    if set(tokens.values()) != set(range(65001)) or tokens['<pad>'] != 65000 or tokens['</s>'] != 0:
        raise ValueError('Unexpected vocabulary')
    values = {}
    for key, raw in fields((folder / 'source.spm').read_bytes()):
        if key == 1:
            item = dict(fields(raw))
            if item.get(3, 1) == 1:
                token = item[1].decode('utf8')
                values[token] = struct.unpack('<f', item[2])[0]
    if len(values) < 31000 or '▁' not in values:
        raise ValueError('No tokenizer entries')
    with dest.open('wb') as fp:
        fp.write(struct.pack('>ii', 0x464d5431, int(bpe)))
        for token in sorted(tokens, key=tokens.get):
            data = token.encode('utf8')
            fp.write(struct.pack('>Hf', len(data), values.get(token, -1e9)))
            fp.write(data)


def assemble(out):
    with concurrent.futures.ThreadPoolExecutor(4) as workers:
        list(workers.map(cache_file, json.loads((HERE / 'sources.json').read_bytes())))
    assets = out / 'assets' / 'interpreter'
    assets.mkdir(exist_ok=True, parents=True)
    for lang in ('ja', 'en'):
        sub = assets / lang
        sub.mkdir(exist_ok=True)
        origin = CACHE / lang
        vocabulary(origin, sub / 'vocab.bin', lang == 'ja')
        shutil.copyfile(origin / 'encoder.onnx', sub / 'encoder.onnx')
        shutil.copyfile(origin / ('decoderFlat.onnx' if lang == 'en' else 'decoder.onnx'), sub / 'decoder.onnx')
    for name in ('ort-LICENSE', 'ort-ThirdPartyNotices.txt', 'ja/NOTICE.txt', 'ja/LICENSE.txt'):
        shutil.copyfile(CACHE / name, assets / name)
    shutil.copyfile(HERE / 'NOTICE', assets / 'NOTICE')
    with zipfile.ZipFile(CACHE / 'ort.aar') as source:
        source.extract('headers/onnxruntime_c_api.h', out)
        for abi in ('arm64-v8a', 'x86_64'):
            dest = out / 'lib' / abi
            dest.mkdir(exist_ok=True, parents=True)
            (dest / 'libonnxruntime.so').write_bytes(source.read('jni/' + abi + '/libonnxruntime.so'))
    print('Offline translation: verified 13 sources, two language pairs and two ABIs')


if __name__ == '__main__':
    CACHE = Path(os.environ.get('FIELD_TRANSLATION_CACHE') or (Path(os.environ.get('LOCALAPPDATA', Path.home())) / 'RayNeo-Field' / 'translation'))
    assemble(Path(sys.argv[1]))
