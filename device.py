import argparse
import json
from pathlib import Path
import re
import shlex
import subprocess
import time
from app_identity import APPLICATION_ID

ROOT = Path(__file__).resolve().parent
EVIDENCE = ROOT / 'evidence'
EVIDENCE.mkdir(exist_ok=True)
PKG = APPLICATION_ID

def root(command, binary=False, timeout=25, check=True):
    r = subprocess.run(['su', '-c', command], capture_output=True, timeout=timeout)
    if check and r.returncode:
        raise RuntimeError(r.stderr.decode(errors='replace') + r.stdout.decode(errors='replace'))
    return r.stdout if binary else r.stdout.decode(errors='replace')

def stop_collector(collector,path):
    """Stop the root logcat itself, even if su/timeout used another process."""
    path=str(Path(path).resolve())
    if not path.startswith(str(EVIDENCE.resolve())+'/'):
        raise ValueError('Collector output must be inside the evidence directory')
    code='''
import os,signal,sys
from pathlib import Path
for process in Path('/proc').iterdir():
    if not process.name.isdigit():continue
    try:
        executable=(process/'cmdline').read_bytes().split(b'\\0')[0]
        if executable not in (b'logcat',b'/system/bin/logcat'):continue
        if os.readlink(process/'fd/1')!=sys.argv[1]:continue
        os.kill(int(process.name),signal.SIGTERM)
    except OSError:pass
'''
    root('/data/data/com.termux/files/usr/bin/python -c '+shlex.quote(code)+' '+shlex.quote(path))
    try:collector.wait(timeout=3)
    except subprocess.TimeoutExpired:
        root('kill -TERM '+str(collector.pid),check=False,timeout=5)
        try:collector.wait(timeout=3)
        except subprocess.TimeoutExpired:pass

def screenshot(label):
    path = EVIDENCE / (label + '.png')
    path.write_bytes(root('screencap -p', binary=True))
    print(path)

def launch(label):
    with (EVIDENCE / (label + '.log')).open('wb') as output:
        collector = subprocess.Popen(['su', '-c', 'timeout 12 logcat -T 1 -v threadtime'], stdout=output, stderr=subprocess.STDOUT)
        root('am force-stop ' + PKG)
        print(root('am start -W -n ' + PKG + '/com.oplus.camera.Camera --ez oplusfix_diagnostics true'))
        time.sleep(6)
        screenshot(label)
        print('PID', root('pidof ' + PKG, check=False).strip())
        collector.wait(timeout=16)
    lines = (EVIDENCE / (label + '.log')).read_text(errors='replace').splitlines()
    selected = [l for l in lines if re.search(r'I OplusFix|E OplusFix: (?!\s+at)|E AndroidRuntime|Fatal signal', l)]
    print('\n'.join(selected[-75:]))

def send(action):
    code='from pathlib import Path;import os,sys;p=Path('+repr('/data/user/0/'+PKG+'/files/oplusfix-command.txt')+');p.parent.mkdir(exist_ok=True);s=p.parent.stat();p.write_text(sys.argv[1]);os.chown(p,s.st_uid,s.st_gid);os.chmod(p,0o600)'
    root('/data/data/com.termux/files/usr/bin/python -c '+shlex.quote(code)+' '+shlex.quote(action))
    time.sleep(1.2)
    code='from pathlib import Path;print(Path('+repr('/data/user/0/'+PKG+'/files/oplusfix-command.txt')+').exists())'
    if 'True' in root('/data/data/com.termux/files/usr/bin/python -c '+shlex.quote(code)):
        root('input keyevent KEYCODE_F12')
        time.sleep(.8)
    print(root('logcat -d -t 50 -s OplusFix'))

def tap(x,y):
    root(f'input -d 0 tap {int(x)} {int(y)}')

if __name__ == '__main__':
    p = argparse.ArgumentParser()
    p.add_argument('action', choices=['launch', 'screen', 'logs','command','tap'])
    p.add_argument('label')
    p.add_argument('extra',nargs='?')
    args = p.parse_args()
    if args.action == 'launch': launch(args.label)
    elif args.action == 'screen': screenshot(args.label)
    elif args.action == 'command':send(args.label)
    elif args.action == 'tap':tap(args.label,args.extra)
    else: print(root('logcat -d -t 150 -s AndroidRuntime OplusFix'))
