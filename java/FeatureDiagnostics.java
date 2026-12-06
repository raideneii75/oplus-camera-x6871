package oplusfix;

import java.util.*;
import static oplusfix.FeatureCompat.*;

/** Read-only feature evidence, and a single native test-adapter shutter press. */
public final class FeatureDiagnostics {
    public static Object describe(Object adapter,ClassLoader loader)throws Throwable {
        Object mode=invoke(adapter,"getCurrentMode");
        Map<String,Object> state=new LinkedHashMap<>();
        state.put("mode",invoke(mode,"getCurrentModeName"));
        state.put("camera",invoke(mode,"getCameraId"));
        for(String name:new String[]{"pref_live_photo_key","pref_video_super_eis_key","pref_watermark_function_key",
                "pref_video_watermark_key","pref_support_zoom_key"}){
            try{state.put(name,invoke(mode,"getSupportFunction",name));}catch(Throwable error){state.put(name,error.toString());}
        }
        state.put("hostRearEis",VideoCompat.supportsEis("0"));
        state.put("stabilizedCropZoom",VideoCompat.supportsStabilizedZoom(mode));
        if("commonVideo".equals(state.get("mode"))){
            try{
                Object activity=field(adapter,"mActivity");
                Object registry=invoke(Class.forName("qb.t0",false,loader),"y",activity);
                Object presenter=invoke(registry,"p","com.oplus.configure.video.stabilization");
                Map<String,Object> eis=new LinkedHashMap<>();
                for(String name:new String[]{"d","e","h"})eis.put(name,field(presenter,name));
                for(String name:new String[]{"getCameraId","getCameraMode","isFromMainMenuApp","u1","s1"})eis.put(name,invoke(presenter,name));
                state.put("eisPresenter",eis);
            }catch(Throwable error){state.put("eisPresenter",error.toString());}
        }
        state.put("deviceName",WatermarkCompat.currentDeviceName());
        for(String name:new String[]{"getSupportedActionButtonMode","getSupportLivePhoto","getWatermarkApplyMode"}){
            try{Object value=invoke(adapter,name);state.put(name,value instanceof Object[]?Arrays.toString((Object[])value):value);}
            catch(Throwable error){state.put(name,error.toString());}
        }
        return state;
    }
    public static Object capture(Object adapter)throws Throwable {
        Object activity=field(adapter,"mActivity");
        if(invoke(activity,"findViewById",0x7f090684)==null)throw new IllegalStateException("Native shutter view is absent");
        Thread worker=new Thread(() -> {
            try{invoke(adapter,"quickClickForCamPerf",1,0,0,80);}
            catch(Throwable error){error("Native diagnostic shutter failed",error);}
        },"OplusFixSingleShutter");
        worker.setDaemon(true);
        worker.start();
        return "one native shutter press scheduled";
    }
}
