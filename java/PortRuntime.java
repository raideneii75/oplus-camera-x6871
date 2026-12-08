package oplusfix;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static oplusfix.FeatureCompat.*;

public final class PortRuntime {
    private static boolean installed;
    private static final Set<String> absentPanoramaKeys=Collections.synchronizedSet(new HashSet<String>());
    private static final Set<String> optionalOplusWarnings=Collections.synchronizedSet(new HashSet<String>());
    private static volatile Boolean oplusWindowPermission;
    private static volatile boolean floatingWindowWarningLogged;
    public static Object context;
    public static String configDir() {
        try { return new File((File) invoke(context, "getFilesDir"), "camera-config").getAbsolutePath(); }
        catch (Throwable error) { throw new IllegalStateException(error); }
    }
    public static String nativeDir() {
        try { return String.valueOf(field(invoke(context, "getApplicationInfo"), "nativeLibraryDir")); }
        catch (Throwable error) { throw new IllegalStateException(error); }
    }
    public static synchronized void install(Object app) {
        if (installed) return;
        installed=true;
        context=app;
        try {
            org.lsposed.hiddenapibypass.HiddenApiBypass.addHiddenApiExemptions("L");
            unpackConfig(app);
            ClassLoader loader=(ClassLoader)invoke(app,"getClassLoader");
            CameraCompat.setLoader(loader);
            ConfigCompat.setLoader(loader);
            PortBridge.Module module=new PortBridge.Module();
            core(module,loader);
            FeatureCompat.install(module,loader,PortBridge.Hooker.class);
            log("Nord Camera standalone compatibility initialized");
        } catch(Throwable error) { error("Standalone initialization failed",error); }
    }
    private static void unpackConfig(Object app) throws Throwable {
        File folder=new File(configDir());
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Camera config directory");
        Object info=invoke(app,"getApplicationInfo");
        try(ZipFile zip=new ZipFile(String.valueOf(field(info,"sourceDir")))) {
            Enumeration<? extends ZipEntry> entries=zip.entries();
            while(entries.hasMoreElements()) {
                ZipEntry entry=entries.nextElement();
                if (!entry.getName().startsWith("assets/port-config/") || entry.isDirectory()) continue;
                File dest=new File(folder,entry.getName().substring("assets/port-config/".length()));
                try(InputStream in=zip.getInputStream(entry)) { Files.copy(in,dest.toPath(),StandardCopyOption.REPLACE_EXISTING); }
            }
        }
    }
    private interface Action { Object run(Object chain) throws Throwable; }
    private static void add(PortBridge.Module module, ClassLoader loader, String owner, String name, Action action) {
        try {
            Class<?> type=Class.forName(owner,false,loader);
            for(Method target:type.getDeclaredMethods()) if(target.getName().equals(name)) {
                module.hook(target).intercept(chain -> action.run(chain));
            }
        } catch(Throwable error) { error("Port adaptation failed: "+owner+"."+name,error); }
    }
    private static boolean hasOplusWindowPermission() {
        Boolean known=oplusWindowPermission;
        if(known!=null)return known;
        boolean granted=false;
        try {
            Object result=invoke(context,"checkSelfPermission","com.oplus.permission.safe.WINDOW");
            granted=result instanceof Number&&((Number)result).intValue()==0;
        } catch(Throwable error) { error("OPlus floating-window permission check failed",error); }
        oplusWindowPermission=granted;
        if(!granted)logFloatingWindowUnavailable("the OPlus WINDOW permission is not granted");
        return granted;
    }
    private static boolean isWindowPermissionDenial(Throwable error) {
        for(Throwable cause=error;cause!=null;cause=cause.getCause())
            if(cause instanceof SecurityException&&cause.getMessage()!=null
                    &&cause.getMessage().contains("com.oplus.permission.safe.WINDOW"))return true;
        return false;
    }
    private static synchronized void logFloatingWindowUnavailable(String reason) {
        if(floatingWindowWarningLogged)return;
        floatingWindowWarningLogged=true;
        log("Optional OPlus floating-window detection disabled: "+reason);
    }
    private static Object optionalFloatingWindowCall(Object chain,Object fallback) throws Throwable {
        if(!hasOplusWindowPermission())return fallback;
        try { return invoke(chain,"proceed"); }
        catch(SecurityException denied) {
            if(!isWindowPermissionDenial(denied))throw denied;
            oplusWindowPermission=false;
            logFloatingWindowUnavailable(denied.getMessage());
            return fallback;
        }
    }
    private static boolean hasOplusPermission(String permission) {
        try {
            Object result=invoke(context,"checkSelfPermission",permission);
            return result instanceof Number&&((Number)result).intValue()==0;
        } catch(Throwable error) {
            error("OPlus permission check failed: "+permission,error);
            return false;
        }
    }
    private static Object optionalOplusCall(Object chain,String permission,String service,String feature) throws Throwable {
        if(!hasOplusPermission(permission))return skipOptionalOplusCall(feature,"missing permission "+permission);
        try { return invoke(chain,"proceed"); }
        catch(SecurityException denied) {
            String message=denied.getMessage();
            if(message!=null&&(message.contains(permission)||(service!=null&&message.contains(service))))
                return skipOptionalOplusCall(feature,denied.getMessage());
            throw denied;
        }
    }
    private static Object skipOptionalOplusCall(String feature,String reason) {
        if(optionalOplusWarnings.add(feature))log("Optional OPlus feature disabled: "+feature+" ("+reason+")");
        return null;
    }
    private static void core(PortBridge.Module module, ClassLoader loader) {
        add(module,loader,"com.oplus.camera.util.t1","a",chain -> optionalFloatingWindowCall(chain,Boolean.FALSE));
        add(module,loader,"com.oplus.camera.util.t1","e",chain -> optionalFloatingWindowCall(chain,null));
        add(module,loader,"com.oplus.camera.util.t1","g",chain -> optionalFloatingWindowCall(chain,null));
        add(module,loader,"com.oplus.camera.aps.service.ApsService","addStageProtectInfo",chain ->
                optionalOplusCall(chain,"oplus.permission.OPLUS_COMPONENT_SAFE",null,"camera stage protection"));
        add(module,loader,"com.oplus.aiunit.core.service.ServiceManager","m",chain ->
                optionalOplusCall(chain,"com.oplus.permission.safe.AUTHENTICATE","com.oplus.aiunit","AIUnit service connection"));
        add(module,loader,"com.oplus.camera.util.Util$a","run",chain ->
                optionalOplusCall(chain,"oplus.permission.OPLUS_COMPONENT_SAFE","com.oplus.athena","Athena scene notification"));
        for(String method:new String[]{"n1","setFeatureValue"})
            add(module,loader,"oe.f",method,chain -> {
                VideoUiCompat.prepare(invoke(chain,"getThisObject"),invoke(chain,"getArg",0),invoke(chain,"getArg",1));
                return invoke(chain,"proceed");
            });
        add(module,loader,"rg.a","process",chain -> EffectCompat.process(chain,loader));
        add(module,loader,"com.oplus.ocs.camera.common.util.Util","buildJpegImage",chain -> {
            Object image=invoke(chain,"getArg",0);
            if(image!=null&&Integer.valueOf(256).equals(invoke(image,"getFormat")))
                return NightCompat.jpegImage(image,String.valueOf(invoke(chain,"getArg",1)),loader);
            return invoke(chain,"proceed");
        });
        add(module,loader,"com.oplus.ocs.camera.producer.mode.NightMode","createRequestTag",chain -> {
            Object tag=invoke(chain,"proceed");
            NightCompat.prepareTag(tag);
            return tag;
        });
        add(module,loader,"com.oplus.ocs.camera.producer.mode.PhotoMode","getSurfaceFormatBySurfaceType",chain -> {
            Object mode=invoke(chain,"getThisObject");
            String surface=String.valueOf(invoke(chain,"getArg",0));
            String cameraType=String.valueOf(invoke(chain,"getArg",1));
            String camera=String.valueOf(invoke(chain,"getArg",2));
            if(mode.getClass().getName().equals("com.oplus.ocs.camera.producer.mode.NightMode")
                    && NightCompat.jpegSurface(surface,cameraType,camera)){
                return 256;
            }
            return invoke(chain,"proceed");
        });
        add(module,loader,"com.oplus.camera.feature.arch.mvp.u","getFeatureDefaultValue",chain -> {
            Object key=invoke(chain,"getArg",0);
            String name=key instanceof String?(String)key:String.valueOf(invoke(key,"getName"));
            Object type=key instanceof String?invoke(chain,"getArg",1):invoke(key,"getType");
            if(("com.oplus.feature.video.super.eis.support".equals(name)
                    || "com.oplus.feature.video.eis.support".equals(name)
                    || "com.oplus.feature.front.eis.support".equals(name))&&type==Boolean.class){
                Object presenter=invoke(chain,"getThisObject");
                String camera="com.oplus.feature.front.eis.support".equals(name)?"1":String.valueOf(invoke(presenter,"getCameraId"));
                boolean enabled=VideoCompat.supportsEis(camera);
                log("Host EIS feature default: camera="+camera+" mode="+invoke(presenter,"getCameraMode")+" key="+name+" enabled="+enabled);
                return enabled;
            }
            return invoke(chain,"proceed");
        });
        add(module,loader,"com.oplus.ocs.camera.ipuapi.process.watermark.WatermarkProcessUnit","initWithoutAPS",chain -> {
            Object result=invoke(chain,"proceed");
            OriginalWatermark.initializePreview(invoke(chain,"getThisObject"),invoke(chain,"getArg",0),invoke(chain,"getArg",1),loader);
            return result;
        });
        add(module,loader,"com.oplus.ocs.camera.ipuapi.process.watermark.WatermarkProcessUnit","processOldWatermarkForGallery",chain ->
                OriginalWatermark.preview(invoke(chain,"getThisObject"),invoke(chain,"getArg",1),invoke(chain,"getArg",2),loader));
        add(module,loader,"com.oplus.ocs.camera.consumer.ConsumerImpl$InnerCameraPictureCallbackAdapter$5","run",chain -> {
            Object task=invoke(chain,"getThisObject");
            Object captureResult=field(task,"val$captureResult");
            if(captureResult!=null)NightCompat.audit(captureResult);
            Object previous=CameraCompat.beginCapture(task);
            try { return invoke(chain,"proceed"); } finally { CameraCompat.endCapture(previous); }
        });
        add(module,loader,"com.oplus.ocs.camera.consumer.ConsumerImpl$InnerCameraPictureCallbackAdapter","startCapture",chain -> {
            CameraCompat.startCapture(invoke(chain,"getThisObject")); return invoke(chain,"proceed");
        });
        add(module,loader,"com.oplus.ocs.camera.appinterface.CameraPictureCallbackAdapter$PictureResult$Builder","build",chain -> {
            CameraCompat.completeBuilder(invoke(chain,"getThisObject")); return invoke(chain,"proceed");
        });
        for(String method:new String[]{"getConfigBooleanValue","d"})
            add(module,loader,"com.oplus.camera.configure.CameraConfig",method,chain -> {
                 Object key=invoke(chain,"getArg",0);
                 if("com.oplus.camera.feature.capture_defer.support".equals(key)
                         || "com.oplus.camera.feature.capture_defer.all.user.support".equals(key)) return false;
                 Boolean override=key instanceof String?ConfigCompat.override((String)key):null;
                return override!=null?override:invoke(chain,"proceed");
            });
        add(module,loader,"com.oplus.ocs.camera.consumer.apsAdapter.config.AlgoSwitchConfig","getPreviewConfig",chain -> {
            Object result=invoke(chain,"proceed");
            Object[] args=(Object[])invoke(chain,"getArgs");
            if(result==null && args.length>2) return ConfigCompat.fallbackPreview((String)args[0],((Number)args[1]).intValue());
            return result;
        });
        add(module,loader,"kn.q0","Ej",chain ->
                VideoEncoderCompat.select(invoke(chain,"getThisObject"),(String)invoke(chain,"proceed")));
        add(module,loader,"kn.q0","X6",chain ->
                VideoEncoderCompat.size(invoke(chain,"getThisObject"),(String)invoke(chain,"proceed")));
        add(module,loader,"jn.b0","l",VideoEncoderCompat::surface);
        add(module,loader,"jn.k0","f",VideoEncoderCompat::prepare);
        add(module,loader,"kn.q0","b4",chain -> VideoCompat.encoderFps(invoke(chain,"getThisObject"),((Number)invoke(chain,"proceed")).intValue()));
        add(module,loader,"kn.q0","Gj",chain -> {
            Object original=invoke(chain,"proceed");
            if("video_size_4kuhd".equals(invoke(chain,"getArg",0))
                    || Integer.valueOf(60).equals(invoke(invoke(chain,"getThisObject"),"Cj"))) {
                log("Host video app preview: 1280x720; encoder dimensions are unchanged");
                return Class.forName("android.util.Size").getConstructor(int.class,int.class).newInstance(1280,720);
            }
            return original;
        });
        add(module,loader,"com.oplus.ocs.camera.producer.mode.VideoMode","getUseCase",chain -> {
            Object original=invoke(chain,"proceed");
            Object mode=invoke(chain,"getThisObject");
            String camera=(String)invoke(chain,"getArg",1);
            if(Boolean.TRUE.equals(invoke(mode,"is4k60fps",camera))
                    && ("video_recorder_snapshot_case".equals(original)||"preset_video_recorder_snapshot_case".equals(original))) {
                log("Host 4K60: use the two-stream recorder session without donor snapshot buffers");
                return "recorder_video_case";
            }
            return original;
        });
        add(module,loader,"com.oplus.ocs.camera.producer.mode.VideoMode","updateStageParameterBuilder",chain -> {
            Object value=invoke(chain,"proceed");
            VideoCompat.update(invoke(chain,"getThisObject"),invoke(chain,"getArg",0),(String)invoke(chain,"getArg",1),(String)invoke(chain,"getArg",2));
            return value;
        });
    }
    public static Object buildRequest(Object builder) throws Throwable {
        Object request=invoke(builder,"build");
        return NightCompat.update(builder,request)?invoke(builder,"build"):request;
    }
    public static String livePhotoCacheRoot() {
        try {
            File root=new File((File)invoke(context,"getCacheDir"),"camera_process");
            if(!root.isDirectory()&&!root.mkdirs())throw new IOException("Live Photo cache directory");
            log("Host Live Photo cache: "+root.getAbsolutePath());
            return root.getAbsolutePath()+File.separator;
        } catch(Throwable error) {throw new IllegalStateException("Cannot create private Live Photo cache",error);}
    }
    public static Object optionalCaptureResult(Object result,Object key) throws Throwable {
        try {return invoke(result,"get",key);}
        catch(IllegalArgumentException missing) {
            String name=String.valueOf(invoke(key,"getName"));
            if(name.startsWith("android.")||missing.getMessage()==null
                    ||!missing.getMessage().contains("Could not find tag for key"))throw missing;
            // Only PanoExifUtil uses this bridge. Its existing builder accepts
            // absent optional vendor fields and keeps real standard aperture.
            if(absentPanoramaKeys.add(name))log("Panorama optional host metadata absent: "+name);
            return null;
        }
    }
    public static boolean putSystemInt(Object resolver,String key,int value) throws Throwable {
        if("oplus.camera.flash".equals(key)) return false;
        return Boolean.TRUE.equals(invoke(Class.forName("android.provider.Settings$System"),"putInt",resolver,key,value));
    }
    public static void addKeyguardListener(Object manager,Object executor,Object listener) throws Throwable {
        try { invoke(manager,"addKeyguardLockedStateListener",executor,listener); }
        catch(SecurityException unavailable) {log("Using standard keyguard queries without privileged listener");}
    }
    public static void removeKeyguardListener(Object manager,Object listener) throws Throwable {
        try { invoke(manager,"removeKeyguardLockedStateListener",listener); }
        catch(SecurityException unavailable) { }
    }
    public static Object characteristic(Object characteristics,Object key) throws Throwable {
        String name=String.valueOf(invoke(key,"getName"));
        try {return invoke(characteristics,"get",key);}
        catch(IllegalArgumentException missing) {
            if("com.oplus.supported.cameraid.type".equals(name)) {
                Object facingKey=Class.forName("android.hardware.camera2.CameraCharacteristics").getField("LENS_FACING").get(null);
                Object facing=invoke(characteristics,"get",facingKey);
                return new int[]{Integer.valueOf(0).equals(facing)?1:0};
            }
            return null;
        }
    }
}
