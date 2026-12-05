from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import urllib.request

root=Path(__file__).resolve().parent/'tools'
root.mkdir(exist_ok=True)
google='https://dl.google.com/dl/android/maven2/'
maven='https://repo.maven.apache.org/maven2/'
paths=[(google,f'com/android/tools/smali/{name}/3.0.9/{name}-3.0.9.jar')
       for name in ['smali','smali-dexlib2','smali-util','smali-baksmali']]
paths += [(maven,p) for p in [
 'org/antlr/antlr/3.5.2/antlr-3.5.2.jar',
 'org/antlr/antlr-runtime/3.5.2/antlr-runtime-3.5.2.jar',
 'org/antlr/stringtemplate/3.2.1/stringtemplate-3.2.1.jar',
 'com/beust/jcommander/1.64/jcommander-1.64.jar',
 'com/google/guava/guava/31.1-android/guava-31.1-android.jar',
 'com/google/guava/failureaccess/1.0.1/failureaccess-1.0.1.jar',
 'com/google/code/findbugs/jsr305/3.0.2/jsr305-3.0.2.jar']]
def get(item):
    base,path=item
    target=root/path.rsplit('/',1)[1]
    if not target.exists():
        with urllib.request.urlopen(base+path,timeout=30) as r:target.write_bytes(r.read())
    return target.name,target.stat().st_size
with ThreadPoolExecutor(max_workers=5) as pool:
    for result in pool.map(get,paths):print(*result)
aar=root/'hiddenapibypass-6.2.aar'
if not aar.exists():
    with urllib.request.urlopen(maven+'org/lsposed/hiddenapibypass/hiddenapibypass/6.2/hiddenapibypass-6.2.aar',timeout=30) as r:aar.write_bytes(r.read())
import zipfile
with zipfile.ZipFile(aar) as z:(root/'hiddenapibypass.jar').write_bytes(z.read('classes.jar'))
