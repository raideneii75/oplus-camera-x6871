package oplusfix;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.WeakHashMap;
import static oplusfix.FeatureCompat.*;

/** Frame-synchronized, interruptible zoom through the camera's own zoom presenter. */
public final class ZoomCompat {
    private static final Map<Object, Motion> motions = new WeakHashMap<>();
    private static volatile WeakReference<Object> lastUi = new WeakReference<>(null);
    private static volatile long auditUntil;
    private static long lastAudit;
    private static boolean auditFailed;
    private static final ThreadLocal<Boolean> donorFrame = new ThreadLocal<>();

    private ZoomCompat() { }

    public static void install(Object module, ClassLoader loader) {
        ZoomSettings.install(module, loader);
        try {
            Class<?> ui = Class.forName("com.oplus.camera.feature.zoom.ui.j", false, loader);
            ui.getDeclaredMethod("p$original", float.class, float.class,
                    boolean.class, boolean.class, boolean.class, boolean.class);
            Class<?> animator = Class.forName("com.oplus.camera.feature.zoom.ui.f", false, loader);
            hook(module, animator.getDeclaredMethod("a", float.class, float.class, boolean.class, boolean.class), chain -> {
                Object nativeAnimator = field(invoke(chain, "getThisObject"), "c");
                if (nativeAnimator != null) invoke(nativeAnimator, "setDuration", durationMillis());
                return invoke(chain, "proceed");
            });
            Class<?> callback = Class.forName("com.oplus.camera.feature.zoom.ui.i", false, loader);
            hook(module, callback.getDeclaredMethod("a", float.class, boolean.class, boolean.class), chain -> {
                Boolean previous = donorFrame.get();
                donorFrame.set(true);
                try { return invoke(chain, "proceed"); }
                finally { donorFrame.set(previous); }
            });
            ZoomGestures.install(module, loader);
             hook(module, ui.getDeclaredMethod("G", float.class, float.class, float.class,
                     Class.forName("android.graphics.Rect"), Class.forName("mb.c", false, loader), boolean.class), chain -> {
                Object cameraUi = invoke(chain, "getThisObject");
                ZoomGestures.clear(cameraUi);
                cancel(cameraUi, "camera/mode configuration");
                return invoke(chain, "proceed");
            });
            Class<?> presenter = Class.forName("bm.b0", false, loader);
            for (String name : new String[] {"onPause", "onDestroy", "onStop"}) {
                Method method = "onStop".equals(name) ? presenter.getDeclaredMethod(name)
                        : presenter.getDeclaredMethod(name, boolean.class);
                hook(module, method, chain -> {
                    Object cameraUi = field(invoke(chain, "getThisObject"), "j");
                    ZoomGestures.clear(cameraUi);
                    cancel(cameraUi, name);
                    return invoke(chain, "proceed");
                });
            }
            log("Smooth Zoom installed: single button interpolation, direct dial, fast hold");
        } catch (Throwable error) {
            error("Smooth Zoom lifecycle adaptation failed", error);
        }
    }

    public static long durationMillis() {
        try {
            ZoomSettings.Value value = ZoomSettings.current();
            return value.enabled ? value.durationMs : 0L;
        } catch (Throwable error) {
            error("Unable to read zoom duration", error);
            return 310L;
        }
    }

