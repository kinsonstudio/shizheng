"""Build a self-contained /shizheng/ directory from a signed release APK."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[1]
WEB = ROOT / 'web'
ORIGIN = 'https://kinsonstudio.xyz/shizheng/'
SIGNER = 'bf57a7a30e544cc55675476219d134d975bdde775077c5c754fc28f485cca5e9'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('apk', type=Path)
    parser.add_argument('--out', type=Path, default=ROOT / 'build' / 'shizheng')
    parser.add_argument('--build-tools', type=Path, required=True)
    args = parser.parse_args()
    out = args.out
    if out.exists() and any(out.iterdir()):
        parser.error('Choose a fresh output directory.')
    gradle = (ROOT / 'app' / 'build.gradle').read_text(encoding='utf-8')
    name = re.search(r"versionName '(\d+\.\d+\.\d+)'", gradle)[1]
    code = int(re.search(r"versionCode (\d+)", gradle)[1])
    package = re.search(r"applicationId '([\w.]+)'", gradle)[1]

    def run(command, *flags):
        return subprocess.check_output(
            [args.build_tools / command, *flags, args.apk], text=True
        )

    cert = run('apksigner', 'verify', '--print-certs')
    if re.findall(r'Signer #\d+ certificate SHA-256 digest: (\w+)', cert) != [SIGNER]:
        parser.error('The signer differs from the installed release.')
    info = run('aapt', 'dump', 'badging')
    expected = f"package: name='{package}' versionCode='{code}' versionName='{name}'"
    if (not info.startswith(expected) or "native-code: 'arm64-v8a'" not in info.splitlines()
            or 'application-debuggable' in info):
        parser.error('Expected a non-debuggable arm64-v8a APK matching app/build.gradle.')
    size = args.apk.stat().st_size
    if not 0 < size <= 512 * 1024 * 1024:
        parser.error('Invalid APK size.')
    with args.apk.open('rb') as apk:
        digest = hashlib.file_digest(apk, 'sha256').hexdigest()
    filename = f'shizheng-v{name}-arm64-v8a.apk'
    manifest = dict(packageName=package, versionName=name, versionCode=code,
                    apkUrl=ORIGIN + filename, size=size, sha256=digest,
                    notes=(WEB / 'release-notes.md').read_text(encoding='utf-8').strip())
    data = json.dumps(manifest, ensure_ascii=False, indent=2) + '\n'
    if len(data.encode()) > 65536 or len(manifest['notes']) > 12000:
        parser.error('Release notes exceed the client limit.')
    html = (WEB / 'index.html').read_text(encoding='utf-8')
    for key, value in dict(VERSION=name, FILE=filename, SHA256=digest,
                           SIZE=f'{size / 1048576:.1f}').items():
        html = html.replace('{{' + key + '}}', value)
    if '{{' in html:
        parser.error('Unknown HTML placeholder.')
    out.mkdir(parents=True, exist_ok=True)
    for image in ('home.webp', 'home-en.webp', 'home-hant.webp', 'lake.webp', 'coast.webp'):
        shutil.copyfile(WEB / image, out / image)
    shutil.copyfile(ROOT / 'docs/images/icon.svg', out / 'icon.svg')
    shutil.copyfile(args.apk, out / filename)
    (out / 'index.html').write_text(html, encoding='utf-8')
    (out / 'update.json').write_text(data, encoding='utf-8')
    print(manifest['apkUrl'], size, digest)


if __name__ == '__main__':
    main()
