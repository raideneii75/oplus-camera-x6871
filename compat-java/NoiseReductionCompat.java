package oplusfix;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Requests only Camera2 noise-reduction modes advertised for the active camera. */
public final class NoiseReductionCompat {
    private static final Map<String, Set<Integer>> supportedModes = new ConcurrentHashMap<>();
    private static final Set<String> logged = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    private static final Set<Integer> observedTemplates = Collections.newSetFromMap(new ConcurrentHashMap<Integer, Boolean>());
    private static volatile Object modeKey;
    private static volatile Object intentKey;

    private NoiseReductionCompat() { }

    public static void install(Object module, ClassLoader loader) {
        try {
            Class<?> builder = Class.forName("android.hardware.camera2.CaptureRequest$Builder", false, loader);
            Method build = builder.getDeclaredMethod("build");
            FeatureCompat.hook(module, build, chain -> {
                Object requestBuilder = FeatureCompat.invoke(chain, "getThisObject");
                adapt(requestBuilder);
                return FeatureCompat.invoke(chain, "proceed");
            });
            FeatureCompat.log("Supported still/video noise-reduction requests installed");
        } catch (Throwable error) {
            FeatureCompat.error("Noise-reduction request hook failed to install", error);
        }
    }

    private static void adapt(Object builder) {
        int template = -1;
        try {
            Object captureIntent = FeatureCompat.invoke(builder, "get", intentKey());
            if (!(captureIntent instanceof Number)) {
                if (logged.add("intent-unavailable")) FeatureCompat.log("Camera2 capture intent unavailable on request builder");
                return;
            }
            template = ((Number) captureIntent).intValue();
            if (observedTemplates.add(template)) FeatureCompat.log("Camera2 capture intent observed: " + template);
            if (template != 2 && template != 3) return; // still capture and video recording only

            String cameraId = cameraId(builder);
            Set<Integer> available = supportedModes(cameraId);
            if (available.isEmpty()) {
                if (logged.add(cameraId + ":empty")) FeatureCompat.log("No advertised noise-reduction modes for camera " + cameraId);
                return;
            }

            Object mode = FeatureCompat.invoke(builder, "get", modeKey());
            int current = mode instanceof Number ? ((Number) mode).intValue() : 0;
            int requested = current;
            if (template == 2) {
                if (available.contains(2)) requested = 2; // HIGH_QUALITY still-photo NR
                else if (available.contains(1)) requested = 1; // FAST fallback if HQ is unavailable
            } else if (current == 0 && available.contains(1)) {
                requested = 1; // avoid explicitly disabling sensor/video denoise
            }

            if (requested != current) FeatureCompat.invoke(builder, "set", modeKey(), requested);

            String signature = cameraId + ":" + template;
            if (logged.add(signature)) {
                FeatureCompat.log("Noise reduction camera=" + cameraId + " template=" + template
                        + " supported=" + available + " mode=" + requested);
            }
        } catch (Throwable error) {
            // Camera2 metadata differs by lens. Keep its original request if a vendor key
            // or optional camera characteristic is unavailable.
            if (logged.add("request-error:" + template)) FeatureCompat.error(
                    "Noise-reduction request adaptation failed for capture intent " + template, error);
        }
    }

    private static String cameraId(Object builder) {
        try {
            Object device = FeatureCompat.field(builder, "mDevice");
            Object id = FeatureCompat.field(device, "mCameraId");
            if (id instanceof String && !((String) id).isEmpty()) return (String) id;
        } catch (Throwable ignored) { }
        try {
            Object id = FeatureCompat.field(builder, "mLogicalCameraId");
            if (id instanceof String && !((String) id).isEmpty()) return (String) id;
        } catch (Throwable ignored) { }
        if (logged.add("camera-id-fallback")) {
            FeatureCompat.log("Camera2 request has no readable device ID; using main camera characteristics");
        }
        return "0";
    }

    private static Set<Integer> supportedModes(String cameraId) {
        Set<Integer> cached = supportedModes.get(cameraId);
        if (cached != null) return cached;
        try {
            Class<?> activityThread = Class.forName("android.app.ActivityThread");
            Object app = FeatureCompat.invoke(activityThread, "currentApplication");
            Object manager = FeatureCompat.invoke(app, "getSystemService", "camera");
            Object characteristics = FeatureCompat.invoke(manager, "getCameraCharacteristics", cameraId);
            Class<?> characteristicsType = Class.forName("android.hardware.camera2.CameraCharacteristics");
            Object key = characteristicsType.getField("NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES").get(null);
            Object values = FeatureCompat.invoke(characteristics, "get", key);
            Set<Integer> modes = new HashSet<>();
            if (values instanceof int[]) {
                for (int value : (int[]) values) modes.add(value);
            } else if (values instanceof byte[]) {
                for (byte value : (byte[]) values) modes.add((int) value);
            }
            Set<Integer> result = Collections.unmodifiableSet(modes);
            supportedModes.put(cameraId, result);
            return result;
        } catch (Throwable error) {
            supportedModes.put(cameraId, Collections.emptySet());
            if (logged.add(cameraId + ":unavailable")) {
                FeatureCompat.log("Camera noise-reduction capabilities unavailable for " + cameraId);
            }
            return Collections.emptySet();
        }
    }

    private static Object modeKey() throws Exception {
        Object value = modeKey;
        if (value == null) {
            synchronized (NoiseReductionCompat.class) {
                value = modeKey;
                if (value == null) modeKey = value = Class.forName("android.hardware.camera2.CaptureRequest")
                        .getField("NOISE_REDUCTION_MODE").get(null);
            }
        }
        return value;
    }

    private static Object intentKey() throws Exception {
        Object value = intentKey;
        if (value == null) {
            synchronized (NoiseReductionCompat.class) {
                value = intentKey;
                if (value == null) intentKey = value = Class.forName("android.hardware.camera2.CaptureRequest")
                        .getField("CONTROL_CAPTURE_INTENT").get(null);
            }
        }
        return value;
    }
}
