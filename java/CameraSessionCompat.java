package oplusfix;

import static oplusfix.FeatureCompat.*;

/** Close an outgoing session before its replacement or camera-device teardown. */
public final class CameraSessionCompat {
    public static void closeForReplacement(Object session)throws Throwable {
        try {
            // Camera2Impl releases its old surfaces and may close the device
            // immediately afterwards. Ordinary close() queues an unconfigure
            // task which can reach the MTK service after that disconnect.
            // The framework's replacement-close drains captures/callbacks but
            // skips this redundant unconfigure, as createCaptureSession does.
            session.getClass().getMethod("replaceSessionClose");
        }catch(NoSuchMethodException unavailable){
            invoke(session,"close");
            return;
        }
        invoke(session,"replaceSessionClose");
        log("Host camera session: replacement close; deferred unconfigure skipped");
    }
}