    /** Replaces the prepared baseline's fixed, recording-only ZoomDirect bridge. */
    public static void update(Object ui, float requested, float endValue,
            boolean flag1, boolean flag2, boolean ignoreIfNotChanged, boolean flag4) {
        boolean[] flags = {flag1, flag2, ignoreIfNotChanged, flag4};
        try {
            lastUi = new WeakReference<>(ui);
            boolean diagnostic = diagnostic(ui);
            long now = System.nanoTime();
            if (diagnostic) auditUntil = now + 2500000000L;
            // A dial/pinch value already represents the finger position, and
            // the donor callback already represents an interpolated frame.
            // Applying another easing curve makes both lag behind their input.
            if (ZoomGestures.isDragging(ui) || Boolean.TRUE.equals(donorFrame.get())) {
                cancel(ui, "native input");
                original(ui, requested, endValue, flags);
                ZoomGestures.applied(ui, requested, now);
                return;
            }
            ZoomSettings.Value settings = ZoomSettings.current();
            Object main = invoke(Class.forName("android.os.Looper"), "getMainLooper");
            Object looper = invoke(Class.forName("android.os.Looper"), "myLooper");
            // Forced refreshes and existing donor interpolation keep their original semantics.
            if (!settings.enabled || !ignoreIfNotChanged || requested != endValue
                    || !Float.isFinite(requested) || requested <= 0f || main != looper
                    || !Boolean.TRUE.equals(invoke(Class.forName("android.animation.ValueAnimator"), "areAnimatorsEnabled"))) {
                cancel(ui, "direct update");
                original(ui, requested, endValue, flags);
                if (diagnostic) log("Smooth zoom direct: target=" + requested + " enabled=" + settings.enabled);
                return;
            }
            Object manager = field(ui, "D0");
            Object profile = field(ui, "o0");
            float current = ((Number) field(ui, "i")).floatValue();
            float minimum = ((Number) field(ui, "k")).floatValue();
            float maximum = ((Number) invoke(ui, "x")).floatValue();
            if (manager == null || profile == null || !Float.isFinite(current) || current <= 0f
                    || !Float.isFinite(minimum) || minimum <= 0f || !Float.isFinite(maximum) || maximum < minimum) {
                cancel(ui, "uninitialized camera");
                original(ui, requested, endValue, flags);
                return;
            }
            float target = Math.max(minimum, Math.min(requested, maximum));
            Motion motion;
            synchronized (motions) { motion = motions.get(ui); }
            if (motion != null && !motion.matches(ui)) {
                cancel(ui, "camera changed");
                motion = null;
            }
            if (motion != null && Math.abs(Math.log(target / motion.target)) < 0.00001) {
                motion.flags = flags;
                motion.lastInput = now;
                return;
            }
            if (Math.abs(Math.log(target / current)) < 0.00001) {
                cancel(ui, "target reached");
                original(ui, target, target, flags);
                return;
            }
            if (motion == null) {
                motion = new Motion(ui, manager, profile, diagnostic, now);
                synchronized (motions) { motions.put(ui, motion); }
            }
            motion.from = Math.log(current);
            motion.target = target;
            motion.started = now;
            motion.duration = settings.durationMs;
            motion.lastInput = now;
            motion.flags = flags;
            motion.inputs++;
            if (diagnostic && motion.inputs == 1) {
                log("Smooth zoom start: " + current + " -> " + target + " duration=" + motion.duration
                        + "ms mode=" + motion.mode);
            }
            motion.schedule();
        } catch (Throwable error) {
            cancel(ui, "update error");
            error("Smooth Zoom failed; using the original camera zoom", error);
            original(ui, requested, endValue, flags);
        }
    }

    private static final class Motion {
        final WeakReference<Object> ui;
        final WeakReference<Object> manager;
        final WeakReference<Object> profile;
        final String mode;
        final Object choreographer;
        final Object callback;
        final boolean diagnostic;
        final long created;
        volatile boolean cancelled;
        boolean pending;
        double from;
        float target;
        long started;
        long lastInput;
        int duration;
        int inputs;
        int frames;
        boolean[] flags;

        Motion(Object ui, Object manager, Object profile, boolean diagnostic, long now) throws Throwable {
            this.ui = new WeakReference<>(ui);
            this.manager = new WeakReference<>(manager);
            this.profile = new WeakReference<>(profile);
            this.mode = String.valueOf(invoke(manager, "getCurrentModeName"));
            this.diagnostic = diagnostic;
            this.created = now;
            choreographer = invoke(Class.forName("android.view.Choreographer"), "getInstance");
            Class<?> listener = Class.forName("android.view.Choreographer$FrameCallback");
            callback = Proxy.newProxyInstance(listener.getClassLoader(), new Class<?>[] {listener}, (proxy, method, args) -> {
                if ("doFrame".equals(method.getName())) { frame(); return null; }
                return objectMethod(proxy, method, args);
            });
        }

        boolean matches(Object cameraUi) throws Throwable {
            return !cancelled && manager.get() != null && profile.get() != null
                    && manager.get() == field(cameraUi, "D0") && profile.get() == field(cameraUi, "o0")
                    && mode.equals(String.valueOf(invoke(manager.get(), "getCurrentModeName")));
        }

        void schedule() throws Throwable {
            if (pending || cancelled) return;
            pending = true;
            invoke(choreographer, "postFrameCallback", callback);
        }

