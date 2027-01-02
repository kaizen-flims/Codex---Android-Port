"""Cold start, verify real ARM instructions plus RFB on Android, rotate, then stop."""
import re
import subprocess
import time
import xml.etree.ElementTree as ET

pkg = 'io.kaizen.desktoplab'


def adb(*args):
    return subprocess.check_output(['adb', 'shell', *args], text=True, timeout=15).strip()


def view(label):
    path = '/data/local/tmp/lab-window.xml'
    adb('rm', '-f', path)
    adb('uiautomator', 'dump', path)
    doc = adb('cat', path)
    start, end = doc.find('<hierarchy'), doc.find('</hierarchy>')
    if start < 0 or end < start:
        raise ValueError('Cannot read Android view hierarchy')
    tree = ET.fromstring(doc[start:end + len('</hierarchy>')])
    return next((node for node in tree.iter('node') if node.get('text') == label), None)


def tap(label):
    node = view(label)
    if node is None:
        raise ValueError('Missing: ' + label)
    l,t,r,b = map(int, re.findall(r'\d+', node.get('bounds')))
    adb('input','tap',str((l+r)//2),str((t+b)//2))


adb('pm','grant',pkg,'android.permission.POST_NOTIFICATIONS')
adb('am','start','-W','-n',pkg+'/.Desktop')
time.sleep(2)
tap('Test runtime')
for _ in range(45):
    if 'ARM64 CPU and display passed' in adb('logcat','-d','-s','DesktopLab:I'):
        break
    time.sleep(1)
else:
    raise TimeoutError('Guest did not run or display did not connect')
def guest_pid():
    for line in adb('ps','-A','-o','PID,ARGS').splitlines():
        if 'libguest.so -machine virt' in line: return line.split()[0]
    return None
pid = guest_pid()
assert pid
for orientation in ['1','0']:
    adb('wm','user-rotation','lock',orientation)
    time.sleep(2)
    node = view('ARM64 CPU and display passed')
    assert node is not None
    assert guest_pid() == pid
    print('PASS rotation', orientation)
tap('Stop')
time.sleep(2)
assert view('Test runtime') is not None
assert guest_pid() is None
print('PASS ARM64 instructions, Android display transport, rotation and stop')
