#!/usr/bin/env python3
"""Build the standalone X6871 port from the checksummed prepared input bundle."""
from pathlib import Path
import hashlib
import json
import os
import re
import shutil
import subprocess
import zipfile
import apk_zip as util
from app_identity import APPLICATION_ID, VERSION_CODE
from apk_identity import rewrite_manifest

ROOT = Path(__file__).resolve().parent
OLD = ROOT.parent / 'oplus_camera_fix'
TOOL_CP = ':'.join(str(p) for p in sorted((ROOT/'tools').glob('*.jar')))
CP = str(ROOT) + ':' + TOOL_CP
BASE = ROOT / 'backups/installed-camera1.apk'
TARGETS = {
 'com/oplus/ocs/camera/consumer/ConsumerImpl$InnerCameraPictureCallbackAdapter$5': ['run'],
 'com/oplus/ocs/camera/consumer/ConsumerImpl$InnerCameraPictureCallbackAdapter': ['startCapture'],
 'com/oplus/ocs/camera/appinterface/CameraPictureCallbackAdapter$PictureResult$Builder':['build'],
 'com/oplus/camera/configure/CameraConfig':['getConfigBooleanValue','d'],
 'com/oplus/ocs/camera/consumer/apsAdapter/config/AlgoSwitchConfig':['getPreviewConfig'],
 'kn/q0':['b4','Gj','Ej','X6'],
 'jn/b0':['l'],
 'jn/k0':['f'],
 'com/oplus/ocs/camera/producer/mode/VideoMode':['updateStageParameterBuilder','getSurfaceSize','getUseCase'],
 'com/oplus/ocs/camera/producer/mode/PhotoMode':['getSurfaceFormatBySurfaceType'],
 'com/oplus/ocs/camera/producer/mode/NightMode':['createRequestTag'],
 'com/oplus/ocs/camera/common/util/Util':['buildJpegImage'],
 'com/oplus/ocs/camera/appinterface/CameraPreviewCallbackAdapter$PreviewResult$Builder':['build'],
 'xh/q1$c':['run'],
 'rg/a':['process'],
 'oe/f':['n1','setFeatureValue'],
 'com/oplus/ocs/camera/ipusdk/processunit/filter/FilterProcessUnitSDK':['setGrainAmount','setGrainParam','setVignetteParam','drawPreviewVignette'],
 'an/v0':['Ef','P7'],
 'com/oplus/ocs/camera/producer/mode/PortraitMode':['getMainCameraPictureSize','getSurfaceSize','updateStageParameterBuilder'],
  'qb/j':['b'], 'com/oplus/camera/Camera':['o0','onKeyUp'],
  'com/oplus/camera/util/t1':['a','e','g'],
  'com/oplus/camera/aps/service/ApsService':['addStageProtectInfo'],
  'com/oplus/aiunit/core/service/ServiceManager':['m'],
  'com/oplus/camera/util/Util$a':['run'],
  'eu/d':['e'], 'lm/p0':['k','p'], 'com/oplus/camera/module/BaseMode':['Fe'],
  'tp/j2':['e'], 'com/oplus/camera/util/AndroidTestAdapter':['onClickThumbnail'],
  'com/oplus/camera/feature/arch/mvp/u':['getFeatureDefaultValue'],
 'com/oplus/camera/helper/GalleryHelper':['o'],
 'com/oplus/camera/feature/zoom/ui/j':['G'],
 'com/oplus/camera/feature/zoom/ui/f':['a'],
 'com/oplus/camera/feature/zoom/ui/i':['a'],
 'com/oplus/camera/feature/zoom/view/ZoomSeekBar':['onTouchEvent','E3'],
 'bm/b0':['onPause','onDestroy','onStop'],
 'com/oplus/camera/setting/CameraSettingActivityFragment':['e'],
 'com/oplus/ocs/camera/ipuapi/process/watermark/WatermarkProcessUnit':['initWithoutAPS','processOldWatermarkForGallery'],
 'xd/f':['n1'], 'com/common/Util':['loadJNILibrary'],
 'com/oplus/camera/feature/supertext/e':['b'],
 'com/oplus/ocs/camera/SuperTextHelper':['detectTextByByteNative','xnnReleaseGLSource','FindQuadByTextureNative','SetOESTextureID'],
}
EXTRAS = ['com/oplus/camera/MyApplication',
 'com/oplus/ocs/camera/ipusdk/IPUFeatures',
 'com/oplus/ocs/camera/consumer/apsAdapter/adapter/ApsUtils',
 'com/oplus/content/OplusFeatureCache', 'com/oplus/content/OplusFeatureConfigManager',
 'com/oplus/camera/configure/CameraConfig',
 'od/n1',
 'android/app/OplusActivityTaskManager','android/os/OplusManager',
 'com/oplus/ocs/camera/configure/CameraConfigure',
  'ra/u3','k9/s','tp/x1','com/oplus/camera/module/a',
  'com/oplus/ocs/camera/metadata/parameter/CaptureRequestBuilderProxy',
 'android/hardware/display/OplusosDisplayManager',
  'com/oplus/ocs/camera/producer/info/CameraCharacteristicsWrapper',
  'ya/f', 'com/oplus/camera/feature/defer/a',
  'com/oplus/ocs/camera/common/util/Util',
   'com/oplus/hardware/camera2/OplusCaptureResultManager',
    'xh/q1', 'zi/d',
    'com/oplus/ocs/camera/producer/device/Camera2Impl',
]

