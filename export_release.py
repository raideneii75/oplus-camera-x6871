"""Stage reviewed source and private binary build inputs; never include signing keys."""
from pathlib import Path
import argparse
import hashlib
import json
import shutil
import zipfile

ROOT=Path(__file__).resolve().parent
DEST=ROOT/'publish'

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--source-only',action='store_true')
    parser.add_argument('--inputs-name',default='build-inputs.zip')
    args=parser.parse_args()
    if Path(args.inputs_name).name!=args.inputs_name or not args.inputs_name.endswith('.zip'):
        raise ValueError('Input archive must be a ZIP filename in the project directory')
    DEST.mkdir(exist_ok=True)
    source_names=['build.py','apk_zip.py','apk_identity.py','app_identity.py','PackageRewrite.java','get_tools.py','device.py','probe.py','restore_inputs.py',
                  'PortInspect.java','PortSearch.java','DexMerge.java','SmaliBuild.java',
                  'CameraInventory.java','sources.json','README.md','VALIDATION.md','RELEASE_NOTES.md','SHA256SUMS',
                  'export_release.py','verify_release_build.py','VIDEO_FIX_BUILD38.md','.gitignore','.gitattributes']
    for name in source_names:
        shutil.copy2(ROOT/name,DEST/name)
    validation=ROOT/'BUILD39_VALIDATION.json'
    if validation.is_file():shutil.copy2(validation,DEST/validation.name)
    for folder in ['java','port-config','checks']:
        shutil.copytree(ROOT/folder,DEST/folder,dirs_exist_ok=True,ignore=shutil.ignore_patterns('__pycache__','*.class'))
    helpers=ROOT/'compat-java'
    if not helpers.exists():helpers=ROOT.parent/'oplus_camera_fix/compat-java'
    shutil.copytree(helpers,DEST/'compat-java',dirs_exist_ok=True)
    for name in ['ConfigCompat.java','VideoCompat.java','WatermarkCompat.java','ZoomCompat.java','GalleryCompat.java']:
        (DEST/'compat-java'/name).unlink(missing_ok=True)
    if args.source_only:
        print('Updated source:',DEST)
        return
    binary=[]
    for name in ['backups/installed-camera1.apk','r8.jar']:binary.append(ROOT/name)
    for folder in ['host-dex','port-libs','tools']:
        binary.extend(p for p in (ROOT/folder).rglob('*') if p.is_file())
    manifest={str(p.relative_to(ROOT)):{'bytes':p.stat().st_size,'sha256':hashlib.sha256(p.read_bytes()).hexdigest()} for p in sorted(binary)}
    archive=ROOT/args.inputs_name
    if archive.exists():raise FileExistsError('Preserve existing input archives: '+str(archive))
    with zipfile.ZipFile(archive,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=3) as z:
        for p in sorted(binary):z.write(p,p.relative_to(ROOT))
    (DEST/'build-inputs.json').write_text(json.dumps(manifest,indent=2)+'\n')
    print('Source:',DEST)
    print('Input archive:',archive.name,archive.stat().st_size,'bytes')
    print('No keystores, credentials, raw logs, photographs, or videos are included.')

if __name__=='__main__':main()
