"""Verify and restore the private prepared build-input archive."""
from pathlib import Path
import hashlib
import json
import shutil
import sys
import zipfile

def main():
    root=Path(__file__).resolve().parent
    archive=Path(sys.argv[1]) if len(sys.argv)>1 else root/'build-inputs.zip'
    manifest=json.loads((root/'build-inputs.json').read_text())
    with zipfile.ZipFile(archive) as z:
        if set(z.namelist())!=set(manifest):raise RuntimeError('Archive contents differ from build-inputs.json')
        for name,expected in manifest.items():
            dest=(root/name).resolve()
            if root not in dest.parents:raise RuntimeError('Unsafe archive entry')
            digest=hashlib.sha256();size=0
            with z.open(name) as source:
                while block:=source.read(1024*1024):digest.update(block);size+=len(block)
            if digest.hexdigest()!=expected['sha256'] or size!=expected['bytes']:
                raise RuntimeError('Input checksum mismatch: '+name)
        for name in manifest:
            dest=root/name;dest.parent.mkdir(parents=True,exist_ok=True)
            with z.open(name) as source,dest.open('wb') as target:shutil.copyfileobj(source,target)
    print('Verified and restored',len(manifest),'build input files')

if __name__=='__main__':main()
