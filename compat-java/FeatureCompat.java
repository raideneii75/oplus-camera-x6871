package oplusfix;

import java.lang.reflect.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.lang.ref.WeakReference;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Narrow lifecycle adaptations for optional SDK features on the host camera. */
public final class FeatureCompat {
    interface Interceptor { Object intercept(Object chain) throws Throwable; }
    private static Class<?> hooker;
    private static Timer diagnostics;
    private static WeakReference<Object> diagnosticCamera = new WeakReference<>(null);
    private static final Map<Class<?>, Map<String, Method>> methods = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Map<String, Field>> fields = new ConcurrentHashMap<>();

    public static void install(Object module, ClassLoader loader, Class<?> hookerType) {
        hooker = hookerType;
        try {
            Class<?> filter = Class.forName("com.oplus.ocs.camera.ipusdk.processunit.filter.FilterProcessUnitSDK", false, loader);
            for (String name : new String[] {"setGrainAmount", "setGrainParam", "setVignetteParam", "drawPreviewVignette"}) {
                hook(module, filter.getDeclaredMethod(name), chain -> {
                    Object instance = invoke(chain, "getThisObject");
                    if (field(instance, "mPreviewSDK") == null) return null;
                    return invoke(chain, "proceed");
                });
            }
            log("Filter initialization guards installed");
        } catch (Throwable error) {
            error("Filter guards failed", error);
        }
        try {
            Class<?> portrait = Class.forName("an.v0", false, loader);
            for (Method target : portrait.getDeclaredMethods()) {
                if (!target.getName().equals("Ef") && !target.getName().equals("P7")) continue;
                hook(module, target, chain -> {
                    Object config = Class.forName("com.oplus.ocs.camera.consumer.apsAdapter.config.AlgoSwitchConfig", false, loader);
                    if (((Number) invoke(config, "getApsMode")).intValue() != 0) return invoke(chain, "proceed");
                    Object mode = invoke(chain, "getThisObject");
                    synchronized (field(mode, "o")) {
                        Object decision = field(mode, "R0");
                        if (decision == null) return invoke(chain, "proceed");
                        Field ready = decision.getClass().getDeclaredField("v");
                        ready.setAccessible(true);
                        int previous = ready.getInt(decision);
                        // Only the portrait APS-readiness test is adapted. The original
                        // shutter checks and request lifecycle still run for fallback JPEGs.
                        if (previous == 0) ready.setInt(decision, 1);
                        try { return invoke(chain, "proceed"); }
                        finally { ready.setInt(decision, previous); }
                    }
                });
            }
            log("APS-disabled portrait capture hooks installed");
        } catch (Throwable error) {
            error("Portrait capture hooks failed", error);
        }
        try {
            Class<?> portrait = Class.forName("com.oplus.ocs.camera.producer.mode.PortraitMode", false, loader);
            hook(module, portrait.getDeclaredMethod("getMainCameraPictureSize", String.class), chain -> {
                Object original = invoke(chain, "proceed");
                if (!apsDisabled(loader) || original == null) return original;
                String camera = String.valueOf(invoke(chain, "getArg", 0));
                return supportedPictureSize(camera.startsWith("front") ? "1" : "0", original);
            });
            for (Method target : portrait.getDeclaredMethods()) {
                if (target.getName().equals("getSurfaceSize")) {
                    hook(module, target, chain -> {
                        Object original = invoke(chain, "proceed");
                        Object surface = invoke(chain, "getArg", 1);
                        if (!apsDisabled(loader) || !(original instanceof List)
                                || !("capture_yuv".equals(surface) || "capture".equals(surface))) return original;
                        String camera = String.valueOf(invoke(chain, "getArg", 3));
                        List<Object> corrected = new ArrayList<>();
                        for (Object pair : (List<?>) original) {
                            Object size = supportedPictureSize(camera.startsWith("front") ? "1" : "0", field(pair, "first"));
                            corrected.add(pair.getClass().getConstructor(Object.class, Object.class).newInstance(size, size));
                        }
                        return corrected;
                    });
                }
                if (!target.getName().equals("updateStageParameterBuilder")) continue;
                hook(module, target, chain -> {
                    Object result = invoke(chain, "proceed");
                    if (apsDisabled(loader)) {
                        try {
                            Object builder = invoke(chain, "getArg", 0);
                            Object tag = invoke(chain, "getArg", 3);
                            Number value = tag == null ? null : (Number) field(tag, "mBlurIndex");
                            int level = value == null ? 6 : Math.max(1, Math.min(10, Math.round(value.floatValue() / 10f)));
                            vendor(builder, "com.transsion.singleblurMode", 1);
                            vendor(builder, "com.transsion.singleblurlevel", level);
                        } catch (Throwable error) {
                            error("Portrait vendor control adaptation failed", error);
                        }
                    }
                    return result;
                });
            }
            log("Host portrait sizes and vendor controls installed");
        } catch (Throwable error) {
            error("Portrait size adaptation failed", error);
        }
        try {
            Class<?> conflicts = Class.forName("qb.j", false, loader);
            for (Method target : conflicts.getDeclaredMethods()) {
                if (!target.getName().equals("b")) continue;
                hook(module, target, chain -> {
                    Object result = invoke(chain, "proceed");
                    String key = String.valueOf(invoke(chain, "getArg", 1));
                    String value = String.valueOf(invoke(chain, "getArg", 2));
                    Object context = invoke(chain, "getArg", 0);
                    if (key.contains("video") && result instanceof Map && !((Map<?, ?>) result).isEmpty()) {
                        log("Feature conflicts: mode=" + field(context, "b") + " camera=" + field(context, "c")
                                + " key=" + key + " value=" + value + " result=" + result);
                        if ("video_mode".equals(field(context, "b")) && "rear_main".equals(field(context, "c"))) {
                            Map<?, ?> map = (Map<?, ?>) result;
                            java.util.Iterator<? extends Map.Entry<?, ?>> entries = map.entrySet().iterator();
                            while (entries.hasNext()) {
                                Map.Entry<?, ?> entry = entries.next();
                                String conflicting = String.valueOf(entry.getKey());
                                if ((key.equals("pref_video_fps_key") && value.equals("60")
                                        && conflicting.contains("pref_video_size_key") && "video_size_1080p".equals(entry.getValue()))
                                        || (key.equals("pref_video_size_key") && value.equals("video_size_4kuhd")
                                        && conflicting.contains("pref_video_fps_key") && "30".equals(entry.getValue()))) {
                                    entries.remove();
                                    log("Adapted host rear 4K60 feature conflict: " + key);
                                }
                            }
                        }
                    }
                    return result;
                });
            }
            log("Video feature conflict diagnostics installed");
        } catch (Throwable error) {
            error("Feature conflict diagnostics failed", error);
        }
        MotionCompat.install(module, loader);
        TextCompat.install(module, loader);
        WatermarkCompat.install(module, loader);
        GalleryCompat.install(module, loader);
        GoogleLensCompat.install(module, loader);
        NoiseReductionCompat.install(module, loader);
        ZoomCompat.install(module, loader);
        try {
            Class<?> video = Class.forName("com.oplus.ocs.camera.producer.mode.VideoMode", false, loader);
            for (Method target : video.getDeclaredMethods()) {
                if (!target.getName().equals("getSurfaceSize")) continue;
                hook(module, target, chain -> {
                    Object original = invoke(chain, "proceed");
                    if (!apsDisabled(loader) || !"preview".equals(invoke(chain, "getArg", 1))) return original;
                    Object mode = invoke(chain, "getThisObject");
                    if (!Boolean.TRUE.equals(invoke(mode, "is4K", invoke(chain, "getArg", 3)))
                            || !Boolean.TRUE.equals(invoke(mode, "is60fps", invoke(chain, "getArg", 3)))) return original;
                    Object size = Class.forName("android.util.Size").getConstructor(int.class, int.class).newInstance(1920, 1080);
                    Object pair = Class.forName("android.util.Pair").getConstructor(Object.class, Object.class).newInstance(size, size);
                    log("Host 4K60 preview size: 1920x1080; recording remains 3840x2160");
                    return Collections.singletonList(pair);
                });
            }
        } catch (Throwable error) {
            error("Video preview size adaptation failed", error);
        }
        try {
            Class<?> camera = Class.forName("com.oplus.camera.Camera", false, loader);
            for (Method target : camera.getDeclaredMethods()) {
                if (target.getName().equals("o0")) {
                    hook(module, target, chain -> {
                        Object result = invoke(chain, "proceed");
                        Object activity = invoke(chain, "getThisObject");
                        if (Boolean.TRUE.equals(invoke(invoke(activity, "getIntent"), "getBooleanExtra", "oplusfix_diagnostics", false))) {
                            startDiagnostics(activity, loader);
                        }
                        return result;
                    });
                }
                if (!target.getName().equals("onKeyUp")) continue;
                hook(module, target, chain -> {
                    if (Integer.valueOf(142).equals(invoke(chain, "getArg", 0))
                            && diagnostic(invoke(chain, "getThisObject"), loader)) return true;
                    return invoke(chain, "proceed");
                });
            }
            log("Root-controlled camera diagnostics installed");
        } catch (Throwable error) {
            error("Camera diagnostics failed", error);
        }
    }

