package oplusfix;

import static oplusfix.FeatureCompat.*;

/** Adapts the matching Camera2 result to the donor's nanosecond-based shot info. */
public final class WatermarkMetadata {
    private double iso, exposureNs, aperture, focal, equivalent;

    private static double positive(Object value) {
        if(value==null)return Double.NaN;
        try {
            String text=String.valueOf(value).trim();
            String[] fraction=text.split("/",-1);
            double result=fraction.length==2?Double.parseDouble(fraction[0])/Double.parseDouble(fraction[1]):Double.parseDouble(text);
            return result>0 && Double.isFinite(result)?result:Double.NaN;
        }catch(RuntimeException ignored){return Double.NaN;}
    }
    private static Object result(Object capture,String key) {
        if(capture==null)return null;
        try{return invoke(capture,"get",Class.forName("android.hardware.camera2.CaptureResult").getField(key).get(null));}
        catch(Throwable ignored){return null;}
    }
    private static double exif(Object exif,Class<?> type,String key,boolean rational) {
        try{return positive(invoke(exif,rational?"getTagRationalValue":"getTagIntValue",type.getField(key).getInt(null)));}
        catch(Throwable ignored){return Double.NaN;}
    }
    private static double prefer(double value,double fallback) {
        return Double.isFinite(value)?value:fallback;
    }
    public static WatermarkMetadata read(Object capture,Object requestTag,Object exif,Class<?> exifType) {
        WatermarkMetadata info=new WatermarkMetadata();
        info.iso=prefer(positive(result(capture,"SENSOR_SENSITIVITY")),exif(exif,exifType,"TAG_ISO_SPEED_RATINGS",false));
        info.exposureNs=prefer(positive(result(capture,"SENSOR_EXPOSURE_TIME")),exif(exif,exifType,"TAG_EXPOSURE_TIME",true)*1e9);
        info.aperture=prefer(positive(result(capture,"LENS_APERTURE")),exif(exif,exifType,"TAG_F_NUMBER",true));
        info.focal=prefer(positive(result(capture,"LENS_FOCAL_LENGTH")),exif(exif,exifType,"TAG_FOCAL_LENGTH",true));
        info.equivalent=exif(exif,exifType,"TAG_FOCAL_LENGTH_IN_35_MM_FILE",false);
        try {
            // The physical sensor and capture zoom supply the 35 mm equivalent;
            // a donor model's hard-coded focal length would mislabel this phone.
            Object manager=invoke(PortRuntime.context,"getSystemService","camera");
            String cameraId=String.valueOf(field(requestTag,"mCameraId"));
            Object characteristics=invoke(manager,"getCameraCharacteristics",cameraId);
            Class<?> keys=Class.forName("android.hardware.camera2.CameraCharacteristics");
            Object physical=invoke(characteristics,"get",keys.getField("SENSOR_INFO_PHYSICAL_SIZE").get(null));
            double width=((Number)invoke(physical,"getWidth")).doubleValue();
            double height=((Number)invoke(physical,"getHeight")).doubleValue();
            double zoom=prefer(positive(result(capture,"CONTROL_ZOOM_RATIO")),1d);
            if(!Double.isFinite(info.equivalent) && Double.isFinite(info.focal) && width>0 && height>0)
                info.equivalent=info.focal*Math.hypot(36d,24d)/Math.hypot(width,height)*zoom;
            if(!Double.isFinite(info.aperture)) {
                float[] apertures=(float[])invoke(characteristics,"get",keys.getField("LENS_INFO_AVAILABLE_APERTURES").get(null));
                if(apertures!=null && apertures.length==1)info.aperture=positive(apertures[0]);
            }
        }catch(Throwable error){log("Watermark sensor metadata unavailable: "+error);}
        log("Watermark capture metadata: iso="+info.iso+" exposureNs="+info.exposureNs+" aperture="+info.aperture
                +" focalMm="+info.focal+" equivalent35mm="+info.equivalent);
        return info;
    }
    public Object captureInfo(ClassLoader loader) throws Throwable {
        if(!Double.isFinite(iso) || !Double.isFinite(exposureNs) || !Double.isFinite(aperture) || !Double.isFinite(equivalent))
            throw new IllegalStateException("Incomplete capture metadata for donor frame watermark");
        return Class.forName("com.oplus.ocs.camera.ipuapi.process.watermark.entity.WatermarkProcessParameter$CaptureInfo",true,loader)
                .getConstructor(String.class,String.class,String.class,String.class)
                .newInstance(String.valueOf(Math.round(iso)),String.valueOf(Math.round(exposureNs)),String.valueOf(aperture),String.valueOf(Math.round(equivalent)));
    }
    private static void tag(Object exif,Class<?> type,String name,Object value) throws Throwable {
        Object tag=invoke(exif,"buildTag",type.getField(name).getInt(null),value);
        if(tag!=null)invoke(exif,"setTag",tag);
    }
    private static Object rational(ClassLoader loader,double numerator,long denominator) throws Throwable {
        return Class.forName("com.oplus.exif.OplusRational",true,loader).getConstructor(long.class,long.class)
                .newInstance(Math.round(numerator),denominator);
    }
    public void writeExif(Object exif,Class<?> type,ClassLoader loader) {
        try {
            if(Double.isFinite(iso))tag(exif,type,"TAG_ISO_SPEED_RATINGS",(int)Math.round(iso));
            if(Double.isFinite(exposureNs))tag(exif,type,"TAG_EXPOSURE_TIME",rational(loader,exposureNs,1000000000L));
            if(Double.isFinite(aperture))tag(exif,type,"TAG_F_NUMBER",rational(loader,aperture*1000000d,1000000L));
            if(Double.isFinite(focal))tag(exif,type,"TAG_FOCAL_LENGTH",rational(loader,focal*1000000d,1000000L));
            if(Double.isFinite(equivalent))tag(exif,type,"TAG_FOCAL_LENGTH_IN_35_MM_FILE",(int)Math.round(equivalent));
        }catch(Throwable error){error("Capture EXIF metadata could not be retained",error);}
    }
}
