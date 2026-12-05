package oplusfix;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.WeakHashMap;
import static oplusfix.FeatureCompat.*;

/** Keep native dial gestures responsive without replacing their hit testing. */
public final class ZoomGestures {
    private static final Map<Object, Gesture> active = new WeakHashMap<>();
    private static final long HOLD_MS = 180L;
    private static boolean failed;

    private ZoomGestures() { }

    static void install(Object module, ClassLoader loader) throws Throwable {
        Class<?> view = Class.forName("com.oplus.camera.feature.zoom.view.ZoomSeekBar", false, loader);
        hook(module, view.getDeclaredMethod("onTouchEvent", Class.forName("android.view.MotionEvent")), chain -> {
            Object bar = invoke(chain, "getThisObject");
            Object event = invoke(chain, "getArg", 0);
            try { before(bar, event); }
            catch (Throwable error) { report(error); }
            try { return invoke(chain, "proceed"); }
            finally {
                try { after(bar, event); }
                catch (Throwable error) { report(error); }
            }
        });
        hook(module, view.getDeclaredMethod("E3", boolean.class), chain -> {
            Object bar = invoke(chain, "getThisObject");
            try {
                // Only the four native expansion animators; leave collapse,
                // hit testing, geometry and animation listeners intact.
                Class<?> base = Class.forName("db.r", false, loader);
                for (String name : new String[] {"a", "b", "c", "d"}) {
                    Field field = base.getDeclaredField(name);
                    field.setAccessible(true);
                    Object animator = field.get(bar);
                    if (animator != null) {
                        long duration = ((Number) invoke(animator, "getDuration")).longValue();
                        invoke(animator, "setDuration", Math.min(duration, 120L));
                        invoke(animator, "setStartDelay", 0L);
                    }
                }
            } catch (Throwable error) { report(error); }
            return invoke(chain, "proceed");
        });
    }

    private static Object ui(Object bar) throws Throwable {
        Object listener = field(bar, "d5");
        return listener == null ? null : field(listener, "a");
    }

    private static void before(Object bar, Object event) throws Throwable {
        Object cameraUi = ui(bar);
        if (cameraUi == null) return;
        int action = ((Number) invoke(event, "getActionMasked")).intValue();
        if (action == 0) {
            clear(cameraUi);
            ZoomCompat.cancel(cameraUi, "touch down");
            Gesture gesture = new Gesture(bar, cameraUi, event);
            // An already-open dial is positional input from its first event;
            // do not briefly start a button animation below touch slop.
            gesture.dragging = ((Number) field(bar, "E0")).intValue() == 2;
            synchronized (active) { active.put(cameraUi, gesture); }
        } else {
            Gesture gesture;
            synchronized (active) { gesture = active.get(cameraUi); }
            if (gesture == null) return;
            if (action == 2) {
                float dx = ((Number) invoke(event, "getX")).floatValue() - gesture.x;
                float dy = ((Number) invoke(event, "getY")).floatValue() - gesture.y;
                if (dx * dx + dy * dy > gesture.slopSquared) {
                    gesture.dragging = true;
                    gesture.unschedule();
                }
            }
        }
    }

    private static void after(Object bar, Object event) throws Throwable {
        Object cameraUi = ui(bar);
        if (cameraUi == null) return;
        int action = ((Number) invoke(event, "getActionMasked")).intValue();
        Gesture gesture;
        synchronized (active) { gesture = active.get(cameraUi); }
        if (gesture == null) return;
        if (action == 0 && Boolean.TRUE.equals(invoke(bar, "isEnabled"))
                && ((Number) field(bar, "E0")).intValue() == 0
                && Boolean.TRUE.equals(field(bar, "T1"))) {
            invoke(bar, "postDelayed", gesture.hold, HOLD_MS);
        } else if (action == 1 || action == 3) {
            if (gesture.diagnostic) {
                log("Direct zoom gesture: dragging=" + gesture.dragging + " updates=" + gesture.updates
                        + " elapsedMs=" + (System.nanoTime() - gesture.started) / 1000000L
                        + " firstUpdateMs=" + gesture.firstUpdateMs + " maxApplyUs=" + gesture.maxApplyUs
                        + " maxError=" + gesture.maxError);
            }
            clear(cameraUi);
        }
    }

    static boolean isDragging(Object ui) {
        synchronized (active) {
            Gesture gesture = active.get(ui);
            return gesture != null && gesture.dragging;
        }
    }

    static void applied(Object ui, float requested, long before) throws Throwable {
        Gesture gesture;
        synchronized (active) { gesture = active.get(ui); }
        if (gesture == null || !gesture.diagnostic) return;
        long now = System.nanoTime();
        if (gesture.updates++ == 0) gesture.firstUpdateMs = (now - gesture.started) / 1000000L;
        gesture.maxApplyUs = Math.max(gesture.maxApplyUs, (now - before) / 1000L);
        gesture.maxError = Math.max(gesture.maxError, Math.abs(requested - ((Number) field(ui, "i")).floatValue()));
    }

    static void clear(Object ui) {
        Gesture gesture;
        synchronized (active) { gesture = active.remove(ui); }
        if (gesture != null) {
            gesture.cancelled = true;
            gesture.unschedule();
        }
    }

    private static final class Gesture {
        final WeakReference<Object> bar;
        final WeakReference<Object> ui;
        final long started = System.nanoTime();
        final float x;
        final float y;
        final float slopSquared;
        final boolean diagnostic;
        final Runnable hold;
        boolean dragging;
        boolean cancelled;
        int updates;
        long firstUpdateMs = -1;
        long maxApplyUs;
        float maxError;

        Gesture(Object bar, Object ui, Object event) throws Throwable {
            this.bar = new WeakReference<>(bar);
            this.ui = new WeakReference<>(ui);
            x = ((Number) invoke(event, "getX")).floatValue();
            y = ((Number) invoke(event, "getY")).floatValue();
            Object config = invoke(Class.forName("android.view.ViewConfiguration"), "get", invoke(bar, "getContext"));
            int slop = ((Number) invoke(config, "getScaledTouchSlop")).intValue();
            slopSquared = slop * slop;
            diagnostic = ZoomCompat.diagnostic(ui);
            hold = () -> {
                Object view = this.bar.get();
                if (cancelled || dragging || view == null) return;
                try {
                    if (!Boolean.TRUE.equals(invoke(view, "isAttachedToWindow"))) return;
                    Object listener = field(view, "J6");
                    if (listener != null) {
                        invoke(listener, "onLongPress", (Object) null);
                        // Native long-press already marks this gesture handled.
                        // Treat subsequent values as direct input until release.
                        dragging = Boolean.TRUE.equals(field(view, "d2"));
                        if (diagnostic) log("Zoom dial hold: elapsedMs=" + (System.nanoTime() - started) / 1000000L
                                + " expanded=" + dragging);
                    }
                } catch (Throwable error) { report(error); }
            };
        }

        void unschedule() {
            Object view = bar.get();
            if (view != null) try { invoke(view, "removeCallbacks", hold); }
            catch (Throwable error) { report(error); }
        }
    }

    private static void report(Throwable error) {
        if (!failed) {
            failed = true;
            error("Fast zoom gesture adaptation failed", error);
        }
    }
}
