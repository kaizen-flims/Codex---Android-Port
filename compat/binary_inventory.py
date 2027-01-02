#!/usr/bin/env python3
"""Read-only desktop binary inventory. Never extracts or launches vendor code."""
import argparse
import hashlib
import json
from pathlib import Path
import struct
import subprocess
import sys

MACH = {b'\xcf\xfa\xed\xfe', b'\xfe\xed\xfa\xcf', b'\xce\xfa\xed\xfe', b'\xfe\xed\xfa\xce', b'\xca\xfe\xba\xbe', b'\xbe\xba\xfe\xca', b'\xca\xfe\xba\xbf', b'\xbf\xba\xfe\xca'}


def classify(path):
    with path.open('rb') as file:
        magic = file.read(4)
        if magic in MACH:
            return 'Mach-O candidate'
        if magic == b'\x7fELF':
            return 'ELF'
        if magic[:2] == b'MZ':
            file.seek(0x3c)
            offset = file.read(4)
            if len(offset) == 4:
                file.seek(struct.unpack('<I', offset)[0])
                if file.read(4) == b'PE\0\0':
                    return 'PE'
    return None


def digest(path):
    with path.open('rb') as file:
        h = hashlib.sha256()
        for block in iter(lambda: file.read(1024 * 1024), b''):
            h.update(block)
        return h.hexdigest()


def run(tool, args, path):
    try:
        result = subprocess.run([str(tool), *args, str(path)], capture_output=True, text=True, errors='replace', timeout=60)
    except (OSError, subprocess.TimeoutExpired) as error:
        return {'error': str(error)}
    if result.returncode:
        return {'error': result.stderr.strip() or f'exit {result.returncode}'}
    return {'output': result.stdout.replace(str(path), path.name)}


def inventory(root, llvm_bin):
    root = root.resolve(strict=True)
    if root.is_file():
        paths = [root]
    elif root.is_dir():
        paths = sorted(p for p in root.rglob('*') if not p.is_symlink() and p.is_file() and p.resolve().is_relative_to(root))
    else:
        raise ValueError('Expected a regular binary or extracted application directory')
    result = []
    for path in paths:
        kind = classify(path)
        if kind is None:
            continue
        if kind == 'Mach-O candidate':
            details = run(llvm_bin / 'llvm-objdump', ['--macho', '--universal-headers', '--private-headers', '--dylibs-used'], path)
        elif kind == 'PE':
            details = run(llvm_bin / 'llvm-readobj', ['--file-headers', '--coff-imports'], path)
        else:
            details = run(llvm_bin / 'llvm-readobj', ['--file-headers', '--needed-libs'], path)
        if kind == 'Mach-O candidate' and 'error' in details:
            # FAT Mach-O magic is shared with Java class files; let LLVM validate.
            if path.suffix == '.class':
                continue
        result.append({'file': path.name if root.is_file() else str(path.relative_to(root)), 'format': kind, 'size': path.stat().st_size, 'sha256': digest(path), 'loader_details': details})
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('path', type=Path, help='A legitimately obtained executable, or extracted .app/Windows application directory')
    parser.add_argument('--llvm-bin', type=Path, required=True, help='Directory containing llvm-objdump and llvm-readobj')
    args = parser.parse_args()
    if args.path.suffix.lower() in {'.dmg', '.msix', '.msixbundle', '.zip'} and args.path.is_file():
        parser.error('Supply the executable or an already extracted application directory; this tool does not unpack installers.')
    try:
        result = inventory(args.path, args.llvm_bin.resolve())
    except (OSError, ValueError) as error:
        parser.error(str(error))
    print(json.dumps({'executables': result}, indent=2))
    return 0 if result and all('error' not in row['loader_details'] for row in result) else 1


if __name__ == '__main__':
    sys.exit(main())