HOST_DEX=ROOT/'host-dex'

def prepare_host():
    required=[BASE,ROOT/'r8.jar',HOST_DEX/'classes.dex',HOST_DEX/'classes38.dex',
              HOST_DEX/'classes39.dex',HOST_DEX/'classes40.dex',HOST_DEX/'classes44.dex',
              ROOT/'port-config/oplus_camera_config']
    missing=[str(p.relative_to(ROOT)) for p in required if not p.is_file()]
    if missing:raise RuntimeError('Extract the private build-inputs.zip into the project first: '+', '.join(missing))
    configure_host_streams()

def configure_host_streams():
    path=ROOT/'port-config/camera_unit_config'
    config=json.loads(path.read_text())
    # The host's public auxiliary ID 3 is a depth sensor, not another main
    # camera. Without donor vendor tags it otherwise overwrites rear_main.
    config['camera_id_list']=['0','1']
    config['mode_operation_mode']={name:'0' for name in config['mode_operation_mode']}
    def standard_session(value):
        return {key:standard_session(item) for key,item in value.items()} if isinstance(value,dict) else '0'
    config['feature_operation_mode']=standard_session(config['feature_operation_mode'])
    config['support_default_video_sizes']=['3840X2160','1920X1080','1280X720']
    config['mode_type_feature_max_video_size']['video_mode']['rear_main']['default']=['3840X2160','3840X2160']
    for feature in ['video_stabilization','super_stabilization']:
        config['mode_type_feature_max_video_size']['video_mode']['rear_main'][feature]=['3840X2160','3840X2160']
    # APS-free captures use the SDK's YUV-to-JPEG path. Donor RAW/tuning
    # surfaces require its own HAL and cannot be configured on XOS.
    for name,surfaces in config['usecase_info'].items():
        ordinary=[surface for surface in surfaces if not any('raw' in key or 'tuning' in key or key=='reprocess_input' for key in surface)]
        if len(ordinary)!=len(surfaces) and not any(key.startswith('capture') for surface in ordinary for key in surface):
            ordinary.append({'capture':'var_camera'})
        config['usecase_info'][name]=ordinary
    path.write_text(json.dumps(config,indent=2)+'\n')

def run(*args, capture=False):
    r = subprocess.run([str(a) for a in args], cwd=ROOT, check=True,
                       stdout=subprocess.PIPE if capture else None, text=capture)
    return r.stdout if capture else r

def types(signature):
    return re.findall(r'\[*L[^;]+;|\[*[ZBSCIJFD]', signature)

BOX = {'Z':('Boolean','booleanValue'),'B':('Byte','byteValue'),'S':('Short','shortValue'),
       'C':('Character','charValue'),'I':('Integer','intValue'),'J':('Long','longValue'),
       'F':('Float','floatValue'),'D':('Double','doubleValue')}

