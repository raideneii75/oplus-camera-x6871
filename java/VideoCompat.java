package oplusfix;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import static oplusfix.FeatureCompat.*;

/** Camera-scoped host video controls; crop zoom and EIS do not require OIS. */
public final class VideoCompat {
    private static final Map<String,Caps> cameras=new ConcurrentHashMap<>();
    private static volatile String lastState;
    private static volatile Boolean x6871;
    private static final class Caps {
        final Set<String> requests=new HashSet<>();
        boolean ois,anti,hfps,uhd60,standardEis;
        float maxDigitalZoom=1f;
    }
    private static Object key(String type,String name,Class<?> valueType)throws Throwable {
        return Class.forName("android.hardware.camera2."+type+"$Key")
                .getConstructor(String.class,Class.class).newInstance(name,valueType);
    }
    private static Object characteristic(Object c,String name)throws Throwable {
        return invoke(c,"get",key("CameraCharacteristics",name,int[].class));
    }
    private static Object standardCharacteristic(Object c,String name)throws Throwable {
        Object k=Class.forName("android.hardware.camera2.CameraCharacteristics").getField(name).get(null);
        return invoke(c,"get",k);
    }
    private static boolean one(Object v) {
        if(v instanceof int[])for(int n:(int[])v)if(n==1)return true;
        return false;
    }
    private static Caps capabilities(String id)throws Throwable {
        Caps known=cameras.get(id);if(known!=null)return known;
        Object app=PortRuntime.context;
        if(app==null)throw new IllegalStateException("Application context is not ready");
        Object manager=invoke(app,"getSystemService","camera");
        Object c=invoke(manager,"getCameraCharacteristics",id);
        Caps caps=new Caps();
        Object requestKeys=invoke(c,"getAvailableCaptureRequestKeys");
        if(requestKeys instanceof List<?>)for(Object k:(List<?>)requestKeys)
            caps.requests.add((String)invoke(k,"getName"));
        try{
            Object zoom=invoke(c,"get",Class.forName("android.hardware.camera2.CameraCharacteristics")
                    .getField("SCALER_AVAILABLE_MAX_DIGITAL_ZOOM").get(null));
            if(zoom instanceof Number && Float.isFinite(((Number)zoom).floatValue()))
                caps.maxDigitalZoom=Math.max(1f,((Number)zoom).floatValue());
        }catch(Throwable ignored){}
        if(caps.maxDigitalZoom<=1f)try{
            Object range=standardCharacteristic(c,"CONTROL_ZOOM_RATIO_RANGE");
            Object upper=range==null?null:invoke(range,"getUpper");
            if(upper instanceof Number && Float.isFinite(((Number)upper).floatValue()))
                caps.maxDigitalZoom=Math.max(1f,((Number)upper).floatValue());
        }catch(Throwable ignored){}
        try{
            caps.standardEis=caps.requests.contains("android.control.videoStabilizationMode")
                    && one(standardCharacteristic(c,"CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES"));
        }catch(Throwable ignored){}
        try{caps.ois=one(characteristic(c,"com.transsion.tranOisSupport"));}catch(Throwable ignored){}
        try{caps.anti=one(characteristic(c,"com.transsion.availantivideoMode"));}catch(Throwable ignored){}
        try{caps.hfps=one(characteristic(c,"com.mediatek.streamingfeature.availableHfpsModes"));}catch(Throwable ignored){}
        try{
            int[] limits=(int[])characteristic(c,"com.mediatek.streamingfeature.availableHfpsMaxResolutions");
            if(limits!=null)for(int i=0;i+2<limits.length;i+=3)
                if(limits[i]>=3840&&limits[i+1]>=2160&&limits[i+2]>=60)caps.uhd60=true;
        }catch(Throwable ignored){}
        cameras.put(id,caps);
        log("Host video capabilities: camera="+id+" vendorOis="+caps.ois+" antiVideo="+caps.anti+" standardEis="+caps.standardEis+" hfps="+caps.hfps+" uhd60="+caps.uhd60+" maxDigitalZoom="+caps.maxDigitalZoom);
        try{log("Host video EIS limits: camera="+id+" hfpsEis="+Arrays.toString((int[])characteristic(c,"com.mediatek.streamingfeature.availableHfpsEISMaxResolutions")));}catch(Throwable ignored){}
        return caps;
    }
    /** The donor couples its zoom UI to all-FPS EIS; XOS uses ordinary crop zoom. */
    public static boolean supportsStabilizedZoom(Object mode) {
        try {
            // This is called only at the donor's EIS-specific rear zoom gate.
            // Keep the front-camera and all other mode restrictions in place.
            if(Boolean.TRUE.equals(invoke(mode,"isFrontCamera")))return false;
            Caps caps=capabilities("0");
            return Float.isFinite(caps.maxDigitalZoom) && caps.maxDigitalZoom>1f
                    && caps.requests.contains("android.scaler.cropRegion");
        }catch(Throwable error){error("Stabilized zoom capability check failed",error);return false;}
    }
    public static boolean supportsEis(String camera) {
        try {
            Caps caps=capabilities(camera);
            return (caps.anti && caps.requests.contains("com.transsion.antivideoMode")) || caps.standardEis;
        }catch(Throwable ignored){return false;}
    }
    public static boolean supportsRear4k60(){try{return capabilities("0").uhd60;}catch(Throwable ignored){return false;}}
    static boolean isX6871(String device) {
        return "Infinix-X6871".equalsIgnoreCase(device)||"X6871".equalsIgnoreCase(device);
    }
    private static boolean hostX6871() {
        Boolean known=x6871;if(known!=null)return known;
        try{x6871=isX6871(String.valueOf(Class.forName("android.os.Build").getField("DEVICE").get(null)));}
        catch(Throwable ignored){return false;}
        return x6871;
    }
    public static boolean supportsRear60Eis() {
        try {
            Caps caps=capabilities("0");
            return hostX6871() && caps.anti && caps.hfps
                    && caps.requests.contains("com.transsion.antivideoMode")
                    && caps.requests.contains("com.mediatek.streamingfeature.hfpsMode");
        }catch(Throwable ignored){return false;}
    }
    public static boolean supportsRear4kEis() {
        try{return supportsRear60Eis()&&capabilities("0").uhd60;}
        catch(Throwable ignored){return false;}
    }
    public static boolean useSmallPreview(Object mode,String cameraType)throws Throwable {
        if(!hostX6871() || !cameraType.startsWith("rear"))
            return Boolean.TRUE.equals(invoke(mode,"is4k60fps",cameraType));
        if(Boolean.TRUE.equals(invoke(mode,"is4K",cameraType)))return true;
        Object config=invoke(mode,"getConfigureParameter",cameraType);
        Class<?> keys=Class.forName("com.oplus.ocs.camera.metadata.UConfigureKeys",true,mode.getClass().getClassLoader());
        return "video_60fps".equals(invoke(config,"get",keys.getField("VIDEO_FPS").get(null)));
    }
    static boolean electronicStabilization(String camera,boolean requested,int fps,boolean ultraHd) {
        if(!requested || (fps!=30 && fps!=60))return false;
        if(fps==30 && !ultraHd)return true;
        if(!"0".equals(camera))return false;
        // Keep build31's independent vendor EIS/hfps controls on this host.
        // The extension is limited to X6871 rear recording, not other devices.
        return ultraHd?supportsRear4kEis():supportsRear60Eis();
    }
    public static int encoderFps(Object mode,int original) {
        try {
            int selected=((Number)invoke(mode,"Cj")).intValue();
            if(selected==30||selected==60){log("Encoder FPS: original="+original+" selected="+selected);return selected;}
        }catch(Throwable error){error("Encoder FPS selection failed",error);}
        return original;
    }
    private static void vendor(Object builder,Caps caps,String name,int value)throws Throwable {
        if(caps.requests.contains(name))invoke(builder,"set",key("CaptureRequest",name,int[].class),new int[]{value});
    }
    public static void update(Object mode,Object builder,String stage,String cameraType) {
        try {
            String id=cameraType.startsWith("front")?"1":"0";
            Caps caps=capabilities(id);
            Object config=invoke(mode,"getConfigureParameter",cameraType);
            ClassLoader loader=mode.getClass().getClassLoader();
            Class<?> keys=Class.forName("com.oplus.ocs.camera.metadata.UConfigureKeys",true,loader);
            Object fps=invoke(config,"get",keys.getField("VIDEO_FPS").get(null));
            Object stabilization=invoke(config,"get",keys.getField("VIDEO_STABILIZATION_MODE").get(null));
            int rate="video_60fps".equals(fps)?60:30;
            boolean requested="super_stabilization".equals(stabilization)
                    || "video_stabilization".equals(stabilization)||"super_stabilization_front".equals(stabilization);
            boolean ultraHd=Boolean.TRUE.equals(invoke(mode,"is4K",cameraType));
            boolean enabled=electronicStabilization(id,requested,rate,ultraHd);
            boolean vendorEis=caps.anti && caps.requests.contains("com.transsion.antivideoMode");
            boolean eis=enabled && (vendorEis || caps.standardEis);
            vendor(builder,caps,"com.mediatek.streamingfeature.hfpsMode",rate==60&&caps.hfps?1:0);
            vendor(builder,caps,"com.transsion.antivideoMode",enabled&&vendorEis?1:0);
            if(hostX6871() && "0".equals(id)
                    && "com.oplus.ocs.camera.producer.mode.VideoMode".equals(mode.getClass().getName())){
                // Stock Video uses CamMode(val_anti_video)=3001 for EIS, while
                // its base Transsion mode remains video=9. These request values
                // were read from this host's stock 1080p60 EIS recording.
                vendor(builder,caps,"com.transsion.cameraMode",eis?3001:9);
                vendor(builder,caps,"com.transsion.transsioncameramode",9);
                vendor(builder,caps,"com.transsion.3rdpluginenable",0);
                vendor(builder,caps,"com.transsion.professionalMode",0);
            }
            if(caps.requests.contains("android.control.videoStabilizationMode")){
                Object standard=Class.forName("android.hardware.camera2.CaptureRequest")
                        .getField("CONTROL_VIDEO_STABILIZATION_MODE").get(null);
                invoke(builder,"set",standard,enabled&&!vendorEis&&caps.standardEis?1:0);
            }
            // Stock keeps physical OIS active independently of its electronic stabilizer.
            if(caps.ois){
                vendor(builder,caps,"com.transsion.tranOisMode",3);
                Object ois=Class.forName("android.hardware.camera2.CaptureRequest").getField("LENS_OPTICAL_STABILIZATION_MODE").get(null);
                invoke(builder,"set",ois,1);
            }
            Class<?> range=Class.forName("android.util.Range");
            Object fixed=range.getConstructor(Comparable.class,Comparable.class).newInstance(rate,rate);
            Object ae=Class.forName("android.hardware.camera2.CaptureRequest").getField("CONTROL_AE_TARGET_FPS_RANGE").get(null);
            invoke(builder,"set",ae,fixed);
            String state="Host video controls: stage="+stage+" camera="+id+" fps="+rate+" stabilization="+stabilization+" antiVideo="+(enabled&&vendorEis)+" standardEis="+(enabled&&!vendorEis&&caps.standardEis)+" eis="+eis+" vendorOis="+caps.ois+" ultraHd="+ultraHd;
            if(!state.equals(lastState)){lastState=state;log(state);}
        }catch(Throwable error){error("Host video controls failed",error);}
    }
    private static String read(Object object,String type,String name,Class<?> valueType) {
        try {
            Object value=invoke(object,"get",key(type,name,valueType));
            return value instanceof int[]?Arrays.toString((int[])value):String.valueOf(value);
        }catch(Throwable ignored){return "unavailable";}
    }
    public static void audit(Object result) {
        try {
            Object request=invoke(result,"getRequest");
            log("Video request audit: ois="+read(request,"CaptureRequest","android.lens.opticalStabilizationMode",Integer.class)
                    +" vendorOis="+read(request,"CaptureRequest","com.transsion.tranOisMode",int[].class)
                    +" antiVideo="+read(request,"CaptureRequest","com.transsion.antivideoMode",int[].class)
                    +" hfps="+read(request,"CaptureRequest","com.mediatek.streamingfeature.hfpsMode",int[].class)
                    +" resultOis="+read(result,"CaptureResult","android.lens.opticalStabilizationMode",Integer.class)
                    +" resultAnti="+read(result,"CaptureResult","com.transsion.antivideoMode",int[].class)
                    +" standardEis="+read(request,"CaptureRequest","android.control.videoStabilizationMode",Integer.class)
                    +" resultEis="+read(result,"CaptureResult","android.control.videoStabilizationMode",Integer.class)
                    +" cameraMode="+read(request,"CaptureRequest","com.transsion.cameraMode",int[].class)
                    +" resultCameraMode="+read(result,"CaptureResult","com.transsion.cameraMode",int[].class)
                    +" hostMode="+read(request,"CaptureRequest","com.transsion.transsioncameramode",int[].class)
                    +" plugin="+read(request,"CaptureRequest","com.transsion.3rdpluginenable",int[].class)
                    +" captureIntent="+read(request,"CaptureRequest","android.control.captureIntent",Integer.class));
        }catch(Throwable error){error("Video request audit failed",error);}
    }
}
