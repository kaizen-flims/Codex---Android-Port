"""Local-only runtime builds. Requires Android platform 35, build tools 35 and NDK r27c."""
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
from zipfile import ZipFile, ZIP_DEFLATED

root = Path(__file__).resolve().parent
os.chdir(root)
abi = sys.argv[1] if len(sys.argv) > 1 else 'arm64-v8a'
arch = {'arm64-v8a': 'arm64', 'x86_64': 'x86_64'}[abi]
sdk = Path(os.environ['ANDROID_HOME'])
ndk = Path(os.environ['ANDROID_NDK_HOME']) / 'toolchains/llvm/prebuilt/linux-x86_64/bin'
tools = Path(os.environ.get('BUILD_TOOLS', sdk / 'build-tools/35.0.0'))
jar = Path(os.environ.get('ANDROID_JAR', sdk / 'platforms/android-35/android.jar'))
out = root / 'build' / abi
cache = Path(os.environ.get('DEB_CACHE', out / 'cache')).resolve()
cache.mkdir(exist_ok=True, parents=True)
assets, classes, libs = [out / n for n in ['assets','classes','lib']]
for folder in [assets,classes,libs]:
    if folder.exists():
        shutil.rmtree(folder)
    folder.mkdir(parents=True)
run = subprocess.check_call
lock = root.parent / ('qemu-' + arch + '.json')
pins = json.loads(lock.read_text())
shutil.copy(lock, assets / 'runtime.json')
# Both architectures use the same plain-text US keymap from the matching QEMU data package.
pins['qemu-common'] = {
    'url': 'pool/main/q/qemu-common/qemu-common_1:11.1.4_aarch64.deb',
    'sha256': '0e20a962c928a179fb1e580fb1a66070397186e3d5e26e578c45088f0a6c8690',
    'files': {}
}


def fetch(item):
    name, data = item
    pkg = cache / (name + '.deb')
    if not pkg.exists():
        part = pkg.with_suffix('.part')
        run(['curl', '-fsSL', '--proto', '=https', '--proto-redir', '=https', '--retry', '3',
             'https://packages.termux.dev/apt/termux-main/' + data['url'], '-o', part])
        part.replace(pkg)
    with pkg.open('rb') as fh:
        if hashlib.file_digest(fh, 'sha256').hexdigest() != data['sha256']:
            raise ValueError('Unexpected ' + name + ' package. Review upstream version.')
    dest = out / 'packages' / name
    dest.parent.mkdir(parents=True, exist_ok=True)
    if dest.exists():
        shutil.rmtree(dest)
    run(['dpkg-deb', '-x', pkg, dest])
    prefix = dest / 'data/data/com.termux/files/usr'
    if name == 'qemu-common':
        shutil.copyfile(prefix / 'share/qemu/keymaps/en-us', assets / 'en-us')
    results = []
    for soname, file in data['files'].items():
        src = (prefix / file).resolve()
        if not src.is_relative_to(prefix) or not src.is_file():
            raise ValueError(str(src))
        target = 'libguest.so' if soname == 'qemu-system-aarch64' else 'libdep_' + soname + '.so'
        shutil.copyfile(src, libs / target)
        results.append(soname + ' ' + target)
    return results


with ThreadPoolExecutor(6) as pool:
    names = sorted(s for row in pool.map(fetch, pins.items()) for s in row)
(assets / 'libraries').write_text('\n'.join(names) + '\n')
run([ndk / 'clang', '--target=aarch64-none-elf', '-nostdlib', '-fuse-ld=lld',
     '-Wl,-Ttext=0x40080000,--oformat=binary', 'fixture.S', '-o', assets / 'fixture.bin'])
manifest = Path('AndroidManifest.xml')
if os.environ.get('DESKTOP_CI') == '1' and abi == 'x86_64':
    source = manifest.read_text()
    manifest = out / 'AndroidManifest.xml'
    manifest.write_text(source.replace('<application ', '<application android:debuggable="true" '))
run([tools / 'aapt2', 'link', '-I', jar, '--manifest', manifest, '-A', assets, '-o', out / 'stage.zip'])
run(['javac', '-encoding', 'UTF-8', '-source', '8', '-target', '8', '-bootclasspath',
     str(jar) + ':' + str(tools / 'core-lambda-stubs.jar'), '-d', classes, *Path('src').glob('*.java')])
run([tools / 'd8', '--min-api', '29', '--lib', jar, '--output', out / 'dex.zip', *classes.glob('**/*.class')])
with ZipFile(out / 'stage.zip', 'a', ZIP_DEFLATED) as apk, ZipFile(out / 'dex.zip') as dex:
    apk.writestr('classes.dex', dex.read('classes.dex'))
    for lib in sorted(libs.iterdir()):
        apk.write(lib, 'lib/' + abi + '/' + lib.name)
run([tools / 'zipalign', '-f', '-P', '16', '4', out / 'stage.zip', out / 'aligned.apk'])
key = root / 'build/lab.jks'
if not key.exists():
    run(['keytool','-genkeypair','-alias','lab','-keystore',key,'-storepass','android','-keypass','android',
         '-keyalg','RSA','-keysize','3072','-validity','3650','-dname','CN=Desktop Lab Development'])
result = out / 'DesktopLab-internal.apk'
run([tools / 'apksigner','sign','--ks',key,'--ks-pass','pass:android','--out',result,out / 'aligned.apk'])
run([tools / 'apksigner','verify','--verbose',result])
run([tools / 'zipalign','-c','-P','16','4',result])
print(result, result.stat().st_size, 'bytes')