        void frame() {
            pending = false;
            Object cameraUi = ui.get();
            if (cameraUi == null || cancelled) return;
            try {
                Object activity = field(cameraUi, "m0");
                if (!matches(cameraUi) || !ZoomSettings.current().enabled
                        || Boolean.TRUE.equals(invoke(activity, "isFinishing"))
                        || Boolean.TRUE.equals(invoke(activity, "isDestroyed"))) {
                    cancel(cameraUi, "inactive camera");
                    return;
                }
                long now = System.nanoTime();
                double fraction = Math.max(0d, Math.min(1d, (now - started) / (duration * 1000000d)));
                double eased = 1d - Math.pow(1d - fraction, 3d);
                float value = fraction >= 1d ? target : (float) Math.exp(from + (Math.log(target) - from) * eased);
                float minimum = ((Number) field(cameraUi, "k")).floatValue();
                float maximum = ((Number) invoke(cameraUi, "x")).floatValue();
                value = Math.max(minimum, Math.min(value, maximum));
                original(cameraUi, value, value, flags);
                frames++;
                if (fraction >= 1d) {
                    if (diagnostic) log("Smooth zoom settled: target=" + target + " actual=" + field(cameraUi, "i")
                            + " frames=" + frames + " inputs=" + inputs + " elapsedMs=" + (now - created) / 1000000L);
                    cancel(cameraUi, "settled");
                } else schedule();
            } catch (Throwable error) {
                cancel(cameraUi, "frame error");
                error("Smooth Zoom frame failed", error);
            }
        }
    }

    private static void original(Object ui, float value, float end, boolean[] flags) {
        try { invoke(ui, "p$original", value, end, flags[0], flags[1], flags[2], flags[3]); }
        catch (Throwable error) {
            if (error instanceof RuntimeException) throw (RuntimeException) error;
            if (error instanceof Error) throw (Error) error;
            throw new IllegalStateException("Original camera zoom update failed", error);
        }
    }

    static boolean diagnostic(Object ui) throws Throwable {
        Object activity = field(ui, "m0");
        return activity != null && Boolean.TRUE.equals(invoke(invoke(activity, "getIntent"),
                "getBooleanExtra", "oplusfix_diagnostics", false));
    }

    static void cancel(Object ui, String reason) {
        if (ui == null) return;
        Motion motion;
        synchronized (motions) { motion = motions.remove(ui); }
        if (motion == null) return;
        motion.cancelled = true;
        try { invoke(motion.choreographer, "removeFrameCallback", motion.callback); }
        catch (Throwable error) { error("Unable to remove zoom frame callback", error); }
        if (motion.diagnostic && !"settled".equals(reason)) {
            log("Smooth zoom cancelled: " + reason + " frames=" + motion.frames + " inputs=" + motion.inputs);
        }
    }

    /** Bounded telemetry for explicitly enabled device tests, never normal camera use. */
    public static void audit(Object result) {
        long now = System.nanoTime();
        if (auditFailed || now > auditUntil || now - lastAudit < 50000000L) return;
        lastAudit = now;
        try {
            Class<?> capture = Class.forName("android.hardware.camera2.CaptureResult");
            Class<?> requestType = Class.forName("android.hardware.camera2.CaptureRequest");
            Object request = invoke(result, "getRequest");
            log("Smooth zoom sensor: request=" + invoke(request, "get", requestType.getField("CONTROL_ZOOM_RATIO").get(null))
                    + " result=" + invoke(result, "get", capture.getField("CONTROL_ZOOM_RATIO").get(null))
                    + " requestCrop=" + invoke(request, "get", requestType.getField("SCALER_CROP_REGION").get(null))
                    + " resultCrop=" + invoke(result, "get", capture.getField("SCALER_CROP_REGION").get(null)));
        } catch (Throwable error) {
            auditFailed = true;
            error("Smooth Zoom sensor audit unavailable", error);
        }
    }

    public static String diagnostic(String action) throws Throwable {
        ZoomSettings.Value previous = ZoomSettings.current();
        if ("zoom-smooth-on".equals(action)) ZoomSettings.save(true, previous.durationMs);
        else if ("zoom-smooth-off".equals(action)) ZoomSettings.save(false, previous.durationMs);
        else if (action.startsWith("zoom-duration-")) {
            int duration = Integer.parseInt(action.substring("zoom-duration-".length()));
            if (duration < 100 || duration > 1000) throw new IllegalArgumentException("Duration must be 100..1000 ms");
            ZoomSettings.save(previous.enabled, duration);
        }
        ZoomSettings.Value value = ZoomSettings.current();
        Object ui = lastUi.get();
        return "enabled=" + value.enabled + " durationMs=" + value.durationMs
                + " zoom=" + (ui == null ? "uninitialized" : field(ui, "i"));
    }

    static Object objectMethod(Object proxy, Method method, Object[] args) {
        if ("toString".equals(method.getName())) return "OplusFix Smooth Zoom listener";
        if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
        if ("equals".equals(method.getName())) return proxy == args[0];
        return null;
    }
}
