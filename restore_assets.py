"""Recover the bundled native runtime and voice assets from the original release."""
import argparse
from hashlib import sha256
from pathlib import Path
import tempfile
import urllib.request
import shutil
import zipfile

ROOT = Path(__file__).resolve().parent
NAME = 'SayLess-0.4.0.apk'
URL = 'https://github.com/Lyhlii/SayLess/releases/download/v0.4.0/' + NAME
DIGEST = '20dbe8cb3da38de533b1a479d45c0894f8624179cce32b26445ca6c8e4b3b78e'
SIZE = 117731305
ENTRIES = (
    'assets/demo/voice-demo.mp3',
    'assets/models/asr/model.int8.onnx', 'assets/models/asr/tokens.txt',
    'assets/models/tts/date.fst', 'assets/models/tts/lexicon.txt',
    'assets/models/tts/number.fst', 'assets/models/tts/phone.fst',
    'assets/models/tts/tokens.txt', 'assets/models/tts/zh_CN-xiao_ya-medium.onnx',
    'lib/arm64-v8a/libonnxruntime.so', 'lib/arm64-v8a/libsherpa-onnx-jni.so',
)

def extract(source):
    digest = sha256()
    if source.stat().st_size != SIZE:
        raise ValueError(f'Expected the original {NAME} ({SIZE} bytes)')
    with source.open('rb') as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b''):
            digest.update(chunk)
        if digest.hexdigest() != DIGEST:
            raise ValueError('Wrong APK. SHA-256 does not match the published 0.4.0 release.')
        f.seek(0)
        with zipfile.ZipFile(f) as z:
            for name in ENTRIES:
                dest = ROOT / 'android' / name
                dest.parent.mkdir(parents=True, exist_ok=True)
                with z.open(name) as src, dest.open('wb') as out:
                    shutil.copyfileobj(src, out)
                print(name, dest.stat().st_size)
    print('Verified and restored', len(ENTRIES), 'files. No Java bytecode was copied.')

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apk', type=Path, help='Use a local copy of the exact signed 0.4.0 APK')
    args = parser.parse_args()
    if args.apk:
        extract(args.apk)
    else:
        with tempfile.TemporaryDirectory() as d:
            src = Path(d) / NAME
            print('Downloading', URL, flush=True)
            with urllib.request.urlopen(URL, timeout=180) as response, src.open('wb') as out:
                if not response.url.startswith('https://'):
                    raise ValueError('Expected HTTPS')
                shutil.copyfileobj(response, out)
            extract(src)

if __name__ == '__main__':
    main()