def wrap(owner, declaration, body):
    m = re.fullmatch(r'\.method (.*?) ([^ (]+)\((.*?)\)(\S+)', declaration)
    flags, name, args, ret = m.groups()
    if any(f in flags.split() for f in ['abstract','native']) or name.startswith('<'): return declaration+'\n'+body
    desc = name+'('+args+')'+ret
    params=types(args)
    out=[declaration,'    .locals 5',f'    const/16 v0, {len(params)}','    new-array v0, v0, [Ljava/lang/Object;']
    offset=0 if 'static' in flags.split() else 1
    for i,typ in enumerate(params):
        size=2 if typ in ('J','D') else 1
        if typ in BOX:
            box=BOX[typ][0]
            out += [f'    invoke-static/range {{p{offset} .. p{offset+size-1}}}, Ljava/lang/{box};->valueOf({typ})Ljava/lang/{box};',
                    '    move-result-object v1']
        else: out += [f'    move-object/from16 v1, p{offset}']
        out += [f'    const/16 v2, {i}','    aput-object v1, v0, v2']
        offset+=size
    out += [f'    const-class v1, L{owner};',f'    const-string v2, "{desc}"']
    out += ['    const/4 v3, 0x0'] if 'static' in flags.split() else ['    move-object/from16 v3, p0']
    out += ['    invoke-static {v1, v2, v3, v0}, Loplusfix/PortBridge;->call(Ljava/lang/Class;Ljava/lang/String;Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;']
    if ret=='V': out+=['    return-void']
    elif ret in BOX:
        box,unbox=BOX[ret]
        out+=['    move-result-object v0',f'    check-cast v0, Ljava/lang/{box};',f'    invoke-virtual {{v0}}, Ljava/lang/{box};->{unbox}(){ret}']
        out+=['    move-result-wide v0','    return-wide v0'] if ret in ('J','D') else ['    move-result v0','    return v0']
    else: out+=['    move-result-object v0',f'    check-cast v0, {ret}','    return-object v0']
    out+=['.end method','',declaration.replace(' '+name+'(', ' $port$'+name+'(',1),body]
    return '\n'.join(out)

def replace_method(text,name,body,locals=2):
    pattern=rf'(?ms)^(\.method [^\n]* {re.escape(name)}\([^\n]*\n).*?^\.end method'
    text,count=re.subn(pattern,lambda m:m[1]+f'    .locals {locals}\n'+body+'\n.end method',text)
    if count!=1: raise RuntimeError((name,count))
    return text

def extract_smali():
    mapping_path=ROOT/'class-map-host.json'
    owners=sorted(set(TARGETS)|set(EXTRAS))
    if mapping_path.exists():
        mapping=json.loads(mapping_path.read_text())
        if set(owners).issubset(mapping):return mapping
    pattern='^L('+ '|'.join(re.escape(o) for o in owners) +');$'
    output=run('java','-Xmx768m','-cp',CP,'PortInspect',HOST_DEX,pattern,ROOT/'pristine-host',capture=True)
    mapping={}
    for line in output.splitlines():
        dex,owner,path=line.split(' ',2)
        mapping[owner[1:-1]]=dex
    mapping_path.write_text(json.dumps(mapping,indent=2))
    return mapping

