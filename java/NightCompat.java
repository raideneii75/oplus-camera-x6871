package oplusfix;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import static oplusfix.FeatureCompat.*;

/** Night controls from the installed Transsion stock camera's Camera2 contract. */
public final class NightCompat {
    private static final Map<String,Caps> cameras=new ConcurrentHashMap<>();
    private static final Set<String> logged=Collections.newSetFromMap(new ConcurrentHashMap<String,Boolean>());
    private static final Set<Object> nativeJpegs=Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<Object,Boolean>()));
    private static final class Caps {
        final Set<String> requests=new HashSet<>();
        String nightKey,detectKey;
        boolean sceneNight;
        boolean jpeg;
        Object fpsRange;
    }
    private static Object key(String owner,String name,Class<?> type)throws Throwable {
        return Class.forName("android.hardware.camera2."+owner+"$Key")
                .getConstructor(String.class,Class.class).newInstance(name,type);
    }
    private static Object standard(String owner,String name)throws Throwable {
        return Class.forName("android.hardware.camera2."+owner).getField(name).get(null);
    }
    private static boolean contains(Object values,int value) {
        if(values instanceof int[])for(int item:(int[])values)if(item==value)return true;
        return false;
    }
    private static boolean advertised(Object characteristics,String name) {
        try{return contains(invoke(characteristics,"get",key("CameraCharacteristics",name,int[].class)),1);}
        catch(Throwable ignored){return false;}
    }
    private static Caps capabilities(String id)throws Throwable {
        Caps cached=cameras.get(id);if(cached!=null)return cached;
        Object manager=invoke(PortRuntime.context,"getSystemService","camera");
        Object c=invoke(manager,"getCameraCharacteristics",id);
        Caps caps=new Caps();
        Object keys=invoke(c,"getAvailableCaptureRequestKeys");
        if(keys instanceof List<?>)for(Object k:(List<?>)keys)caps.requests.add(String.valueOf(invoke(k,"getName")));
        if(caps.requests.contains("com.transsion.supernightMode")
                && advertised(c,"com.transsion.availsupernightMode")){
            caps.nightKey="com.transsion.supernightMode";
        }else if(caps.requests.contains("com.transsion.megSuperlowlightMode")
                && advertised(c,"com.transsion.availmegSuperlowlightMode")){
            caps.nightKey="com.transsion.megSuperlowlightMode";
        }
        if(caps.nightKey!=null){
            String detect=caps.nightKey.contains("megSuper")
                    ?"com.transsion.megSuperlowlightdetectMode":"com.transsion.supernightdetectMode";
            String available=caps.nightKey.contains("megSuper")
                    ?"com.transsion.availmegSuperlowlightdetectMode":"com.transsion.availsupernightdetectMode";
            if(caps.requests.contains(detect)&&advertised(c,available))caps.detectKey=detect;
        }
        try{
            Object map=invoke(c,"get",standard("CameraCharacteristics","SCALER_STREAM_CONFIGURATION_MAP"));
            caps.jpeg=contains(invoke(map,"getOutputFormats"),256);
        }catch(Throwable ignored){}
        try{
            int night=((Number)Class.forName("android.hardware.camera2.CaptureRequest").getField("CONTROL_SCENE_MODE_NIGHT").get(null)).intValue();
            caps.sceneNight=caps.requests.contains("android.control.mode")&&caps.requests.contains("android.control.sceneMode")
                    && contains(invoke(c,"get",standard("CameraCharacteristics","CONTROL_AVAILABLE_SCENE_MODES")),night);
        }catch(Throwable ignored){}
        if(caps.requests.contains("android.control.aeTargetFpsRange")){
            if("com.transsion.megSuperlowlightMode".equals(caps.nightKey)){
                // Stock PlatformCamera2Impl.setTargetFpsRange uses [3,30] for Meg Night.
                caps.fpsRange=Class.forName("android.util.Range").getConstructor(Comparable.class,Comparable.class).newInstance(3,30);
            }else try{
                Object[] ranges=(Object[])invoke(c,"get",standard("CameraCharacteristics","CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES"));
                int lowest=30;
                if(ranges!=null)for(Object range:ranges){
                    int lower=((Number)invoke(range,"getLower")).intValue();
                    int upper=((Number)invoke(range,"getUpper")).intValue();
                    if(lower>0&&lower<lowest&&upper<=30){lowest=lower;caps.fpsRange=range;}
                }
            }catch(Throwable ignored){}
        }
        cameras.put(id,caps);
        log("Night capabilities: camera="+id+" vendor="+caps.nightKey+" detect="+caps.detectKey+" sceneNight="+caps.sceneNight+" fps="+caps.fpsRange+" stockJpeg="+caps.jpeg);
        return caps;
    }
    public static boolean isNight(Object tag) {
        try{
            String mode=String.valueOf(field(tag,"mCaptureMode"));
            return "night".equals(mode)||"night_mode".equals(mode);
        }catch(Throwable ignored){return false;}
    }
    public static boolean useStockJpeg(String camera) {
        if(camera.startsWith("rear"))camera="0";
        else if(camera.startsWith("front"))camera="1";
        try{Caps caps=capabilities(camera);return caps.nightKey!=null&&caps.jpeg;}
        catch(Throwable error){return false;}
    }
    public static boolean jpegSurface(String surface,String cameraType,String camera) {
        if(!("capture".equals(surface)||"capture_yuv".equals(surface)))return false;
        boolean jpeg=useStockJpeg(camera)||useStockJpeg(cameraType);
        String state="Stock Night stream: surface="+surface+" cameraType="+cameraType+" camera="+camera+" format="+(jpeg?256:35);
        if(logged.add(state))log(state);
        return jpeg;
    }
    public static int requestFormat(Object tag) {
        try{if(isNight(tag)&&useStockJpeg(String.valueOf(field(tag,"mCameraId"))))return 256;}
        catch(Throwable ignored){}
        return 35;
    }
    public static void prepareTag(Object tag) {
        if(requestFormat(tag)!=256)return;
        try{
            tag.getClass().getField("mRequestFormat").setInt(tag,256);
            tag.getClass().getField("mRequestFormatList").set(tag,new int[]{256});
            int template=tag.getClass().getField("mCaptureIntent").getInt(tag);
            tag.getClass().getField("mCaptureIntent").setInt(tag,2);
            if(logged.add("capture-template:"+template))log("Stock Night capture template: "+template+" -> 2 (stock still capture)");
        }catch(Throwable error){error("Stock Night JPEG tag adaptation failed",error);}
    }
    /** Copy a HAL JPEG plane unchanged; the donor helper otherwise assumes sensor YUV. */
    public static Object jpegImage(Object image,String cameraType,ClassLoader loader)throws Throwable {
        Object[] planes=(Object[])invoke(image,"getPlanes");
        if(planes==null||planes.length!=1)throw new IllegalArgumentException("Expected one JPEG plane");
        java.nio.ByteBuffer buffer=((java.nio.ByteBuffer)invoke(planes[0],"getBuffer")).duplicate();
        byte[] jpeg=new byte[buffer.remaining()];buffer.get(jpeg);
        if(jpeg.length<4||jpeg[0]!=(byte)255||jpeg[1]!=(byte)216)
            throw new IllegalArgumentException("HAL JPEG plane has no JPEG header");
        int width=((Number)invoke(image,"getWidth")).intValue();
        int height=((Number)invoke(image,"getHeight")).intValue();
        Object dimensions=Class.forName("android.graphics.BitmapFactory$Options").getConstructor().newInstance();
        dimensions.getClass().getField("inJustDecodeBounds").setBoolean(dimensions,true);
        invoke(Class.forName("android.graphics.BitmapFactory"),"decodeByteArray",jpeg,0,jpeg.length,dimensions);
        width=dimensions.getClass().getField("outWidth").getInt(dimensions);
        height=dimensions.getClass().getField("outHeight").getInt(dimensions);
        if(width<=0||height<=0)throw new IllegalArgumentException("Invalid HAL JPEG dimensions");
        long timestamp=((Number)invoke(image,"getTimestamp")).longValue();
        Class<?> type=Class.forName("com.oplus.ocs.camera.common.util.CameraImage",false,loader);
        Object result=type.getConstructor(byte[].class,Class.forName("android.hardware.HardwareBuffer"),
                int.class,int.class,int.class,int.class,int.class,int.class,long.class,boolean.class,
                String.class,int.class,int.class,long.class,int.class)
                .newInstance(jpeg,null,256,width,height,width,height,0,timestamp,false,cameraType,4,-1,(long)jpeg.length,0);
        nativeJpegs.add(result);
        log("Stock Night HAL JPEG copied: timestamp="+timestamp+" size="+width+"x"+height+" bytes="+jpeg.length);
        return result;
    }
    public static boolean isNativeJpeg(Object image) {return nativeJpegs.contains(image);}
    /** A HAL JPEG may already have rotated pixels, unlike the donor's YUV conversion. */
    public static int jpegRotation(byte[] jpeg,ClassLoader loader)throws Throwable {
        Class<?> type=Class.forName("com.oplus.exif.OplusExifInterface",true,loader);
        Object exif=type.getConstructor().newInstance();invoke(exif,"readExif",jpeg);
        Object value=invoke(exif,"getTagIntValue",type.getField("TAG_ORIENTATION").getInt(null));
        int orientation=value instanceof Number?((Number)value).intValue():1;
        return orientation==6?90:orientation==3?180:orientation==8?270:0;
    }
    private static void vendor(Object builder,Caps caps,String name,int value)throws Throwable {
        if(caps.requests.contains(name))invoke(builder,"set",key("CaptureRequest",name,int[].class),new int[]{value});
    }
    /** Invoked on the finished SDK request, after all donor parameter overrides. */
    public static boolean update(Object builder,Object request) {
        try{
            Object tag=invoke(request,"getTag");
            if(tag==null||!tag.getClass().getName().equals("com.oplus.ocs.camera.common.util.CameraRequestTag"))return false;
            String mode=String.valueOf(field(tag,"mCaptureMode"));
            if(!isNight(tag))return false;
            String id=String.valueOf(field(tag,"mCameraId"));
            Caps caps=capabilities(id);
            boolean changed=false;
            if(caps.nightKey!=null){
                // Stock val_super_night: setAppMode(13), plugin(1), camera mode(17).
                vendor(builder,caps,"com.transsion.cameraMode",13);
                vendor(builder,caps,"com.transsion.3rdpluginenable",1);
                vendor(builder,caps,"com.transsion.transsioncameramode",17);
                vendor(builder,caps,"com.transsion.professionalMode",0);
                if("com.transsion.megSuperlowlightMode".equals(caps.nightKey)){
                    // Stock selects Meg Night explicitly and clears competing automatic night paths.
                    vendor(builder,caps,"com.transsion.supernightMode",0);
                    vendor(builder,caps,"com.transsion.lowLightMode",0);
                    vendor(builder,caps,"com.transsion.nighthawkmode",0);
                    if(caps.requests.contains("com.mediatek.control.capture.zsl.mode"))
                        invoke(builder,"set",key("CaptureRequest","com.mediatek.control.capture.zsl.mode",byte[].class),new byte[]{1});
                }
                invoke(builder,"set",key("CaptureRequest",caps.nightKey,int[].class),new int[]{1});
                if(caps.detectKey!=null)invoke(builder,"set",key("CaptureRequest",caps.detectKey,int[].class),new int[]{1});
                // Stock leaves auto AE/AWB in charge; it does not synthesize a long exposure.
                if(caps.requests.contains("android.control.mode"))invoke(builder,"set",standard("CaptureRequest","CONTROL_MODE"),1);
                if(caps.requests.contains("android.control.aeMode"))invoke(builder,"set",standard("CaptureRequest","CONTROL_AE_MODE"),1);
                if(requestFormat(tag)==256&&"CAPTURE".equals(String.valueOf(field(tag,"mRequestMode")))){
                    if(caps.requests.contains("android.control.captureIntent")){
                        Object intent=invoke(builder,"get",standard("CaptureRequest","CONTROL_CAPTURE_INTENT"));
                        if(logged.add("capture-intent:"+intent))log("Stock Night capture intent: "+intent+" -> 2");
                        invoke(builder,"set",standard("CaptureRequest","CONTROL_CAPTURE_INTENT"),2);
                    }
                    if(caps.requests.contains("android.jpeg.orientation")){
                        int rotation=((Number)field(tag,"mOrientation")).intValue();
                        invoke(builder,"set",standard("CaptureRequest","JPEG_ORIENTATION"),(rotation%360+360)%360);
                    }
                    if(caps.requests.contains("android.jpeg.quality"))invoke(builder,"set",standard("CaptureRequest","JPEG_QUALITY"),(byte)95);
                }
                changed=true;
            }else if(caps.sceneNight){
                Object night=standard("CaptureRequest","CONTROL_SCENE_MODE_NIGHT");
                invoke(builder,"set",standard("CaptureRequest","CONTROL_MODE"),2);
                invoke(builder,"set",standard("CaptureRequest","CONTROL_SCENE_MODE"),night);
                changed=true;
            }
            if(caps.fpsRange!=null){
                invoke(builder,"set",standard("CaptureRequest","CONTROL_AE_TARGET_FPS_RANGE"),caps.fpsRange);
                changed=true;
            }
            if(changed&&caps.requests.contains("android.control.aeLock"))
                invoke(builder,"set",standard("CaptureRequest","CONTROL_AE_LOCK"),false);
            if(changed&&caps.requests.contains("android.control.awbLock"))
                invoke(builder,"set",standard("CaptureRequest","CONTROL_AWB_LOCK"),false);
            String state="Night controls: camera="+id+" mode="+mode+" request="+field(tag,"mRequestMode")
                    +" vendor="+caps.nightKey+" sceneNight="+caps.sceneNight+" fps="+caps.fpsRange+" format="+requestFormat(tag)+" applied="+changed;
            if(logged.add(state))log(state);
            return changed;
        }catch(Throwable error){error("Night request adaptation failed",error);return false;}
    }
    /** Metadata evidence only; no fabricated exposure, ISO, or algorithm result. */
    public static void audit(Object result) {
        try{
            Object request=invoke(result,"getRequest"),tag=invoke(request,"getTag");
            if(!isNight(tag))return;
            String phase=String.valueOf(field(tag,"mRequestMode"));
            long frame=((Number)invoke(result,"getFrameNumber")).longValue();
            if(!"CAPTURE".equals(phase)&&frame%60!=0)return;
            StringBuilder text=new StringBuilder("Stock Night result: request=").append(phase).append(" frame=").append(frame);
            for(String name:new String[]{"SENSOR_EXPOSURE_TIME","SENSOR_SENSITIVITY","CONTROL_AE_STATE","CONTROL_AE_TARGET_FPS_RANGE"}){
                try{text.append(' ').append(name).append('=').append(invoke(result,"get",standard("CaptureResult",name)));}catch(Throwable ignored){}
            }
            Object keys=invoke(result,"getKeys");
            if(keys instanceof List<?>)for(Object k:(List<?>)keys){
                String name=String.valueOf(invoke(k,"getName"));
                if(name.startsWith("com.transsion.")&&(name.toLowerCase(Locale.ROOT).contains("night")||name.toLowerCase(Locale.ROOT).contains("lowlight"))){
                    Object value=invoke(result,"get",k);
                    text.append(' ').append(name).append('=').append(value instanceof int[]?Arrays.toString((int[])value):String.valueOf(value));
                }
            }
            log(text.toString());
        }catch(Throwable error){if(logged.add("result-audit-error"))error("Night metadata audit failed",error);}
    }
}