    static boolean apsDisabled(ClassLoader loader) throws Throwable {
        return ((Number) invoke(Class.forName("com.oplus.ocs.camera.consumer.apsAdapter.config.AlgoSwitchConfig", false, loader),
                "getApsMode")).intValue() == 0;
    }

    static void vendor(Object builder, String name, int value) throws Throwable {
        Class<?> key = Class.forName("android.hardware.camera2.CaptureRequest$Key");
        invoke(builder, "set", key.getConstructor(String.class, Class.class).newInstance(name, int[].class), new int[] {value});
    }

    private static Object supportedPictureSize(String camera, Object requested) throws Throwable {
        Object app = invoke(Class.forName("android.app.ActivityThread"), "currentApplication");
        Object manager = invoke(app, "getSystemService", "camera");
        Object characteristics = invoke(manager, "getCameraCharacteristics", camera);
        Object key = Class.forName("android.hardware.camera2.CameraCharacteristics").getField("SCALER_STREAM_CONFIGURATION_MAP").get(null);
        Object map = invoke(characteristics, "get", key);
        Object[] sizes = (Object[]) invoke(map, "getOutputSizes", 35);
        double ratio = ((Number) invoke(requested, "getWidth")).doubleValue() / ((Number) invoke(requested, "getHeight")).doubleValue();
        Object best = requested;
        long area = -1;
        for (Object size : sizes) {
            if (requested.equals(size)) return requested;
            int width = ((Number) invoke(size, "getWidth")).intValue();
            int height = ((Number) invoke(size, "getHeight")).intValue();
            if (Math.abs(width / (double) height - ratio) < 0.02 && (long) width * height > area) {
                best = size;
                area = (long) width * height;
            }
        }
        log("Host portrait picture size: " + camera + " " + requested + " -> " + best);
        return best;
    }

