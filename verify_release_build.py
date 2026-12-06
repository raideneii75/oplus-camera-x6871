"""Rebuild the staged source with no dependency on the previous project directory."""
from pathlib import Path
import argparse
import hashlib
import json
import os
import shutil
import subprocess
import sys
import tempfile

ROOT=Path(__file__).resolve().parent
DEST=ROOT/'publish'

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--inputs',type=Path,default=ROOT/'build-inputs.zip')
    parser.add_argument('--source',type=Path,default=DEST)
    parser.add_argument('--report',type=Path)
    args=parser.parse_args()
    if args.report and args.report.exists():raise FileExistsError('Use a new verification report')
    source=args.source.resolve()
    files=subprocess.check_output(['git','ls-files','-z'],cwd=source).decode().split('\0')
    clean=Path(tempfile.mkdtemp(prefix='x6871-build39-clean-',dir='/data/data/com.termux/files/usr/tmp/opencode'))
    for name in filter(None,files):
        target=clean/name;target.parent.mkdir(parents=True,exist_ok=True)
        shutil.copy2(source/name,target)
    env=os.environ.copy()
    key=ROOT.parent/'oplus_camera_fix/direct-zoom-test.jks'
    if 'CAMERA_KEYSTORE' not in env and key.is_file():env['CAMERA_KEYSTORE']=str(key)
    subprocess.run([sys.executable,'-u','restore_inputs.py',str(args.inputs.resolve())],cwd=clean,env=env,check=True)
    subprocess.run([sys.executable,'-u','build.py'],cwd=clean,env=env,check=True)
    name='OplusCamera_NordCE6Lite_X6871.apk'
    original=hashlib.sha256((ROOT/name).read_bytes()).hexdigest()
    rebuilt=hashlib.sha256((clean/name).read_bytes()).hexdigest()
    print('Tested APK:',original)
    print('Source rebuild:',rebuilt)
    if original!=rebuilt:raise RuntimeError('Staged source does not reproduce the tested APK')
    if args.report:args.report.write_text(json.dumps({'passed':True,'tested_sha256':original,'rebuilt_sha256':rebuilt,'clean_build_directory':str(clean),'inputs_archive':args.inputs.name},indent=2)+'\n')
    print('Source rebuild matches the tested APK byte for byte')

if __name__=='__main__':main()
