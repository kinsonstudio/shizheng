"""Reproduce the bundled Android runtime from pinned Maven Central/PyPI files."""
from pathlib import Path
import argparse, hashlib, io, stat, urllib.request, zipfile, shutil

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / 'app/src/main'
BASE = 'https://repo.maven.apache.org/maven2/io/github/junkfood02/youtubedl-android'
PACKAGES = {
    'library.aar': (f'{BASE}/library/0.18.1/library-0.18.1.aar',
                    '579b5fb480892b1abc2b218c2089699d52759cc8d7ba256bf876453f0365faef'),
    'ffmpeg.aar': (f'{BASE}/ffmpeg/0.18.1/ffmpeg-0.18.1.aar',
                   '0a87ffa6cf912b0fe76c1a99b9107f543ee2f247935fae2c71f0822eb7bc5f49'),
    'ytdlp.whl': ('https://files.pythonhosted.org/packages/c8/b0/648ddb4e9c0a03af66f85e363f8034def1ca281c48e73118238e00676299/yt_dlp-2026.12.12-py3-none-any.whl',
                  '76b13e5485f34841bf10807be1103bb9d8e0551c0aef9aedbfd0e8eb69d9d974'),
    'ejs.whl': ('https://files.pythonhosted.org/packages/96/5b/283da7401a1450e3da44781dc95c6877ffb66769094e4cccf2a3f5443a66/yt_dlp_ejs-0.9.0-py3-none-any.whl',
                '26645e3c6ef8cf9fe1ecd99fbbc56c4e2571ee00d0e405bf042b8ceeed55659b'),
}
ABIS = ('arm64-v8a', 'armeabi-v7a', 'x86_64', 'x86')
def provision(cache, abis):
    cache.mkdir(parents=True, exist_ok=True)
    dest = MAIN / 'assets/engine'
    dest.mkdir(parents=True, exist_ok=True)
    for name, (url, expected) in PACKAGES.items():
        path = cache / name
        if not path.exists():
            print('Fetching', name)
            tmp = path.with_suffix('.partial')
            with urllib.request.urlopen(url, timeout=150) as src, tmp.open('wb') as out:
                shutil.copyfileobj(src, out)
            tmp.replace(path)
        if hashlib.sha256(path.read_bytes()).hexdigest() != expected:
            raise SystemExit(f'Checksum mismatch: {path}')
        print('Verified', name)
        if name.endswith('.whl'):
            shutil.copyfile(path, dest / name)
            continue
        with zipfile.ZipFile(path) as archive:
            for abi in abis:
                folder = MAIN / 'jniLibs' / abi
                folder.mkdir(parents=True, exist_ok=True)
                for filename in archive.namelist():
                    if not (filename.startswith(f'jni/{abi}/') and filename.endswith('.so')):
                        continue
                    file = folder / Path(filename).name
                    file.write_bytes(archive.read(filename))
                    if file.name.endswith('.zip.so'):
                        # java.util.zip cannot read Unix symlink flags. Preserve names separately.
                        with zipfile.ZipFile(file, 'a') as z:
                            links = '\n'.join(i.filename for i in z.infolist()
                                              if stat.S_ISLNK(i.external_attr >> 16))
                            z.writestr(zipfile.ZipInfo('framepick.links'), links.encode())
if __name__ == '__main__':
    cli = argparse.ArgumentParser()
    cli.add_argument('--cache', type=Path, default=ROOT / 'build/runtime-archives')
    cli.add_argument('--abis', nargs='+', choices=ABIS, default=['arm64-v8a'])
    args = cli.parse_args()
    provision(args.cache, args.abis)
