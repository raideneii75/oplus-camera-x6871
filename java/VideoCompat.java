package oplusfix;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import static oplusfix.FeatureCompat.*;

/** Apply X6871 video session controls using its stock camera's vendor contract. */
public final class VideoCompat {
    private static final Map<String,Caps> cameras=new ConcurrentHashMap<>();
    private static volatile String lastState;
    private static final class Caps {
        final Set<String> requests=new HashSet<>();
        boolean ois,anti,hfps,uhd60;
    }
    private static Object key(String type,String name,Class<?> valueType)throws Throwable {
        return Class.forName("android.hardware.camera2."+type+"$Key")
                .getConstructor(String.class,Class.class).newInstance(name,valueType);
    }
    private static Object characteristic(Object c,String name)throws Throwable {
        return invoke(c,"get",key("CameraCharacteristics",name,int[].class));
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
        for(Object k:(List<?>)invoke(c,"getAvailableCaptureRequestKeys"))caps.requests.add((String)invoke(k,"getName"));
        try{caps.ois=one(characteristic(c,"com.transsion.tranOisSupport"));}catch(Throwable ignored){}
        try{caps.anti=one(characteristic(c,"com.transsion.availantivideoMode"));}catch(Throwable ignored){}
        try{caps.hfps=one(characteristic(c,"com.mediatek.streamingfeature.availableHfpsModes"));}catch(Throwable ignored){}
        try{
            int[] limits=(int[])characteristic(c,"com.mediatek.streamingfeature.availableHfpsMaxResolutions");
            if(limits!=null)for(int i=0;i+2<limits.length;i+=3)
                if(limits[i]>=3840&&limits[i+1]>=2160&&limits[i+2]>=60)caps.uhd60=true;
        }catch(Throwable ignored){}
        cameras.put(id,caps);
        log("Host video capabilities: camera="+id+" vendorOis="+caps.ois+" antiVideo="+caps.anti+" hfps="+caps.hfps+" uhd60="+caps.uhd60);
        return caps;
    }
    public static boolean supportsRear4k60(){try{return capabilities("0").uhd60;}catch(Throwable ignored){return false;}}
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
            boolean eis=caps.anti&&("super_stabilization".equals(stabilization)
                    || "video_stabilization".equals(stabilization)||"super_stabilization_front".equals(stabilization));
            vendor(builder,caps,"com.mediatek.streamingfeature.hfpsMode",rate==60&&caps.hfps?1:0);
            vendor(builder,caps,"com.transsion.antivideoMode",eis?1:0);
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
            String state="Host video controls: stage="+stage+" camera="+id+" fps="+rate+" stabilization="+stabilization+" antiVideo="+eis+" vendorOis="+caps.ois;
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
                    +" resultAnti="+read(result,"CaptureResult","com.transsion.antivideoMode",int[].class));
        }catch(Throwable error){error("Video request audit failed",error);}
    }
}
