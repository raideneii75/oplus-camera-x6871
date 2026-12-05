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
        if("com.oplus.feature.video.super.eis.4k.support".equals(key)
                || "com.oplus.feature.video.super.eis.all.fps.support".equals(key)
                || "com.oplus.feature.video.eis.fps.setting.suppot".equals(key)
                || "com.oplus.camera.livephoto.enable.eis".equals(key)
                || "com.oplus.camera.livephoto.enable.frc".equals(key)
                || "com.oplus.camera.livephoto.enable.pack.p010".equals(key))return false;
        if("com.oplus.feature.video.4k.60fps.support".equals(key))return VideoCompat.supportsRear4k60();
        if("com.oplus.camera.livephoto.support".equals(key)
                || "com.oplus.feature.video.eis.support".equals(key)
                || "com.oplus.feature.video.4k.support".equals(key)
                || "com.oplus.feature.googlelens.support".equals(key)
                || "com.oplus.feature.super.text.cpu.process".equals(key))return true;
        return null;
    }
}
