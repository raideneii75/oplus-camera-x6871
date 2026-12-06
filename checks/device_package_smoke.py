"""Exercise fresh-package photo saving, native gallery handoff and reopening.

Requires root and camera/microphone/media permissions. Evidence and personal
media remain on the device. Does not clear or migrate either app's data.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shlex
import subprocess
import sys
import time

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
from device import PKG, root, stop_collector
from probe import media


def run(label):
    out = ROOT / 'evidence'
    out.mkdir(exist_ok=True)
    target, log = out / (label + '.json'), out / (label + '.log')
    if target.exists() or log.exists():
        raise FileExistsError('Use a new evidence label')
    apk = ROOT / 'OplusCamera_NordCE6Lite_X6871.apk'
    digest = hashlib.file_digest(apk.open('rb'), 'sha256').hexdigest()
    report = {'package': PKG, 'label': label, 'apk_sha256': digest, 'started': time.time(),
              'photos': [], 'passed': False}

    def save():
        target.write_text(json.dumps(report, indent=2) + '\n')

    def text():
        return log.read_text(errors='replace')

    def command(action, settle=1):
        start = len(text())
        code = ('import os,sys;from pathlib import Path;p=Path(sys.argv[1]);s=p.parent.stat();'
                'p.write_text(sys.argv[2]);os.chown(p,s.st_uid,s.st_gid);os.chmod(p,0o600)')
        root('/data/data/com.termux/files/usr/bin/python -c ' + shlex.quote(code) + ' ' +
             shlex.quote('/data/user/0/' + PKG + '/files/oplusfix-command.txt') + ' ' + shlex.quote(action))
        for _ in range(60):
            section = text()[start:]
            if 'Diagnostic ' + action + ' result=' in section:
                time.sleep(settle)
                return section
            if 'FATAL EXCEPTION' in section or 'Camera diagnostic failed' in section:
                raise RuntimeError('Camera command failed: ' + action)
            time.sleep(.2)
        raise TimeoutError('No camera acknowledgement: ' + action)

    def launch(facing):
        root('am force-stop ' + PKG)
        root('am start -W --display 0 -f 0x10008000 -n ' + PKG + '/com.oplus.camera.Camera '
             '-a ' + PKG + '.action.SHORTCUT_TYPE_MENU --ez oplusfix_diagnostics true '
             '--ei android.intent.extras.CAMERA_FACING ' + str(facing) + ' --ei mode 0')
        time.sleep(5)
        state = command('feature-state')
        assert 'camera=' + str(facing) in state, state
        assert root('pidof ' + PKG, check=False).strip(), 'Camera exited'
        command('live-off')

    def capture(facing):
        since = int(time.time()) - 1
        before = set(re.findall(r'_id=(\d+)', media(since)))
        command('capture', 5)
        rows = []
        for _ in range(10):
            rows = [line for line in media(since).splitlines()
                    if (match := re.search(r'_id=(\d+)', line)) and match[1] not in before and '.jpg' in line.lower()]
            if rows and all('is_pending=0' in row for row in rows):
                break
            time.sleep(1)
        assert len(rows) == 1 and 'is_pending=0' in rows[0], rows
        path = re.search(r'_data=(.+)$', rows[0])[1]
        report['photos'].append({'facing': facing, 'file': path, 'media_row': rows[0]})
        save()

    uid = re.search(r'uid:(\d+)', root('cmd package list packages -U ' + PKG))[1]
    with log.open('wb') as output:
        collector = subprocess.Popen(['su', '-c', 'logcat -T 1 -v threadtime --uid=' + uid],
                                     stdout=output, stderr=subprocess.STDOUT)
        try:
            launch(0)
            capture('rear')
            command('thumbnail', 3)
            resumed = [line.strip() for line in root('dumpsys activity activities').splitlines()
                       if 'topResumedActivity=' in line]
            assert any('com.gallery20/.app.photo.ExternalPhotoPageActivity' in line for line in resumed), resumed
            report['native_gallery_opened'] = True
            root('input -d 0 keyevent KEYCODE_BACK')
            time.sleep(2)
            command('state')
            report['gallery_returned_to_camera'] = True
            launch(1)
            capture('front')
            pid = root('pidof ' + PKG).strip()
            root('input -d 0 keyevent KEYCODE_BACK')
            time.sleep(1)
            root('am start -W --display 0 -n ' + PKG + '/com.oplus.camera.Camera --ez oplusfix_diagnostics true')
            time.sleep(3)
            command('state')
            report['back_reopen_same_process'] = root('pidof ' + PKG).strip() == pid
            assert report['back_reopen_same_process']
            report['device_flow_passed'] = True
        except Exception as error:
            report['error'] = str(error)
        finally:
            root('am force-stop ' + PKG, check=False)
            stop_collector(collector, log)
            report['camera_stopped'] = not root('pidof ' + PKG, check=False).strip()
            report['fatal'] = [line for line in text().splitlines()
                               if 'FATAL EXCEPTION' in line or 'E AndroidRuntime:' in line or 'Fatal signal' in line]
            save()
    for photo in report['photos']:
        try:
            result = subprocess.run(['ffprobe', '-v', 'error', '-show_streams', '-of', 'json', photo['file']],
                                    capture_output=True, text=True, check=True, timeout=20)
            stream = json.loads(result.stdout)['streams'][0]
            assert stream['codec_name'] == 'mjpeg' and stream['width'] > 0 and stream['height'] > 0
            decode = subprocess.run(['ffmpeg', '-v', 'error', '-threads', '2', '-i', photo['file'],
                                     '-frames:v', '1', '-f', 'null', '-'], capture_output=True, text=True, timeout=30)
            assert decode.returncode == 0, decode.stderr
            photo.update(width=stream['width'], height=stream['height'], decode_ok=True)
        except Exception as error:
            photo['analysis_error'] = str(error)
    installed = root('pm path ' + PKG).strip().splitlines()[0].removeprefix('package:')
    report['installed_apk_sha256'] = root('sha256sum ' + shlex.quote(installed)).split()[0]
    report['apk_matches'] = digest == report['installed_apk_sha256'] == hashlib.file_digest(apk.open('rb'), 'sha256').hexdigest()
    report['passed'] = bool(report.get('device_flow_passed') and not report['fatal'] and report['camera_stopped']
                            and report['apk_matches'] and len(report['photos']) == 2
                            and all(photo.get('decode_ok') for photo in report['photos']))
    report['completed'] = time.time()
    save()
    print(json.dumps({key: report.get(key) for key in ['package', 'passed', 'error', 'fatal', 'apk_matches']}, indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('label')
    args = parser.parse_args()
    assert re.fullmatch('[A-Za-z0-9_-]+', args.label)
    run(args.label)
