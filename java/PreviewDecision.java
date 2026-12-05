package oplusfix;
import java.lang.reflect.*;
import static oplusfix.FeatureCompat.*;
/** Single-frame contract for the SDK's existing APS-free Camera2 path. */
public final class PreviewDecision {
    private static void set(Object object,String name,Object value)throws Exception {
        Field f=object.getClass().getField(name);f.set(object,value);
    }
    public static void apply(Object builder,Object tag,ClassLoader loader)throws Throwable {
        if(tag==null)return;
        Object decision=Class.forName("com.oplus.ocs.camera.consumer.apsAdapter.adapter.ApsAdapterDecision$DecisionResult",false,loader).getConstructor().newInstance();
        Object camera=field(tag,"mRearFrontCameraId");
        set(decision,"mCameraId",camera);
        set(decision,"mCaptureMode",invoke(Class.forName("com.oplus.ocs.camera.consumer.ApsDataConvert",false,loader),"getApsModeName",field(tag,"mCaptureMode"),camera));
        set(decision,"mRequestFormat",35);
        set(decision,"mRequestFormatList",new int[]{35});
        set(decision,"mMultiFrameCount",1);
        set(decision,"mCaptureEVList",new int[]{0});
        set(decision,"mSensorMask",new int[]{1,1});
        invoke(builder,"setApsDecisionResult",decision);
    }
}