def compile_helpers():
    generated=ROOT/'generated-java'
    generated.mkdir(exist_ok=True)
    helper_sources=ROOT/'compat-java'
    if not helper_sources.is_dir():helper_sources=OLD/'compat-java'
    if not helper_sources.is_dir():raise RuntimeError('Missing compat-java sources')
    for p in helper_sources.glob('*.java'):
        if (ROOT/'java'/p.name).exists():
            (generated/p.name).unlink(missing_ok=True)
            continue
        text=p.read_text()
        if p.name=='FeatureCompat.java':
            diagnostic='                case "state": break;'
            if text.count(diagnostic)!=1:raise RuntimeError('Missing root diagnostic dispatcher')
            text=text.replace(diagnostic,'''                case "watermark-state":
                case "watermark-general":
                case "watermark-border":
                case "watermark-border-dark":
                case "watermark-border-light":
                case "watermark-palette-on":
                case "watermark-palette-off":
                case "watermark-off":
                case "watermark-restore":
                    result = WatermarkDiagnostics.run(action, loader); break;
'''+diagnostic)
            text=text.replace('        NoiseReductionCompat.install(module, loader);','')
            text=text.replace('                case "state": break;', '''                case "feature-state": result = FeatureDiagnostics.describe(adapter, loader); break;
                 case "capture": result = FeatureDiagnostics.capture(adapter); break;
                 case "state": break;''')
            zoom_diagnostics='                case "state": break;'
            text=text.replace(zoom_diagnostics,'''                case "zoom-state":
                case "zoom-smooth-on":
                case "zoom-smooth-off":
                case "zoom-duration-100":
                case "zoom-duration-310":
                case "zoom-duration-530":
                case "zoom-duration-1000":
                    result = ZoomCompat.diagnostic(action); break;
                case "zoom-1":
                case "zoom-3":
                case "zoom-5":
                case "zoom-10":
                    result = invoke(adapter, "updateZoom", "pref_zoom_key", 0, Float.parseFloat(action.substring(5))); break;
'''+zoom_diagnostics)
            text=text.replace('invoke(mode, "is60fps", invoke(chain, "getArg", 3))',
                              'invoke(mode, "is4k60fps", invoke(chain, "getArg", 3))')
            text=text.replace('newInstance(1920, 1080);\n                    Object pair',
                              'newInstance(1280, 720);\n                    Object pair')
            text=text.replace('Host 4K60 preview size: 1920x1080;', 'Host 4K60 preview size: 1280x720;')
            preview_gate='''if (!Boolean.TRUE.equals(invoke(mode, "is4K", invoke(chain, "getArg", 3)))
                            || !Boolean.TRUE.equals(invoke(mode, "is4k60fps", invoke(chain, "getArg", 3)))) return original;'''
            if text.count(preview_gate)!=1:raise RuntimeError('Missing SDK video preview gate')
            text=text.replace(preview_gate,'if (!VideoCompat.useSmallPreview(mode, String.valueOf(invoke(chain, "getArg", 3)))) return original;')
            text=text.replace('Host 4K60 preview size: 1280x720; recording remains 3840x2160',
                              'Host video preview: 1280x720; recording dimensions are unchanged')
            text=text.replace('/data/user/0/com.oplus.camera/files/oplusfix-command.txt','/data/user/0/'+APPLICATION_ID+'/files/oplusfix-command.txt')
        if p.name=='MotionCompat.java':
            audit_anchor='        if (raw != null && image == null) {'
            if text.count(audit_anchor)!=1:raise RuntimeError('Missing zoom sensor audit anchor')
            text=text.replace(audit_anchor,audit_anchor+'\n            ZoomCompat.audit(raw);\n            NightCompat.audit(raw);')
            text=text.replace('invoke(Class.forName("com.port.camera.HostDecision", false, loader), "apply", builder, tag);','PreviewDecision.apply(builder, tag, loader);')
            preview_tag='            Object tag = invoke(invoke(raw, "getRequest"), "getTag");'
            if text.count(preview_tag)!=1:raise RuntimeError('Missing raw preview decision anchor')
            text=text.replace(preview_tag,preview_tag+'\n            if (NightCompat.isNight(tag)) PreviewDecision.apply(builder, tag, loader);')
            text=text.replace('Class<?> capture = Class.forName("android.hardware.camera2.CaptureResult");',
                               'VideoCompat.audit(raw);\n                    Class<?> capture = Class.forName("android.hardware.camera2.CaptureResult");')
        if p.name=='CameraCompat.java':
            capture_tag='            current.tag = call(request, "getTag");'
            rotation='            int rotation = ((Number) field(current.tag, "mOrientation")).intValue();'
            if text.count(rotation)!=1:raise RuntimeError('Missing JPEG orientation anchor')
            text=text.replace(rotation,rotation+'''
            if (NightCompat.isNativeJpeg(current.image)) {
                rotation = NightCompat.jpegRotation(jpeg, current.loader);
                setField(current.image, "mOrientation", rotation);
            }''')
            watermark_call='WatermarkCompat.applySavedPhotoWatermark(jpeg, current.loader)'
            if text.count(capture_tag)!=1 or text.count(watermark_call)!=1:raise RuntimeError('Missing capture watermark metadata anchors')
            text=text.replace('        Object tag;','        Object tag;\n        Object captureResult;')
            text=text.replace(capture_tag,capture_tag+'\n            current.captureResult = field(task, "val$captureResult");')
            text=text.replace(watermark_call,'WatermarkCompat.applySavedPhotoWatermark(jpeg, current.loader, current.captureResult, current.tag)')
            assignment='                jpeg = watermarked;'
            if text.count(assignment)!=1:raise RuntimeError('Missing saved watermark result')
            text=text.replace(assignment,assignment+'''
                Object dimensions = Class.forName("android.graphics.BitmapFactory$Options").getConstructor().newInstance();
                dimensions.getClass().getField("inJustDecodeBounds").setBoolean(dimensions, true);
                FeatureCompat.invoke(Class.forName("android.graphics.BitmapFactory"), "decodeByteArray", jpeg, 0, jpeg.length, dimensions);
                current.width = dimensions.getClass().getField("outWidth").getInt(dimensions);
                current.height = dimensions.getClass().getField("outHeight").getInt(dimensions);
                if (current.width <= 0 || current.height <= 0) throw new IllegalStateException("Invalid watermarked JPEG dimensions");
                setField(current.image, "mWidth", current.width);
                setField(current.image, "mHeight", current.height);''')
        if p.name=='WatermarkCompat.java':
            text=re.sub(r'(?s)    /\*\* Adds a visible high-contrast.*?\n    private static String currentDeviceName\(',
                        '    public static byte[] applySavedPhotoWatermark(byte[] jpeg, ClassLoader loader) {\n        return OriginalWatermark.apply(jpeg, loader);\n    }\n\n    private static String currentDeviceName(',text)
        (generated/p.name).write_text(text)
    classes=ROOT/'helper-classes';classes.mkdir(exist_ok=True)
    dex=ROOT/'helper-dex';dex.mkdir(exist_ok=True)
    run('javac','--release','8','-Xlint:-options','-cp',ROOT/'tools/hiddenapibypass.jar','-d',classes,*sorted(generated.glob('*.java')),*sorted((ROOT/'java').glob('*.java')))
    run('java','-Xmx512m','-cp',ROOT/'r8.jar','com.android.tools.r8.D8','--min-api','28','--output',dex,*sorted(classes.rglob('*.class')),ROOT/'tools/hiddenapibypass.jar')

