package oplusfix;

import java.lang.reflect.*;
import java.util.LinkedHashMap;
import java.util.Map;
import static oplusfix.FeatureCompat.*;

/** Match fallback preview image buffers to their genuine Camera2 frame metadata. */
public final class MotionCompat {
    private static final Map<Long, Object> results = new LinkedHashMap<Long, Object>() {
        protected boolean removeEldestEntry(Map.Entry<Long, Object> entry) { return size() > 90; }
    };
    private static long matched;
    private static long missing;
    private static long videoFrames;
    private static volatile boolean videoMode;

    public static void install(Object module, ClassLoader loader) {
        try {
            Class<?> builder = Class.forName("com.oplus.ocs.camera.appinterface.CameraPreviewCallbackAdapter$PreviewResult$Builder", false, loader);
            hook(module, builder.getDeclaredMethod("build"), chain -> {
                if (apsDisabled(loader)) {
                    try { complete(invoke(chain, "getThisObject"), loader); }
                    catch (Throwable error) { if (missing++ == 0) error("Motion preview bridge failed", error); }
                }
                return invoke(chain, "proceed");
            });
            log("Motion preview timestamp bridge installed");
        } catch (Throwable error) {
            error("Motion preview hook failed", error);
        }
        try {
            Class<?> task = Class.forName("xh.q1$c", false, loader);
            hook(module, task.getDeclaredMethod("run"), chain -> {
                if (!apsDisabled(loader)) return invoke(chain, "proceed");
                // This host uses the non-EIS live recorder. Its HAL has no OPlus
                // gyro-to-EIS packet, so the optional gyro parsing task is omitted.
                Object handle = field(invoke(chain, "getThisObject"), "d");
                invoke(Class.forName("com.oplus.hardware.camera2.OplusCaptureResult$CloseHandle", false, loader), "close", handle);
                return null;
            });
            log("Non-EIS motion gyro handling installed");
        } catch (Throwable error) {
            error("Motion gyro adaptation failed", error);
        }
    }

    private static void complete(Object builder, ClassLoader loader) throws Throwable {
        Object raw = field(builder, "mCaptureResult");
        Object image = field(builder, "mImageBuffer");
        if (raw != null && image == null) {
            Object tag = invoke(invoke(raw, "getRequest"), "getTag");
            videoMode = "video_mode".equals(field(tag, "mCaptureMode"));
            if (videoMode) {
                if (videoFrames++ % 120 == 0) {
                    Class<?> capture = Class.forName("android.hardware.camera2.CaptureResult");
                    log("Video sensor cadence: frame=" + invoke(raw, "getFrameNumber")
                            + " range=" + invoke(raw, "get", capture.getField("CONTROL_AE_TARGET_FPS_RANGE").get(null))
                            + " duration=" + invoke(raw, "get", capture.getField("SENSOR_FRAME_DURATION").get(null))
                            + " exposure=" + invoke(raw, "get", capture.getField("SENSOR_EXPOSURE_TIME").get(null)));
                }
                return;
            }
            Object key = Class.forName("android.hardware.camera2.CaptureResult").getField("SENSOR_TIMESTAMP").get(null);
            Long timestamp = (Long) invoke(raw, "get", key);
            if (timestamp != null) synchronized (results) {
                results.put(timestamp, raw);
                results.notifyAll();
            }
            return;
        }
        if (videoMode || image == null || field(builder, "mOplusCaptureResult") != null) return;
        long timestamp = ((Number) invoke(image, "getTimestamp")).longValue();
        synchronized (results) {
            raw = results.remove(timestamp);
            long deadline = System.nanoTime() + 15000000L;
            while (raw == null && System.nanoTime() < deadline) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) break;
                results.wait(remaining / 1000000L, (int) (remaining % 1000000L));
                raw = results.remove(timestamp);
            }
        }
        if (raw == null) {
            if (missing++ % 120 == 0) log("Motion preview awaiting exact metadata: timestamp=" + timestamp);
            return;
        }
        Class<?> wrapper = Class.forName("com.oplus.ocs.camera.metadata.captureresult.OplusCaptureResultImpl", false, loader);
        Constructor<?> constructor = wrapper.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        Object result = constructor.newInstance(raw, null, false, 0, timestamp);
        invoke(builder, "setCaptureResult", raw);
        invoke(builder, "setOPlusCaptureResult", result);
        Object tag = invoke(invoke(raw, "getRequest"), "getTag");
        invoke(Class.forName("com.port.camera.HostDecision", false, loader), "apply", builder, tag);
        if (matched++ % 120 == 0) log("Motion preview matched: timestamp=" + timestamp
                + " frame=" + invoke(result, "getFrameNumber") + " matches=" + matched);
    }
}
