package oplusfix;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import static oplusfix.FeatureCompat.*;

/** A native camera preference with persistent Smooth Zoom controls. */
public final class ZoomSettings {
    private static final String PREFS = "oplusfix_camera_settings";
    private static final String ENABLED = "smooth_zoom_enabled";
    private static final String DURATION = "smooth_zoom_duration_ms";
    private static final String ROW = "oplusfix_smooth_zoom";
    private static final int DEFAULT_DURATION = 310;
    private static volatile Value cached;

    private ZoomSettings() { }

    static final class Value {
        final boolean enabled;
        final int durationMs;
        Value(boolean enabled, int duration) {
            this.enabled = enabled;
            this.durationMs = Math.max(100, Math.min(duration, 1000));
        }
    }

    static Value current() throws Throwable {
        Value value = cached;
        if (value == null) {
            Object prefs = invoke(PortRuntime.context, "getSharedPreferences", PREFS, 0);
            value = new Value(Boolean.TRUE.equals(invoke(prefs, "getBoolean", ENABLED, true)),
                    ((Number) invoke(prefs, "getInt", DURATION, DEFAULT_DURATION)).intValue());
            cached = value;
        }
        return value;
    }

    static void save(boolean enabled, int duration) throws Throwable {
        Value value = new Value(enabled, duration);
        Object prefs = invoke(PortRuntime.context, "getSharedPreferences", PREFS, 0);
        Object editor = invoke(prefs, "edit");
        invoke(editor, "putBoolean", ENABLED, value.enabled);
        invoke(editor, "putInt", DURATION, value.durationMs);
        invoke(editor, "apply");
        cached = value;
        log("Smooth Zoom settings saved: enabled=" + value.enabled + " durationMs=" + value.durationMs);
    }

    static void install(Object module, ClassLoader loader) {
        try {
            Class<?> fragment = Class.forName("com.oplus.camera.setting.CameraSettingActivityFragment", false, loader);
            hook(module, fragment.getDeclaredMethod("e", Class.forName("android.os.Bundle"), String.class), chain -> {
                Object result = invoke(chain, "proceed");
                try { addPreference(invoke(chain, "getThisObject"), loader); }
                catch (Throwable error) { error("Smooth Zoom setting row could not be added", error); }
                return result;
            });
        } catch (Throwable error) { error("Smooth Zoom settings installation failed", error); }
    }

    private static void addPreference(Object fragment, ClassLoader loader) throws Throwable {
        if (!"GENERAL".equals(String.valueOf(field(fragment, "r2")))) return;
        if (invoke(fragment, "a", ROW) != null) return;
        Object parent = invoke(fragment, "a", "pref_common_function");
        Object context = invoke(fragment, "getContext");
        if (parent == null || context == null) return;
        Class<?> contextType = Class.forName("android.content.Context");
        Object row = Class.forName("com.coui.appcompat.preference.COUIPreference", true, loader)
                .getConstructor(contextType).newInstance(context);
        set(row, "m", ROW);
        set(row, "i", "Smooth Zoom");
        set(row, "j", summary(current()));
        set(row, "g", 0);
        Class<?> click = Class.forName("androidx.preference.Preference$d", true, loader);
        Object listener = Proxy.newProxyInstance(click.getClassLoader(), new Class<?>[] {click}, (proxy, method, args) -> {
            if ("r".equals(method.getName())) {
                try { showDialog(context, row); }
                catch (Throwable error) { error("Unable to open Smooth Zoom settings", error); }
                return true;
            }
            return ZoomCompat.objectMethod(proxy, method, args);
        });
        set(row, "f", listener);
        invoke(parent, "i0", row);
        log("Added Smooth Zoom to Settings > General");
    }

    private static String summary(Value value) {
        return value.enabled ? "On · " + value.durationMs + " ms" : "Off";
    }

    private static Object widget(String name, Object context) throws Throwable {
        return Class.forName("android.widget." + name).getConstructor(Class.forName("android.content.Context")).newInstance(context);
    }

