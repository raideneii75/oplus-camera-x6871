"""Bounded rooted-device check of the native zoom controls with 1080p30 EIS."""
import argparse
import contextlib
import io
import json
from pathlib import Path
import re
import shlex
import subprocess
import sys
import time

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from device import EVIDENCE, PKG, root, screenshot, send, stop_collector
from probe import media, require_camera

parser = argparse.ArgumentParser()
parser.add_argument('label')
parser.add_argument('--record', action='store_true')
parser.add_argument('--inspect-only', action='store_true')
parser.add_argument('--expect-zoom', action='store_true')
args = parser.parse_args()
if not re.fullmatch(r'[A-Za-z0-9_-]+', args.label):
    raise ValueError('Use a simple evidence label')
path = EVIDENCE / (args.label + '.log')
checks = EVIDENCE / (args.label + '_checks.json')
if path.exists() or checks.exists():
    raise FileExistsError('Use a fresh label to preserve earlier evidence')
uid = re.search(r'uid:(\d+)', root('cmd package list packages -U ' + PKG))[1]
report = {'label': args.label, 'passed': False, 'restored': False}
initial = None
recording = False
since = int(time.time()) - 2


def command(action):
    require_camera()
    with contextlib.redirect_stdout(io.StringIO()):
        send(action)


def state():
    command('state')
    text = path.read_text(errors='replace')
    values = re.findall(r'Camera state: mode=(\S+) size=(\S+) fps=(\d+) eis=(\S+) recording=(\w+)', text)
    if not values:
        raise AssertionError('No diagnostic state received')
    mode, size, fps, eis, active = values[-1]
    return {'mode': mode, 'size': size, 'fps': int(fps), 'eis': eis, 'recording': active == 'true'}


with path.open('wb') as output:
    collector = subprocess.Popen(['su', '-c', 'timeout 100 logcat -T 1 -v threadtime --uid=' + uid],
                                 stdout=output, stderr=subprocess.STDOUT)
    try:
        root('am force-stop ' + PKG)
        root('am start -W -n ' + PKG + '/com.oplus.camera.Camera '
             '-a '+PKG+'.action.SHORTCUT_TYPE_MENU --ez oplusfix_diagnostics true '
             '--ei android.intent.extras.CAMERA_FACING 0 --ei mode 6')
        time.sleep(4)
        initial = state()
        report['initial'] = initial
        if initial['size'] not in ('video_size_1080p', 'video_size_4kuhd') or initial['fps'] not in (30, 60) or initial['eis'] not in ('on', 'off'):
            raise AssertionError('Initial settings cannot be restored by this bounded probe')
        for action in ('eis-off', 'size1080', 'fps30', 'eis-on', 'zoom-1'):
            command(action)
        report['stabilized'] = state()
        assert report['stabilized'] == {'mode': 'commonVideo', 'size': 'video_size_1080p', 'fps': 30, 'eis': 'on', 'recording': False}, report['stabilized']
        screenshot(args.label + '_stabilized')
        report['phase_start'] = path.stat().st_size
        if not args.inspect_only:
            if args.record:
                command('record-start')
                recording = True
                report['recording_state'] = state()
                assert report['recording_state']['recording'] and report['recording_state']['eis'] == 'on'
            root('input -d 0 tap 587 1770')
            time.sleep(.8)
            command('zoom-state')
            screenshot(args.label + '_button2')
            command('zoom-1')
            time.sleep(.4)
            dex = EVIDENCE / 'gesture-dex/classes.dex'
            if not dex.is_file():
                raise FileNotFoundError('Compile evidence/GestureProbe.java before gesture checks')
            report['injector'] = root('CLASSPATH=' + shlex.quote(str(dex))
                                      + ' app_process /system/bin GestureProbe 360 1770 1600').strip()
            command('zoom-state')
            screenshot(args.label + '_dragged')
            if recording:
                command('record-stop')
                recording = False
                time.sleep(1)
                report['media'] = media(since)
            report['after'] = state()
            assert report['after']['eis'] == 'on' and report['after']['fps'] == 30
        report['phase_end'] = path.stat().st_size
    finally:
        try:
            if recording:
                command('record-stop')
            if initial is not None and initial['size'] in ('video_size_1080p', 'video_size_4kuhd') and initial['fps'] in (30, 60) and initial['eis'] in ('on', 'off'):
                for action in ('zoom-1', 'eis-off', 'size4k' if initial['size'] == 'video_size_4kuhd' else 'size1080',
                               'fps' + str(initial['fps']), 'eis-' + initial['eis']):
                    command(action)
                report['restore_state'] = state()
                report['restored'] = report['restore_state'] == initial
        finally:
            root('am force-stop ' + PKG, check=False)
            stop_collector(collector, path)
            checks.write_text(json.dumps(report, indent=2) + '\n')

text = path.read_bytes()[report['phase_start']:report['phase_end']].decode(errors='replace')
crops = re.findall(r'Smooth zoom sensor:.*?requestCrop=(Rect\(.*?\)) resultCrop=(Rect\(.*?\))', text)
report.update(sensor_pairs=len(crops), sensor_matching=sum(a == b for a, b in crops),
              sensor_distinct=len(set(crops)),
              holds=re.findall(r'Zoom dial hold: elapsedMs=(\d+) expanded=(\w+)', text),
              gestures=re.findall(r'Direct zoom gesture: (.*)', text),
              button_settled=re.findall(r'Smooth zoom settled: target=2\.0 actual=2\.0[^\n]*', text),
              button_state=re.findall(r'Diagnostic zoom-state result=[^\n]* zoom=([0-9.]+)', text),
              stabilization_audits=re.findall(r'Video request audit:[^\n]*antiVideo=\[1\][^\n]*resultAnti=\[1\]', text),
              fatal=bool(re.search(r'FATAL EXCEPTION|Fatal signal', text)))
report['passed'] = report['restored'] and not report['fatal']
if args.expect_zoom:
    report['passed'] = (report['passed'] and bool(report['button_state']) and report['button_state'][0] == '2.0'
                        and any(value == 'true' for _, value in report['holds'])
                        and any('dragging=true' in value and 'maxError=0.0' in value for value in report['gestures'])
                        and report['sensor_distinct'] > 3 and bool(report['stabilization_audits']))
checks.write_text(json.dumps(report, indent=2) + '\n')
print(json.dumps({key: value for key, value in report.items() if key != 'stabilization_audits'}, indent=2))
print('Matching EIS request/result audits:', len(report['stabilization_audits']))
assert report['passed'], 'See the saved checks and local log for the failed condition'