    private static synchronized void startDiagnostics(Object camera, ClassLoader loader) {
        diagnosticCamera = new WeakReference<>(camera);
        if (diagnostics != null) return;
        diagnostics = new Timer("OplusFixDiagnostics", true);
        AtomicBoolean pending = new AtomicBoolean();
        diagnostics.schedule(new TimerTask() {
            public void run() {
                Object activity = diagnosticCamera.get();
                if (activity == null || !new File("/data/user/0/com.oplus.camera/files/oplusfix-command.txt").isFile()
                        || !pending.compareAndSet(false, true)) return;
                try {
                    invoke(activity, "runOnUiThread", (Runnable) () -> {
                        try { diagnostic(activity, loader); }
                        finally { pending.set(false); }
                    });
                } catch (Throwable error) {
                    pending.set(false);
                    error("Diagnostic dispatch failed", error);
                }
            }
        }, 1000, 300);
    }

    private static boolean diagnostic(Object camera, ClassLoader loader) {
        File command = new File("/data/user/0/com.oplus.camera/files/oplusfix-command.txt");
        if (!command.isFile()) return false;
        try {
            String action = new String(Files.readAllBytes(command.toPath()), StandardCharsets.UTF_8).trim();
            Files.delete(command.toPath());
            Object manager = field(camera, "mCameraManager");
            Class<?> type = Class.forName("com.oplus.camera.util.AndroidTestAdapter", true, loader);
            Object adapter = null;
            for (Constructor<?> constructor : type.getConstructors()) {
                if (constructor.getParameterCount() == 2) adapter = constructor.newInstance(camera, manager);
            }
            if (adapter == null) throw new IllegalStateException("No camera test adapter");
            Object result = null;
            switch (action) {
                case "size4k": result = invoke(adapter, "settingVideoModeSize", "pref_video_size_key", "video_size_4kuhd", 0); break;
                case "size1080": result = invoke(adapter, "settingVideoModeSize", "pref_video_size_key", "video_size_1080p", 0); break;
                case "fps60": result = invoke(adapter, "settingVideoFps", 60); break;
                case "fps30": result = invoke(adapter, "settingVideoFps", 30); break;
                case "eis-on": result = invoke(adapter, "settingVideoSupperEis", 0, true); break;
                case "eis-off": result = invoke(adapter, "settingVideoSupperEis", 0, false); break;
                case "live-on": result = invoke(adapter, "setLivePhotoEnable", true); break;
                case "live-off": result = invoke(adapter, "setLivePhotoEnable", false); break;
                case "record-start":
                case "record-stop": {
                    boolean recording = Boolean.TRUE.equals(invoke(adapter, "isVideoRecording"));
                    boolean wanted = action.equals("record-start");
                    if (wanted != recording) result = invoke(invoke(adapter, "getCurrentMode"), "Ug");
                    break;
                }
                case "zoom-2": {
                    Method zoom = adapter.getClass().getMethod("updateZoom", String.class, int.class, float.class);
                    result = zoom.invoke(adapter, "pref_zoom_key", 0, 2.0f);
                    break;
                }
                case "lens": result = invoke(adapter, "startGoogleLens"); break;
                case "thumbnail": result = invoke(adapter, "onClickThumbnail"); break;
                case "state": break;
                default: throw new IllegalArgumentException("Unknown diagnostic command");
            }
            log("Diagnostic " + action + " result=" + result);
            Object mode = invoke(adapter, "getCurrentMode");
            log("Camera state: mode=" + invoke(mode, "getCurrentModeName")
                    + " size=" + invoke(adapter, "getCurrentVideoSizeType")
                    + " fps=" + invoke(adapter, "getCurrentVideoFps")
                    + " eis=" + invoke(adapter, "getVideoSuperEisState")
                    + " recording=" + invoke(adapter, "isVideoRecording")
                    + " liveSupport=" + invoke(adapter, "getSupportLivePhoto"));
            if (action.equals("state")) {
                Class<?> config = Class.forName("com.oplus.camera.configure.CameraConfig", false, loader);
                log("Config state: 4k60=" + invoke(config, "getConfigBooleanValue", "com.oplus.feature.video.4k.60fps.support")
                        + " eis4k=" + invoke(config, "getConfigBooleanValue", "com.oplus.feature.video.super.eis.4k.support"));
                log("Watermark state: apply=" + invoke(adapter, "getWatermarkApplyMode")
                        + " phone=" + invoke(adapter, "getDetailWatermarkSwitchState", "phone")
                        + " location=" + invoke(adapter, "getDetailWatermarkSwitchState", "location")
                        + " dateTime=" + invoke(adapter, "getDetailWatermarkSwitchState", "dateTime")
                        + " aiPhoto=" + invoke(adapter, "getAiMasterWatermarkStatus", "photo")
                        + " photoSupport=" + invoke(mode, "getSupportFunction", "pref_watermark_function_key"));
                Object data = invoke(Class.forName("com.oplus.camera.data.DataManager", false, loader), "getInstance");
                Class<?> keyFactory = Class.forName("jb.a", false, loader);
                Object functionKey = invoke(keyFactory, "b", "pref_watermark_function_key");
                Object photoKey = invoke(keyFactory, "b", "pref_watermark_capture_switch_key");
                log("Watermark switches: general=" + invoke(data, "b", functionKey, "off")
                        + " photo=" + invoke(data, "b", photoKey, "off"));
            }
        } catch (Throwable error) {
            error("Camera diagnostic failed", error);
        }
        return true;
    }

