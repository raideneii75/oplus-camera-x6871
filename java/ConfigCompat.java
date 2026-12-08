package oplusfix;

/** Camera-scoped features supported by the host implementation. */
public final class ConfigCompat {
    private static ClassLoader cameraLoader;
    public static void setLoader(ClassLoader loader) { cameraLoader=loader; }
    public static Object fallbackPreview(String mode,int camera) {
        try {
            Class<?> config=Class.forName("com.oplus.ocs.camera.consumer.apsAdapter.config.AlgoSwitchConfig",false,cameraLoader);
            if(((Number)config.getMethod("getApsMode").invoke(null)).intValue()!=0)return null;
            return config.getMethod("getPreviewConfig",String.class,int.class).invoke(null,mode,camera);
        }catch(Exception ignored){return null;}
    }
    public static Boolean override(String key) {
        if("com.oplus.feature.video.4k.support".equals(key)) {
            Boolean available=VideoEncoderCompat.supports4k();
            return available!=null?available:true;
        }
        if("com.oplus.camera.livephoto.enable.eis".equals(key)
                 || "com.oplus.camera.livephoto.enable.frc".equals(key)
                 || "com.oplus.camera.livephoto.enable.pack.p010".equals(key)
                 || "com.oplus.video.watermark.hal.support".equals(key)
                  || "com.oplus.video.watermark.hal.new.support".equals(key))return false;
        // The X6871 vendor session keeps hfps and electronic stabilization
        // independent, as in build31. Preserve the selected size and rate.
        if("com.oplus.feature.video.super.eis.all.fps.support".equals(key))return VideoCompat.supportsRear60Eis();
        if("com.oplus.feature.video.super.eis.4k.support".equals(key))return VideoCompat.supportsRear4kEis();
        if("com.oplus.feature.video.eis.fps.setting.suppot".equals(key))return true;
        if("com.oplus.feature.video.4k.60fps.support".equals(key))return VideoCompat.supportsRear4k60();
        if("com.oplus.feature.video.super.eis.support".equals(key)
                || "com.oplus.feature.video.eis.support".equals(key))return VideoCompat.supportsEis("0");
        if("com.oplus.feature.front.eis.support".equals(key))return VideoCompat.supportsEis("1");
        if("com.oplus.camera.livephoto.support".equals(key)
                || "com.oplus.camera.low.memory.livephoto.support".equals(key)
                || "com.oplus.video.watermark.support".equals(key)
                || "com.oplus.feature.googlelens.support".equals(key)
                || "com.oplus.feature.super.text.cpu.process".equals(key))return true;
        return null;
    }
}
