import java.lang.reflect.*;
import java.util.*;

/** Read host Camera2 capabilities without opening or changing a camera. */
public class CameraInventory {
    static Object call(Object object, String name, Object... args) throws Exception {
        Class<?> start = object instanceof Class ? (Class<?>) object : object.getClass();
        for (Class<?> c=start;c!=null;c=c.getSuperclass()) for (Method m:c.getDeclaredMethods()) {
            if (!m.getName().equals(name) || m.getParameterCount()!=args.length) continue;
            boolean ok=true;
            for (int i=0;i<args.length;i++) if (args[i]!=null && !m.getParameterTypes()[i].isInstance(args[i])
                    && !(m.getParameterTypes()[i]==int.class && args[i] instanceof Integer)) ok=false;
            if (ok) {m.setAccessible(true);return m.invoke(object instanceof Class?null:object,args);}
        }
        throw new NoSuchMethodException(name);
    }
    static String show(Object value) {
        if(value==null)return "null";
        if(!value.getClass().isArray())return value.toString();
        List<String> values=new ArrayList<>();
        for(int i=0;i<Array.getLength(value);i++)values.add(show(Array.get(value,i)));
        return values.toString();
    }
    public static void main(String[] args) throws Exception {
        Class<?> looper=Class.forName("android.os.Looper");call(looper,"prepareMainLooper");
        Object thread=call(Class.forName("android.app.ActivityThread"),"systemMain");
        Object context=call(thread,"getSystemContext");
        Object manager=call(context,"getSystemService","camera");
        Class<?> ct=Class.forName("android.hardware.camera2.CameraCharacteristics");
        for(String id:(String[])call(manager,"getCameraIdList")) {
            Object c=call(manager,"getCameraCharacteristics",id);
            System.out.println("CAMERA "+id);
            for(String key:new String[]{"LENS_FACING","LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION","CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES","CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES","REQUEST_AVAILABLE_CAPABILITIES"})
                System.out.println(key+"="+show(call(c,"get",ct.getField(key).get(null))));
            for(Object key:(List<?>)call(c,"getKeys")) {
                String name=(String)call(key,"getName");
                if(name.matches("(?i).*(antivideo|eis|ois|hfps|gimbal|video.*size|video.*fps).*"))
                    try{System.out.println(name+"="+show(call(c,"get",key)));}catch(Exception e){System.out.println(name+"="+e);}
            }
            for(Object key:(List<?>)call(c,"getAvailableCaptureRequestKeys")) {
                String name=(String)call(key,"getName");
                if(name.matches("(?i).*(antivideo|stabil|eis|ois|hfps|gimbal).*"))System.out.println("REQUEST_KEY="+name);
            }
            Object map=call(c,"get",ct.getField("SCALER_STREAM_CONFIGURATION_MAP").get(null));
            for(Object size:(Object[])call(map,"getOutputSizes",Class.forName("android.media.MediaRecorder")))
                System.out.println("VIDEO="+size+" MIN_NS="+call(map,"getOutputMinFrameDuration",Class.forName("android.media.MediaRecorder"),size));
            for(int q:new int[]{5,6,8,2005,2006,2008})try {
                Object profile=call(Class.forName("android.media.CamcorderProfile"),"get",Integer.valueOf(id),q);
                System.out.println("PROFILE="+q+" "+profile.getClass().getField("videoFrameWidth").get(profile)+"x"+profile.getClass().getField("videoFrameHeight").get(profile)+" FPS="+profile.getClass().getField("videoFrameRate").get(profile));
            }catch(Exception e){System.out.println("PROFILE="+q+" unavailable");}
        }
        System.exit(0);
    }
}
