"""Verify the source files shipped with FramePick against the upstream Git blob IDs."""
import hashlib
import json
from pathlib import Path

root = Path(__file__).resolve().parents[1]
manifest = json.loads((root / 'docs/glass.json').read_text())
for path, expected in manifest['blobs'].items():
    data = (root / path).read_bytes()
    actual = hashlib.sha1(f'blob {len(data)}\0'.encode() + data).hexdigest()
    if actual != expected:
        raise SystemExit(f'{path} differs from upstream ({actual} vs {expected})')
    print(f'{Path(path).name}  OK')
print(manifest['repo'] + '/tree/' + manifest['revision'])
