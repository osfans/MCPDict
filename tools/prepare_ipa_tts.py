#!/usr/bin/env python3
"""Prepare the pinned upstream IPA-TTS bundle for an offline Android build."""

import argparse
from pathlib import Path
import subprocess
import sys

UPSTREAM_URL = 'https://github.com/ghehyoein/mcpdict-ipa-tts'
REVISION = 'be947e043bec233c389aeca8e799d72ed5ca42af'
PROJECT = Path(__file__).resolve().parents[1]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('upstream', type=Path, help='local checkout of ghehyoein/mcpdict-ipa-tts')
    parser.add_argument('--fetch', action='store_true', help='fetch the pinned revision into the supplied path')
    args = parser.parse_args()
    upstream = args.upstream.resolve()
    if args.fetch:
        upstream.mkdir(parents=True, exist_ok=False)
        subprocess.run(['git', 'init', str(upstream)], check=True)
        subprocess.run(['git', '-C', str(upstream), 'fetch', '--depth=1', UPSTREAM_URL, REVISION], check=True)
        subprocess.run(['git', '-C', str(upstream), 'checkout', '--detach', 'FETCH_HEAD'], check=True)
    revision = subprocess.check_output(['git', '-C', str(upstream), 'rev-parse', 'HEAD'], text=True).strip()
    if revision != REVISION:
        parser.error(f'Use mcpdict-ipa-tts at {REVISION}')
    if subprocess.check_output(['git', '-C', str(upstream), 'status', '--porcelain', '-uno']):
        parser.error('Use the unmodified upstream source and model files')

    sys.path.insert(0, str(upstream / 'dev'))
    from build_html import resources

    bundle = resources(dictionary=True)
    destination = PROJECT / 'app/src/main/assets/ipa_tts/engine'
    destination.mkdir(parents=True, exist_ok=True)
    output_names = {'source': 'source.zip', 'licenses': 'LICENSES.txt'}
    for name, contents in bundle.items():
        (destination / output_names.get(name, name)).write_bytes(contents)
    license_path = destination / 'LICENSES.txt'
    with license_path.open('ab') as notices:
        notices.write(
            f'\n\nIPA speech source and build scripts: {UPSTREAM_URL}/tree/{REVISION}\n'
            'Models: IPA2Tract-Lite and Tract2Vox-Lite, from VoxFigura.\n'.encode('utf-8')
        )
    print(f'{len(bundle)} files prepared in {destination}')


if __name__ == '__main__':
    main()
