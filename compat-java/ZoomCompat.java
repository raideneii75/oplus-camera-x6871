package oplusfix;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.WeakHashMap;

/** Smooths discrete zoom changes during video recording using the host zoom controller. */
public final class ZoomCompat {
    private static final long DURATION_MS = 110L;
    private static final ThreadLocal<Boolean> replaying = new ThreadLocal<>();
    private static final Map<Object, Object> animations = new WeakHashMap<>();

    private ZoomCompat() { }

    public static void install(Object module, ClassLoader loader) {
        try {
            Class<?> zoomUi = Class.forName("com.oplus.camera.feature.zoom.ui.j", false, loader);
            Method update = zoomUi.getDeclaredMethod("p", float.class, float.class,
                    boolean.class, boolean.class, boolean.class, boolean.class);
            FeatureCompat.hook(module, update, chain -> {
                if (Boolean.TRUE.equals(replaying.get())) return FeatureCompat.invoke(chain, "proceed");
                try {
                    Object ui = FeatureCompat.invoke(chain, "getThisObject");
                    Object manager = FeatureCompat.field(ui, "D0");
                    if (manager == null || !Boolean.TRUE.equals(FeatureCompat.invoke(manager, "isVideoRecording"))) {
                        cancelAnimation(ui);
                        return FeatureCompat.invoke(chain, "proceed");
                    }
                    float requested = ((Number) FeatureCompat.invoke(chain, "getArg", 0)).floatValue();
                    float endValue = ((Number) FeatureCompat.invoke(chain, "getArg", 1)).floatValue();
                    float current = ((Number) FeatureCompat.field(ui, "i")).floatValue();
                    // Pinch/drag events already arrive as a continuous stream. Only add
                    // interpolation to discrete zoom jumps such as the lens-step buttons.
                    if (!Float.isFinite(requested) || Float.compare(requested, endValue) != 0
                            || current <= 0f || Math.abs(requested - current) < 0.08f) {
                        cancelAnimation(ui);
                        return FeatureCompat.invoke(chain, "proceed");
                    }
                    float minimum = ((Number) FeatureCompat.field(ui, "k")).floatValue();
                    float maximum = ((Number) FeatureCompat.invoke(ui, "x")).floatValue();
                    if (maximum > minimum) requested = Math.max(minimum, Math.min(requested, maximum));
                    if (Math.abs(requested - current) < 0.08f) return FeatureCompat.invoke(chain, "proceed");
                    boolean[] flags = new boolean[4];
                    for (int index = 0; index < flags.length; index++) {
                        flags[index] = Boolean.TRUE.equals(FeatureCompat.invoke(chain, "getArg", index + 2));
                    }
                    animate(ui, update, current, requested, flags);
                    return null;
                } catch (Throwable error) {
                    FeatureCompat.error("Smooth video zoom failed; using the camera's direct zoom path", error);
                    return FeatureCompat.invoke(chain, "proceed");
                }
            });
            FeatureCompat.log("Responsive video zoom installed (110 ms, ease-out timing)");
        } catch (Throwable error) {
            FeatureCompat.error("Smooth video zoom installation failed", error);
        }
    }

    private static void animate(Object ui, Method update, float start, float target, boolean[] flags) throws Throwable {
        Class<?> animatorType = Class.forName("android.animation.ValueAnimator");
        Object animator = animatorType.getMethod("ofFloat", float[].class)
                .invoke(null, (Object) new float[] {0f, 1f});
        animatorType.getMethod("setDuration", long.class).invoke(animator, DURATION_MS);
        Object[] holder = new Object[] {animator};
        Class<?> updateListener = Class.forName("android.animation.ValueAnimator$AnimatorUpdateListener");
        Object listener = Proxy.newProxyInstance(updateListener.getClassLoader(), new Class<?>[] {updateListener},
                (proxy, method, args) -> {
                    if (!"onAnimationUpdate".equals(method.getName())) return null;
                    try {
                        Object manager = FeatureCompat.field(ui, "D0");
                        if (manager == null || !Boolean.TRUE.equals(FeatureCompat.invoke(manager, "isVideoRecording"))) {
                            apply(ui, update, target, flags);
                            FeatureCompat.invoke(holder[0], "cancel");
                            return null;
                        }
                        float fraction = ((Number) FeatureCompat.invoke(args[0], "getAnimatedFraction")).floatValue();
                        float value = interpolate(start, target, fraction);
                        apply(ui, update, value, flags);
                    } catch (Throwable error) {
                        FeatureCompat.error("Smooth video zoom frame failed", error);
                    }
                    return null;
                });
        animatorType.getMethod("addUpdateListener", updateListener).invoke(animator, listener);

        Class<?> animatorListener = Class.forName("android.animation.Animator$AnimatorListener");
        Object finishListener = Proxy.newProxyInstance(animatorListener.getClassLoader(),
                new Class<?>[] {animatorListener}, (proxy, method, args) -> {
                    if ("onAnimationEnd".equals(method.getName()) || "onAnimationCancel".equals(method.getName())) {
                        synchronized (animations) {
                            if (animations.get(ui) == holder[0]) animations.remove(ui);
                        }
                    }
                    return null;
                });
        Class.forName("android.animation.Animator").getMethod("addListener", animatorListener)
                .invoke(animator, finishListener);

        synchronized (animations) {
            Object previous = animations.put(ui, animator);
            if (previous != null) {
                try { FeatureCompat.invoke(previous, "cancel"); }
                catch (Throwable error) { FeatureCompat.error("Unable to replace previous zoom animation", error); }
            }
        }
        FeatureCompat.log("Responsive video zoom transition: " + start + " -> " + target + " in " + DURATION_MS + " ms");
        FeatureCompat.invoke(animator, "start");
    }

    private static float interpolate(float start, float end, float fraction) {
        float linear = Math.max(0f, Math.min(1f, fraction));
        float t = 1f - (1f - linear) * (1f - linear) * (1f - linear);
        double from = Math.log(Math.max(0.1f, start));
        double to = Math.log(Math.max(0.1f, end));
        return (float) Math.exp(from + (to - from) * t);
    }

    private static void cancelAnimation(Object ui) {
        Object previous;
        synchronized (animations) {
            previous = animations.remove(ui);
        }
        if (previous != null) {
            try { FeatureCompat.invoke(previous, "cancel"); }
            catch (Throwable error) { FeatureCompat.error("Unable to cancel interrupted zoom animation", error); }
        }
    }

    private static void apply(Object ui, Method update, float value, boolean[] flags) throws Throwable {
        Boolean previous = replaying.get();
        replaying.set(Boolean.TRUE);
        try {
            update.invoke(ui, value, value, flags[0], flags[1], flags[2], flags[3]);
        } finally {
            if (previous == null) replaying.remove();
            else replaying.set(previous);
        }
    }
}