    static void hook(Object module, Executable target, Interceptor interceptor) throws Throwable {
        Object builder = invoke(module, "hook", target);
        Object callback = Proxy.newProxyInstance(hooker.getClassLoader(), new Class<?>[] {hooker}, (proxy, method, args) -> {
            if (method.getName().equals("intercept")) return interceptor.intercept(args[0]);
            if (method.getName().equals("toString")) return "OplusFix " + target;
            if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
            if (method.getName().equals("equals")) return proxy == args[0];
            return null;
        });
        invoke(builder, "intercept", callback);
    }

    static Object field(Object instance, String name) throws Throwable {
        Map<String, Field> cache = fields.computeIfAbsent(instance.getClass(), type -> new ConcurrentHashMap<>());
        Field cached = cache.get(name);
        if (cached != null) return cached.get(instance);
        for (Class<?> type = instance.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                cache.put(name, field);
                return field.get(instance);
            } catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(instance.getClass().getName() + "." + name);
    }

    static Object invoke(Object instance, String name, Object... args) throws Throwable {
        Class<?> start = instance instanceof Class<?> ? (Class<?>) instance : instance.getClass();
        Map<String, Method> cache = methods.computeIfAbsent(start, type -> new ConcurrentHashMap<>());
        String signature = name;
        for (Object arg : args) signature += ":" + (arg == null ? "null" : arg.getClass().getName());
        Method cached = cache.get(signature);
        if (cached != null) {
            try { return cached.invoke(instance instanceof Class<?> ? null : instance, args); }
            catch (InvocationTargetException error) { throw error.getCause(); }
        }
        for (Class<?> type = start; type != null; type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                if (!method.getName().equals(name) || method.getParameterCount() != args.length) continue;
                Class<?>[] types = method.getParameterTypes();
                boolean match = true;
                for (int i = 0; i < types.length; i++) {
                    Class<?> actual = args[i] == null ? null : args[i].getClass();
                    if (actual != null && !types[i].isInstance(args[i])
                            && !(types[i] == int.class && actual == Integer.class)
                            && !(types[i] == boolean.class && actual == Boolean.class)
                            && !(types[i] == long.class && actual == Long.class)
                            && !(types[i] == float.class && actual == Float.class)
                            && !(types[i] == double.class && actual == Double.class)
                            && !(types[i] == short.class && actual == Short.class)
                            && !(types[i] == byte.class && actual == Byte.class)
                            && !(types[i] == char.class && actual == Character.class)) match = false;
                }
                if (!match) continue;
                method.setAccessible(true);
                cache.put(signature, method);
                try {
                    return method.invoke(instance instanceof Class<?> ? null : instance, args);
                } catch (InvocationTargetException error) {
                    throw error.getCause();
                }
            }
        }
        throw new NoSuchMethodException(instance.getClass().getName() + "." + name);
    }

    static void log(String message) {
        try {
            Class.forName("android.util.Log").getMethod("i", String.class, String.class).invoke(null, "OplusFix", message);
        } catch (Exception ignored) { }
    }

    static void error(String message, Throwable error) {
        try {
            Class.forName("android.util.Log").getMethod("e", String.class, String.class, Throwable.class)
                    .invoke(null, "OplusFix", message, error);
        } catch (Exception ignored) { }
    }
}
