"""Validate the release APK's identity, ZIP, signature and semantic DEX rewrite."""
import argparse
import hashlib
import json
from pathlib import Path
import struct
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
from app_identity import APPLICATION_ID, VERSION_CODE
from apk_identity import BinaryManifest, OLD_PACKAGES, rewrite_manifest


def verify(apk):
    with zipfile.ZipFile(ROOT / 'backups/installed-camera1.apk') as baseline:
        old = baseline.read('AndroidManifest.xml')
    expected, aliases, changes = rewrite_manifest(old, APPLICATION_ID, VERSION_CODE)
    old_elements = BinaryManifest(old).elements()
    with zipfile.ZipFile(apk) as archive:
        assert archive.testzip() is None, 'ZIP CRC failed'
        assert len(archive.namelist()) == len(set(archive.namelist())), 'Duplicate ZIP entries'
        manifest = archive.read('AndroidManifest.xml')
        assert manifest == expected, 'Unexpected manifest modification'
        elements = BinaryManifest(manifest).elements()
        identity = next(e for e in elements if e['element'] == 'manifest')
        assert identity['package'] == APPLICATION_ID and identity['versionCode'] == VERSION_CODE
        assert rewrite_manifest(manifest, APPLICATION_ID, VERSION_CODE)[0] == manifest, 'Manifest is not idempotent'
        providers = [a for e in elements if e['element'] == 'provider' and 'name' in e
                     for a in e.get('authorities', '').split(';')]
        old_providers = {a for e in old_elements if e['element'] == 'provider' and 'name' in e
                         for a in e.get('authorities', '').split(';')}
        assert providers and len(providers) == len(set(providers))
        assert all(a.startswith(APPLICATION_ID + '.') for a in providers)
        assert not old_providers.intersection(providers), 'Provider collision with previous package'
        permissions = [e['name'] for e in elements if e['element'] == 'permission']
        assert permissions and all(p.startswith(APPLICATION_ID + '.') for p in permissions)
        assert any(e.get('name') == 'com.oplus.camera.Camera' for e in elements), 'Launch class changed'
        component_types = {'application', 'activity', 'activity-alias', 'service', 'receiver', 'provider'}
        old_classes = [(e['element'], e.get('name')) for e in old_elements if e['element'] in component_types]
        new_classes = [(e['element'], e.get('name')) for e in elements if e['element'] in component_types]
        assert old_classes == new_classes, 'Java component names changed'
        for e in elements:
            if 'taskAffinity' in e:
                assert not any(e['taskAffinity'].startswith(old) for old in OLD_PACKAGES)
        dexes = [n for n in archive.namelist() if n.endswith('.dex') and '/' not in n]
        for name in dexes:
            assert archive.read(name) == (ROOT / 'identity-dex/after' / name).read_bytes(), name
        with apk.open('rb') as stream:
            for entry in archive.infolist():
                if entry.compress_type != zipfile.ZIP_STORED or entry.is_dir():
                    continue
                stream.seek(entry.header_offset + 26)
                name_size, extra_size = struct.unpack('<HH', stream.read(4))
                assert (entry.header_offset + 30 + name_size + extra_size) % 4 == 0, entry.filename
    signature = subprocess.run(['apksigner', 'verify', '--verbose', '--print-certs', str(apk)],
                               capture_output=True, text=True, check=True).stdout
    assert 'Verified using v3 scheme (APK Signature Scheme v3): true' in signature
    certificate = 'fc65b69aa276d380b254f804208eef6b2780051f6c03e28247395a980d261b9a'
    assert certificate in signature
    classes = ROOT / 'identity-dex/checks'
    classes.mkdir(exist_ok=True)
    subprocess.run(['javac', '-cp', str(ROOT) + ':' + str(ROOT / 'tools/*'), '-d', str(classes),
                    str(ROOT / 'checks/VideoDexAudit.java'), str(ROOT / 'checks/PackageDexAudit.java')], check=True)
    audit = subprocess.run(['java', '-Xmx768m', '-cp', str(classes) + ':' + str(ROOT) + ':' + str(ROOT / 'tools/*'),
                            'PackageDexAudit', str(ROOT / 'identity-dex/before'), str(ROOT / 'identity-dex/after'),
                            str(ROOT / 'identity-dex/package-map.tsv'), APPLICATION_ID],
                           capture_output=True, text=True)
    if audit.returncode:
        raise RuntimeError(audit.stdout + audit.stderr)
    tests = {'video_policy': 'VideoPolicyTest', 'video_encoder': 'VideoEncoderTest',
             'optional_oplus_permissions': 'OplusPermissionTest'}
    subprocess.run(['javac', '--release', '8', '-Xlint:-options', '-cp', str(ROOT / 'helper-classes'),
                    '-d', str(classes), *[str(ROOT / 'checks' / (test + '.java')) for test in tests.values()]],
                   check=True)
    test_results = {key: subprocess.run(
        ['java', '-cp', str(classes) + ':' + str(ROOT / 'helper-classes'), 'oplusfix.' + test],
        capture_output=True, text=True, check=True).stdout.strip() for key, test in tests.items()}
    return {'passed': True, 'package': APPLICATION_ID, 'version_code': VERSION_CODE,
            'bytes': apk.stat().st_size, 'sha256': hashlib.file_digest(apk.open('rb'), 'sha256').hexdigest(),
            'zip_crc': True, 'alignment_4': True, 'signature_v3': True, 'certificate_sha256': certificate,
            'local_providers': len(providers), 'declared_permissions': len(permissions),
            'manifest_identity_changes': len(changes), 'identity_aliases': len(aliases),
            'java_components_unchanged': True, 'provider_collisions_with_previous_package': [],
            'dex_normalization': 'Omitted ART-default static zero/false/null values (negative float/double zero retained); touching try regions with identical ordered handlers. Instructions and exception coverage are preserved.',
            'dex_audit': audit.stdout.strip(), **test_results}


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('apk', nargs='?', type=Path, default=ROOT / 'OplusCamera_NordCE6Lite_X6871.apk')
    parser.add_argument('--report', type=Path)
    args = parser.parse_args()
    if args.report and args.report.exists():
        raise FileExistsError('Use a new verification report')
    result = verify(args.apk)
    output = json.dumps(result, indent=2) + '\n'
    if args.report:
        args.report.write_text(output)
    print(output)