    private static void showDialog(Object context, Object row) throws Throwable {
        Value value = current();
        Object resources = invoke(context, "getResources");
        float density = ((Number) field(invoke(resources, "getDisplayMetrics"), "density")).floatValue();
        int padding = Math.round(24 * density);
        Object layout = widget("LinearLayout", context);
        invoke(layout, "setOrientation", 1);
        invoke(layout, "setPadding", padding, 0, padding, padding / 3);
        Object toggle = widget("Switch", context);
        invoke(toggle, "setText", "Enable Smooth Zoom");
        invoke(toggle, "setTextSize", 16f);
        invoke(toggle, "setMinHeight", Math.round(56 * density));
        invoke(toggle, "setChecked", value.enabled);
        invoke(layout, "addView", toggle);
        Object label = widget("TextView", context);
        invoke(label, "setText", "Duration: " + value.durationMs + " ms");
        invoke(label, "setTextSize", 14f);
        invoke(layout, "addView", label);
        Object slider = widget("SeekBar", context);
        invoke(slider, "setMax", 90);
        invoke(slider, "setProgress", (value.durationMs - 100) / 10);
        invoke(slider, "setContentDescription", "Smooth Zoom duration, 100 to 1000 milliseconds");
        invoke(slider, "setMinimumHeight", Math.round(48 * density));
        invoke(slider, "setEnabled", value.enabled);
        invoke(layout, "addView", slider);
        Object hint = widget("TextView", context);
        invoke(hint, "setText", "Duration controls zoom-button transitions in photo and video. Hold briefly to open the dial; dragging follows your finger immediately.");
        invoke(hint, "setTextSize", 13f);
        invoke(hint, "setPadding", 0, padding / 3, 0, padding / 2);
        invoke(layout, "addView", hint);
        Class<?> progress = Class.forName("android.widget.SeekBar$OnSeekBarChangeListener");
        invoke(slider, "setOnSeekBarChangeListener", Proxy.newProxyInstance(progress.getClassLoader(), new Class<?>[] {progress}, (proxy, method, args) -> {
            if ("onProgressChanged".equals(method.getName())) {
                invoke(label, "setText", "Duration: " + (100 + ((Number) args[1]).intValue() * 10) + " ms");
            }
            return ZoomCompat.objectMethod(proxy, method, args);
        }));
        Class<?> checked = Class.forName("android.widget.CompoundButton$OnCheckedChangeListener");
        invoke(toggle, "setOnCheckedChangeListener", Proxy.newProxyInstance(checked.getClassLoader(), new Class<?>[] {checked}, (proxy, method, args) -> {
            if ("onCheckedChanged".equals(method.getName())) invoke(slider, "setEnabled", args[1]);
            return ZoomCompat.objectMethod(proxy, method, args);
        }));
        Object builder = Class.forName("android.app.AlertDialog$Builder")
                .getConstructor(Class.forName("android.content.Context")).newInstance(context);
        invoke(builder, "setTitle", "Smooth Zoom");
        invoke(builder, "setView", layout);
        Class<?> click = Class.forName("android.content.DialogInterface$OnClickListener");
        Object saveListener = Proxy.newProxyInstance(click.getClassLoader(), new Class<?>[] {click}, (proxy, method, args) -> {
            if ("onClick".equals(method.getName())) {
                try {
                    save(Boolean.TRUE.equals(invoke(toggle, "isChecked")),
                            100 + ((Number) invoke(slider, "getProgress")).intValue() * 10);
                    invoke(row, "a0", summary(current()));
                } catch (Throwable error) { error("Unable to save Smooth Zoom settings", error); }
            }
            return ZoomCompat.objectMethod(proxy, method, args);
        });
        invoke(builder, "setPositiveButton", "Save", saveListener);
        invoke(builder, "setNegativeButton", "Cancel", null);
        invoke(builder, "setNeutralButton", "Reset", null);
        Object dialog = invoke(builder, "show");
        Class<?> viewClick = Class.forName("android.view.View$OnClickListener");
        Object reset = Proxy.newProxyInstance(viewClick.getClassLoader(), new Class<?>[] {viewClick}, (proxy, method, args) -> {
            if ("onClick".equals(method.getName())) {
                invoke(toggle, "setChecked", true);
                invoke(slider, "setProgress", (DEFAULT_DURATION - 100) / 10);
            }
            return ZoomCompat.objectMethod(proxy, method, args);
        });
        invoke(invoke(dialog, "getButton", -3), "setOnClickListener", reset);
    }

    private static void set(Object object, String name, Object value) throws Throwable {
        for (Class<?> type = object.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field target = type.getDeclaredField(name);
                target.setAccessible(true);
                target.set(object, value);
                return;
            } catch (NoSuchFieldException missing) { }
        }
        throw new NoSuchFieldException(object.getClass().getName() + "." + name);
    }
}
