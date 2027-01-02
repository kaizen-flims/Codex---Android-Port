"""Boot a disposable offline guest in the x86_64 debug build. No file uploads."""
from pathlib import Path
import subprocess
import time
import smoke

adb = smoke.adb
pkg = smoke.pkg
guest = Path(__file__).resolve().parents[1] / 'guest' / 'build'
adb('run-as',pkg,'mkdir','-p','no_backup/guest')
for item in ['Image','initrd','root.ext4']:
    path = guest / item
    print('Transferring', item, flush=True)
    with path.open('rb') as source:
        subprocess.run(['adb','shell','-T','run-as',pkg,'dd',f'of=no_backup/guest/{item}','bs=131072'],
                       stdin=source,timeout=480,check=True)
    length = int(adb('run-as',pkg,'stat','-c','%s','no_backup/guest/'+item))
    assert length == path.stat().st_size, (item, length)
adb('logcat','-c')
smoke.tap('Boot guest')
last = ''
for attempt in range(300):
    lines = adb('logcat','-d','-s','DesktopLab:I')
    if last != lines:
        print(lines[len(last):] if lines.startswith(last) else lines, flush=True)
        last = lines
    if 'Desktop window open' in lines:
        break
    if any(reason in lines for reason in ('failed','Guest exited','timed out')):
        raise RuntimeError('Linux launch failed')
    time.sleep(4)
else:
    raise TimeoutError('Timed out waiting on the desktop renderer')
pid = smoke.guest_pid()
assert pid
for orientation in ['1','0']:
    adb('wm','user-rotation','lock',orientation)
    time.sleep(3)
    assert smoke.guest_pid() == pid
    assert smoke.view('Desktop window open') is not None
    print('PASS desktop rotation', orientation)
smoke.tap('Stop')
time.sleep(3)
assert smoke.guest_pid() is None
print('PASS vendor desktop in Android emulator')