def main():
    prepare_host()
    run('javac','-cp',TOOL_CP,ROOT/'SmaliBuild.java',ROOT/'DexMerge.java',ROOT/'PortInspect.java',ROOT/'PackageRewrite.java')
    mapping=extract_smali()
    compile_helpers()
    work=ROOT/'smali';work.mkdir(exist_ok=True)
    changed=set()
    for owner,dex in mapping.items():
        text=(ROOT/'pristine-host'/(owner+'.smali')).read_text()
        text=re.sub(r'invoke-virtual (\{[^\n]+\}), Landroid/hardware/camera2/CameraCharacteristics;->get\(Landroid/hardware/camera2/CameraCharacteristics\$Key;\)Ljava/lang/Object;',
                    r'invoke-static \1, Loplusfix/PortRuntime;->characteristic(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;',text)
        for name in TARGETS.get(owner,[]):
            pattern=rf'(?ms)^(\.method [^\n]* {re.escape(name)}\([^\n]*)\n(.*?^\.end method)'
            text=re.sub(pattern,lambda m:wrap(owner,m[1],m[2]),text)
        if owner=='com/oplus/ocs/camera/producer/device/Camera2Impl':
            pattern=r'(?ms)^\.method public closeOldSession\(\)V\n.*?^\.end method'
            methods=list(re.finditer(pattern,text))
            if len(methods)!=1:raise RuntimeError('Missing outgoing Camera2 session close')
            original=methods[0].group()
            marker='    invoke-virtual {v2}, Landroid/hardware/camera2/CameraCaptureSession;->close()V'
            if original.count(marker)!=1:raise RuntimeError('Missing outgoing session close call')
            replacement='    invoke-static {v2}, Loplusfix/CameraSessionCompat;->closeForReplacement(Ljava/lang/Object;)V'
            text=text[:methods[0].start()]+original.replace(marker,replacement)+text[methods[0].end():]
        if owner=='xh/q1':
            marker='    const-string v2, "/data/vendor/camera_process/"'
            if text.count(marker)!=1:raise RuntimeError('Missing Live Photo cache root')
            text=text.replace(marker,'    invoke-static {}, Loplusfix/PortRuntime;->livePhotoCacheRoot()Ljava/lang/String;\n\n    move-result-object v2')
        if owner=='zi/d':
            pattern=r'invoke-interface (\{[^\n]+\}), Lcom/oplus/hardware/camera2/OplusCaptureResult;->get\(Landroid/hardware/camera2/CaptureResult\$Key;\)Ljava/lang/Object;'
            text,count=re.subn(pattern,r'invoke-static \1, Loplusfix/PortRuntime;->optionalCaptureResult(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;',text)
            if count!=4:raise RuntimeError(('Missing Panorama optional EXIF keys',count))
        if owner=='com/oplus/ocs/camera/metadata/parameter/CaptureRequestBuilderProxy':
            marker='    invoke-virtual {p0}, Landroid/hardware/camera2/CaptureRequest$Builder;->build()Landroid/hardware/camera2/CaptureRequest;'
            if text.count(marker)!=1:raise RuntimeError('Missing final Camera2 request-build bridge')
            text=text.replace(marker,'    invoke-static {p0}, Loplusfix/PortRuntime;->buildRequest(Ljava/lang/Object;)Ljava/lang/Object;')
            text=text.replace('    move-result-object p0\n\n    return-object p0\n.end method',
                              '    move-result-object p0\n\n    check-cast p0, Landroid/hardware/camera2/CaptureRequest;\n\n    return-object p0\n.end method',1)
        if owner=='com/oplus/camera/module/a':
            # Retain native crop zoom at the rear EIS gate. ConfigCompat scopes
            # the all-FPS/4K extension to the X6871 vendor session.
            pattern=r'(?ms)^\.method public getSupportFunction\(Ljava/lang/String;\)Z\n.*?^\.end method'
            methods=list(re.finditer(pattern,text))
            if len(methods)!=1:raise RuntimeError('Missing native video feature-support method')
            original=methods[0].group()
            marker='''    const-string v2, "com.oplus.feature.video.super.eis.all.fps.support"

    const/4 v3, 0x0

    invoke-static {v2, v3, v3}, Lcom/oplus/camera/configure/CameraConfig;->d(Ljava/lang/String;ZZ)Z

    move-result v2'''
            if original.count(marker)!=1:raise RuntimeError('Missing donor stabilized-zoom restriction')
            replacement=marker+'''

    if-nez v2, :port_stabilized_zoom_ready
    invoke-static/range {p0 .. p0}, Loplusfix/VideoCompat;->supportsStabilizedZoom(Ljava/lang/Object;)Z
    move-result v2
    :port_stabilized_zoom_ready'''
            text=text[:methods[0].start()]+original.replace(marker,replacement)+text[methods[0].end():]
        if owner=='com/oplus/camera/feature/zoom/ui/j':
            if '.method public final p$original(FFZZZZ)V' not in text:
                raise RuntimeError('Missing prepared baseline original zoom method')
            text=replace_method(text,'p','    invoke-static/range {p0 .. p6}, Loplusfix/ZoomCompat;->update(Ljava/lang/Object;FFZZZZ)V\n    return-void',locals=0)
        if owner=='com/oplus/camera/feature/zoom/ui/f':
            # The donor already interpolates button transitions. Give that
            # animator the selected duration instead of smoothing every frame
            # again in the port's generic zoom bridge.
            marker='    const-wide/16 p2, 0x12c'
            if text.count(marker)!=1:raise RuntimeError('Missing donor zoom button duration')
            text=text.replace(marker,'    invoke-static {}, Loplusfix/ZoomCompat;->durationMillis()J\n    move-result-wide p2')
        if owner=='tp/x1':
            # The donor preview hard-codes its type-4 stamp even when the UI
            # offers custom frame colours. Select its native type-7 renderer
            # so the stamp and the preview background use the same palette.
            marker='    const/4 v10, 0x4'
            if text.count(marker)!=1:raise RuntimeError('Missing donor frame-preview renderer selector')
            text=text.replace(marker,marker+'''

    const-string v4, "com.oplus.camera.support.custom.color.watermark"
    invoke-static {v4}, Lcom/oplus/camera/configure/CameraConfig;->getConfigBooleanValue(Ljava/lang/String;)Z
    move-result v4
    if-eqz v4, :port_frame_type_ready
    const/4 v10, 0x7
    :port_frame_type_ready''')
        if owner=='com/oplus/camera/MyApplication':
            marker='    invoke-super {p0, p1}, Landroid/content/ContextWrapper;->attachBaseContext(Landroid/content/Context;)V'
            assert text.count(marker)==1
            text=text.replace(marker,marker+'\n\n    invoke-static {p0}, Loplusfix/PortRuntime;->install(Ljava/lang/Object;)V')
        if owner=='com/oplus/ocs/camera/ipusdk/IPUFeatures':
            # Config data is scoped to the camera's private files; no donor service required.
            text=replace_method(text,'getSupportFeature','    const/4 v0, 0x1\n    return v0') if False else text
            text=re.sub(r'(?ms)^(\.method private static getSupportFeature\([^\n]*\n).*?^\.end method',
                        r'\1    .locals 1\n    const/4 v0, 0x1\n    return v0\n.end method',text)
            text=text.replace('"com.oplus.camera"','"'+APPLICATION_ID+'"')
        if owner=='com/oplus/ocs/camera/consumer/apsAdapter/adapter/ApsUtils':
            text=replace_method(text,'getConfigJsonDirectory','    invoke-static {}, Loplusfix/PortRuntime;->configDir()Ljava/lang/String;\n    move-result-object v0\n    return-object v0')
            text=text.replace('"/etc/camera/config/"','"/"')
            text=replace_method(text,'getCameraAppLibDirectory','    invoke-static {}, Loplusfix/PortRuntime;->nativeDir()Ljava/lang/String;\n    move-result-object v0\n    return-object v0')
        if owner=='com/oplus/ocs/camera/configure/CameraConfigure':
            text=re.sub(r'const-string(/jumbo)? (\w+), "/odm/etc/camera/config/?"',
                        lambda m:'invoke-static {}, Loplusfix/PortRuntime;->configDir()Ljava/lang/String;\n    move-result-object '+m[2],text)
        if owner=='android/app/OplusActivityTaskManager':
            text=replace_method(text,'registerAppSwitchObserver','    const/4 v0, 0x0\n    return v0')
            text=replace_method(text,'unregisterAppSwitchObserver','    const/4 v0, 0x0\n    return v0')
        if owner=='android/os/OplusManager':
            text=replace_method(text,'onStamp','    return-void')
        # XOS has no OPlus deferred-capture service. Disable both the vendor
        # capability and its runtime admission gate; the latter also has a
        # filesystem fallback that can enable jobs when the capability is off.
        if owner=='ya/f':
            text=replace_method(text,'b','    const/4 v0, 0x0\n    return v0',locals=1)
        if owner=='com/oplus/camera/feature/defer/a':
            text=replace_method(text,'n','    const/4 v0, 0x0\n    return v0',locals=1)
        # The full camera client uses internal preview callbacks. Recognize its
        # standalone package so the SDK does not require an external surface.
        if owner=='com/oplus/ocs/camera/common/util/Util':
            text=text.replace('"com.oplus.camera"','"'+APPLICATION_ID+'"')
        if owner=='com/oplus/hardware/camera2/OplusCaptureResultManager':
            # The donor SDK added a frame timestamp to this abstract contract.
            text=text.replace('obtainOplusCaptureResult(Landroid/hardware/camera2/CaptureResult;I)',
                              'obtainOplusCaptureResult(Landroid/hardware/camera2/CaptureResult;IJ)')
        if owner=='android/hardware/display/OplusosDisplayManager':
            def display_fallback(match):
                if 'Landroid/hardware/display/OplusDisplayManager;' not in match[2]:return match[0]
                ret=match[1].rsplit(')',1)[1]
                body='    return-void' if ret=='V' else '    const/4 v0, 0x0\n    return v0'
                return match[1]+'\n    .locals 1\n'+body+'\n.end method'
            text=re.sub(r'(?ms)^(\.method [^\n]+)\n(.*?^\.end method)',display_fallback,text)
        # Avoid the host SettingsProvider rejecting the donor's private flash status key.
        if owner=='od/n1':
            text=text.replace('Landroid/provider/Settings$System;->putInt(Landroid/content/ContentResolver;Ljava/lang/String;I)Z',
                              'Loplusfix/PortRuntime;->putSystemInt(Ljava/lang/Object;Ljava/lang/String;I)Z')
        if owner=='ra/u3':
            text=text.replace('invoke-virtual {v0, v1, v2}, Landroid/app/KeyguardManager;->addKeyguardLockedStateListener(Ljava/util/concurrent/Executor;Landroid/app/KeyguardManager$KeyguardLockedStateListener;)V',
                              'invoke-static {v0, v1, v2}, Loplusfix/PortRuntime;->addKeyguardListener(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V')
            text=re.sub(r'invoke-virtual (\{[^\n]+\}), Landroid/app/KeyguardManager;->addKeyguardLockedStateListener\(Ljava/util/concurrent/Executor;Landroid/app/KeyguardManager\$KeyguardLockedStateListener;\)V',
                        r'invoke-static \1, Loplusfix/PortRuntime;->addKeyguardListener(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V',text)
        if owner=='k9/s':
            text=re.sub(r'invoke-virtual (\{[^\n]+\}), Landroid/app/KeyguardManager;->removeKeyguardLockedStateListener\(Landroid/app/KeyguardManager\$KeyguardLockedStateListener;\)V',
                        r'invoke-static \1, Loplusfix/PortRuntime;->removeKeyguardListener(Ljava/lang/Object;Ljava/lang/Object;)V',text)
        dest=work/dex/(owner+'.smali');dest.parent.mkdir(parents=True,exist_ok=True)
        if not dest.exists() or dest.read_text()!=text:dest.write_text(text)
        changed.add(dex)
    patched=ROOT/'patched-dex';patched.mkdir(exist_ok=True)
    for dex in sorted(changed):
        small=ROOT/(dex+'.patch')
        digest=hashlib.sha256(b'api34'+(HOST_DEX/dex).read_bytes()+b''.join(p.read_bytes() for p in sorted((work/dex).rglob('*.smali')))).hexdigest()
        fingerprint=patched/(dex+'.sha256')
        if fingerprint.exists() and fingerprint.read_text()==digest and (patched/dex).exists():continue
        run('java','-Xmx768m','-cp',CP,'SmaliBuild',work/dex,small)
        run('java','-Xmx768m','-cp',CP,'DexMerge',HOST_DEX/dex,small,patched/dex)
        fingerprint.write_text(digest)
    identity=ROOT/'identity-dex';identity.mkdir(exist_ok=True)
    inputs=identity/'before';inputs.mkdir(exist_ok=True)
    output_dex=identity/'after';output_dex.mkdir(exist_ok=True)
    with zipfile.ZipFile(BASE) as src:
        manifest,aliases,manifest_changes=rewrite_manifest(src.read('AndroidManifest.xml'),APPLICATION_ID,VERSION_CODE)
        names={n for n in src.namelist() if re.fullmatch(r'classes\d*\.dex',n)}|{'classes43.dex','classes44.dex'}
        for name in sorted(names):
            source=(ROOT/'helper-dex/classes.dex') if name=='classes43.dex' else (HOST_DEX/name) if name=='classes44.dex' or name in {'classes38.dex','classes39.dex','classes40.dex'} and name not in changed else (patched/name) if name in changed else None
            (inputs/name).write_bytes(source.read_bytes() if source else src.read(name))
    mapping=identity/'package-map.tsv'
    mapping.write_text(''.join(a+'\t'+b+'\n' for a,b in sorted(aliases.items())))
    run('java','-Xmx768m','-cp',CP,'PackageRewrite',inputs,output_dex,mapping,APPLICATION_ID)
    (identity/'manifest-changes.json').write_text(json.dumps(manifest_changes,indent=2)+'\n')
    unsigned=ROOT/'camera-unsigned.apk'
    with zipfile.ZipFile(BASE) as src,zipfile.ZipFile(unsigned,'w') as out:
        for entry in src.infolist():
            if entry.filename.upper().startswith('META-INF/') and entry.filename.upper().endswith(('.SF','.RSA','.DSA','.EC','.MF')):continue
            data=manifest if entry.filename=='AndroidManifest.xml' else (output_dex/entry.filename).read_bytes() if entry.filename in names else src.read(entry)
            util.write_bytes(out,entry.filename,data,entry.date_time,entry.compress_type,entry)
        util.write_bytes(out,'classes43.dex',(output_dex/'classes43.dex').read_bytes(),compress_type=zipfile.ZIP_STORED)
        util.write_bytes(out,'classes44.dex',(output_dex/'classes44.dex').read_bytes(),compress_type=zipfile.ZIP_STORED)
        for p in sorted((ROOT/'port-config').iterdir()):
            util.write_bytes(out,'assets/port-config/'+p.name,p.read_bytes())
        included=set(src.namelist())
        for p in sorted((ROOT/'port-libs').glob('*.so')):
            name='lib/arm64-v8a/'+p.name
            if name not in included:util.write_bytes(out,name,p.read_bytes(),compress_type=zipfile.ZIP_STORED)
    output=ROOT/'OplusCamera_NordCE6Lite_X6871.apk'
    default_keystore=OLD/'direct-zoom-test.jks'
    if not default_keystore.exists():default_keystore=ROOT/'signing/port.jks'
    keystore=Path(os.environ.get('CAMERA_KEYSTORE',str(default_keystore)))
    alias=os.environ.get('CAMERA_KEY_ALIAS','camera-direct-zoom-test')
    os.environ.setdefault('CAMERA_KEYSTORE_PASSWORD','android')
    os.environ.setdefault('CAMERA_KEY_PASSWORD',os.environ['CAMERA_KEYSTORE_PASSWORD'])
    run('apksigner','sign','--ks',keystore,'--ks-type','JKS','--ks-pass','env:CAMERA_KEYSTORE_PASSWORD','--key-pass','env:CAMERA_KEY_PASSWORD','--ks-key-alias',alias,'--out',output,unsigned)
    run('apksigner','verify','--verbose',output)
    print(output,output.stat().st_size,hashlib.sha256(output.read_bytes()).hexdigest())

if __name__=='__main__': main()
