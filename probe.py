"""Run a bounded camera exercise and retain media, process and capture evidence."""
import argparse
from pathlib import Path
import re
import shlex
import subprocess
import time
from device import EVIDENCE,PKG,root,screenshot,send,tap

MODES={'photo':0,'night':1,'portrait':2,'pro':4,'video':6,'slowmo':8,'hires':9,'text':11}
def media(since):
    return root('content query --uri content://media/external/file '
                '--projection _id:_display_name:_size:is_pending:width:height:_data '
                 '--where '+shlex.quote("relative_path='DCIM/Camera/' AND date_added>="+str(since))+' --sort "_id DESC"')
def require_camera():
    pid=root('pidof '+PKG,check=False).strip()
    activities=root('dumpsys activity activities')
    resumed=[line for line in activities.splitlines() if 'topResumedActivity=' in line]
    if not pid or not any(PKG+'/' in line for line in resumed):
        raise RuntimeError('Camera is not active; stopping the exercise')
    return pid
def main():
    p=argparse.ArgumentParser();p.add_argument('label');p.add_argument('mode',choices=MODES)
    p.add_argument('--shots',type=int,default=0);p.add_argument('--record',type=int,default=0)
    p.add_argument('--commands',nargs='*',default=[]);p.add_argument('--settle',type=int,default=5)
    p.add_argument('--switch-camera',action='store_true')
    p.add_argument('--camera',choices=['rear','front'],default='rear')
    a=p.parse_args();assert re.fullmatch(r'[A-Za-z0-9_-]+',a.label)
    since=int(time.time())-2
    before=set(re.findall(r'_id=(\d+)',media(since)))
    uid=re.search(r'uid:(\d+)',root('cmd package list packages -U '+PKG))[1]
    camera='1' if a.switch_camera or a.camera=='front' else '0'
    with (EVIDENCE/(a.label+'.log')).open('wb') as output:
        logger=f'echo OPLUSFIX_COLLECTOR_PID=$$; exec timeout 70 logcat -T 1 -v threadtime --uid={uid}'
        collector=subprocess.Popen(['su','-c','/system/bin/sh -c '+shlex.quote(logger)],stdout=output,stderr=subprocess.STDOUT)
        try:
            root('am force-stop '+PKG)
            print(root('am start -W -n '+PKG+'/com.oplus.camera.Camera '
                       '-a com.oplus.camera.action.SHORTCUT_TYPE_MENU --ez oplusfix_diagnostics true --ei android.intent.extras.CAMERA_FACING '+camera+' --ei mode '+str(MODES[a.mode])))
            time.sleep(a.settle)
            require_camera()
            opened=re.findall(r'openCameraDevice, cameraId: ([0-9]+)',(EVIDENCE/(a.label+'.log')).read_text(errors='replace'))
            if not opened or opened[-1]!=camera:
                raise RuntimeError('Unexpected active camera; expected '+camera+', opened '+str(opened[-1:]))
            for cmd in a.commands:send(cmd)
            screenshot(a.label+'_before')
            if a.record:
                try:
                    send('record-start');time.sleep(a.record)
                finally:send('record-stop')
            for i in range(a.shots):
                require_camera()
                tap(80,1700);time.sleep(.4);tap(540,2000);time.sleep(4)
            time.sleep(3)
            screenshot(a.label+'_after')
            print('PID',root('pidof '+PKG,check=False).strip())
            after=media(since)
            new=[l for l in after.splitlines() if (m:=re.search(r'_id=(\d+)',l)) and m[1] not in before]
            (EVIDENCE/(a.label+'_media.txt')).write_text('\n'.join(new)+'\n')
            print('\n'.join(new) or 'No new media')
        finally:
            # su becomes a root process, so the Termux UID cannot signal it.
            root('am force-stop '+PKG,check=False)
            with (EVIDENCE/(a.label+'.log')).open('r',errors='replace') as evidence:
                marker=re.search(r'OPLUSFIX_COLLECTOR_PID=(\d+)',evidence.read(256))
            if marker:root('kill -TERM '+marker[1],check=False,timeout=5)
            try:collector.wait(timeout=3)
            except subprocess.TimeoutExpired:
                if marker:root('kill -KILL '+marker[1],check=False,timeout=5)
    print('Evidence',EVIDENCE/(a.label+'.log'))
if __name__=='__main__':main()
