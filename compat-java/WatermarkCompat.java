package oplusfix;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Uses the phone's displayed device name in camera watermark text. */
public final class WatermarkCompat {
    private static final String PREFS = "oplusfix_camera_settings";
    private static final String NAME_KEY = "watermark_device_name";
    private static final String ROW_KEY = "oplusfix_watermark_device_name";
    private static volatile String lastLoggedName;
    private static volatile boolean loggedPhotoGate;
    private static volatile ClassLoader cameraLoader;
    private static final Map<Class<?>, Field> preferenceFields = new ConcurrentHashMap<>();

    private WatermarkCompat() { }

    public static void install(Object module, ClassLoader loader) {
        cameraLoader = loader;
        try {
            Class<?> marketName = Class.forName("eu.d", false, loader);
            Method target = marketName.getDeclaredMethod("e");
            FeatureCompat.hook(module, target, chain -> {
                Object original = FeatureCompat.invoke(chain, "proceed");
                String name = currentDeviceName();
                if (name == null || name.isEmpty()) return original;
                if (!name.equals(original) && !name.equals(lastLoggedName)) {
                    lastLoggedName = name;
                    FeatureCompat.log("Watermark device name: " + name);
                }
                return name;
            });
            FeatureCompat.log("Device-name watermark adaptation installed");
        } catch (Throwable error) {
            FeatureCompat.error("Device-name watermark adaptation failed", error);
        }
        installPhotoWatermarkHooks(module, loader);
        installNamePreference(module, loader);
    }

    private static void installPhotoWatermarkHooks(Object module, ClassLoader loader) {
        try {
            Class<?> helper = Class.forName("lm.p0", false, loader);
            FeatureCompat.hook(module, helper.getDeclaredMethod("k"), chain -> {
                Object original = FeatureCompat.invoke(chain, "proceed");
                return Boolean.TRUE.equals(original) || photoWatermarkEnabled();
            });
            FeatureCompat.hook(module, helper.getDeclaredMethod("p", long.class, String.class,
                    String.class, boolean[].class), chain -> {
                Object original = FeatureCompat.invoke(chain, "proceed");
                return Boolean.TRUE.equals(original) || photoWatermarkEnabled();
            });
            Class<?> mode = Class.forName("com.oplus.camera.module.BaseMode", false, loader);
            FeatureCompat.hook(module, mode.getDeclaredMethod("Fe"), chain -> {
                Object original = FeatureCompat.invoke(chain, "proceed");
                return Boolean.TRUE.equals(original) || photoWatermarkEnabled();
            });
            FeatureCompat.log("Enabled photo-watermark gate adaptation installed");
        } catch (Throwable error) {
            FeatureCompat.error("Photo-watermark gate adaptation failed", error);
        }
    }

    /** Ensures the photo-specific switch follows the enabled watermark master switch. */
    private static boolean photoWatermarkEnabled() {
        try {
            Class<?> thread = Class.forName("android.app.ActivityThread");
            Object application = FeatureCompat.invoke(thread, "currentApplication");
            if (application == null) return false;
            Object manager = FeatureCompat.invoke(Class.forName("com.oplus.camera.data.DataManager", false, cameraLoader), "getInstance");
            Class<?> factory = Class.forName("jb.a", false, cameraLoader);
            Object masterKey = FeatureCompat.invoke(factory, "b", "pref_watermark_function_key");
            Object photoKey = FeatureCompat.invoke(factory, "b", "pref_watermark_capture_switch_key");
            Object master = FeatureCompat.invoke(manager, "b", masterKey, "off");
            if (!"on".equals(String.valueOf(master))) return false;

            Object applyMode = null;
            try {
                Class<?> keys = Class.forName("w9.d", false, cameraLoader);
                Object applyKey = keys.getField("p2").get(null);
                applyMode = FeatureCompat.invoke(manager, "b", applyKey, "Photo");
            } catch (Throwable ignored) { }
            String target = String.valueOf(applyMode);
            if (!target.isEmpty() && !"Photo".equalsIgnoreCase(target)) return false;

            boolean details = false;
            try {
                Object detailKey = factory.getField("b2").get(null);
                Object selected = FeatureCompat.invoke(manager, "b", detailKey,
                        FeatureCompat.invoke(Class.forName("com.oplus.camera.data.DataKey$StringSet", false, cameraLoader),
                                "valueOf", "phone"));
                details = selected instanceof java.util.Set && ((java.util.Set<?>) selected).contains("phone");
                if (!details) {
                    Object content = FeatureCompat.invoke(manager, "g", detailKey,
                            java.util.Collections.singleton("phone"));
                    FeatureCompat.log("Added device name to enabled photo-watermark details: " + content);
                }
            } catch (Throwable ignored) { }

            Object photo = FeatureCompat.invoke(manager, "b", photoKey, "off");
            if (!"on".equals(String.valueOf(photo))) {
                FeatureCompat.invoke(manager, "g", photoKey, "on");
                if (!loggedPhotoGate) {
                    loggedPhotoGate = true;
                    FeatureCompat.log("Photo watermark enabled to match the enabled watermark setting");
                }
            }
            return true;
        } catch (Throwable error) {
            FeatureCompat.error("Unable to synchronize the photo-watermark switch", error);
            return false;
        }
    }

    /** Adds a visible high-contrast device-name frame to the camera's APS-free JPEG output. */
    public static byte[] applySavedPhotoWatermark(byte[] jpeg, ClassLoader loader) {
        if (jpeg == null || jpeg.length < 4 || !photoWatermarkEnabled()) return null;
        Object bitmap = null;
        try {
            Class<?> factory = Class.forName("android.graphics.BitmapFactory");
            Object options = Class.forName("android.graphics.BitmapFactory$Options").getConstructor().newInstance();
            Field mutable = options.getClass().getField("inMutable");
            mutable.setBoolean(options, true);
            bitmap = FeatureCompat.invoke(factory, "decodeByteArray", jpeg, 0, jpeg.length, options);
            if (bitmap == null) throw new IllegalStateException("Camera JPEG could not be decoded for watermark composition");
            int width = ((Number) FeatureCompat.invoke(bitmap, "getWidth")).intValue();
            int height = ((Number) FeatureCompat.invoke(bitmap, "getHeight")).intValue();
            if (width <= 0 || height <= 0) return null;

            Object canvas = Class.forName("android.graphics.Canvas")
                    .getConstructor(Class.forName("android.graphics.Bitmap")).newInstance(bitmap);
            Class<?> paintType = Class.forName("android.graphics.Paint");
            Object frame = paintType.getConstructor(int.class).newInstance(3);
            Object styleType = Class.forName("android.graphics.Paint$Style");
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object stroke = Enum.valueOf((Class<? extends Enum>) styleType, "STROKE");
            FeatureCompat.invoke(frame, "setStyle", stroke);
            FeatureCompat.invoke(frame, "setStrokeWidth", Math.max(2f, width * 0.0018f));
            FeatureCompat.invoke(frame, "setColor", 0xD9000000);
            float inset = Math.max(5f, width * 0.018f);
            FeatureCompat.invoke(canvas, "drawRect", inset, inset, width - inset, height - inset, frame);
            FeatureCompat.invoke(frame, "setStrokeWidth", Math.max(1.5f, width * 0.0009f));
            FeatureCompat.invoke(frame, "setColor", 0xF2FFFFFF);
            float inner = inset + Math.max(2f, width * 0.0018f);
            FeatureCompat.invoke(canvas, "drawRect", inner, inner, width - inner, height - inner, frame);

            String name = currentDeviceName();
            if (name == null || name.isEmpty()) name = "Camera";
            String target = "Photo";
            try {
                Object manager = FeatureCompat.invoke(Class.forName("com.oplus.camera.data.DataManager", false, loader), "getInstance");
                Object applyKey = Class.forName("w9.d", false, loader).getField("p2").get(null);
                Object mode = FeatureCompat.invoke(manager, "b", applyKey, "Photo");
                if (mode != null && !String.valueOf(mode).isEmpty()) target = String.valueOf(mode);
            } catch (Throwable ignored) { }
            if (!"Photo".equalsIgnoreCase(target)) return null;
            boolean showName = true;
            boolean showDate = true;
            try {
                Object data = FeatureCompat.invoke(Class.forName("com.oplus.camera.data.DataManager", false, loader), "getInstance");
                Class<?> keyFactory = Class.forName("jb.a", false, loader);
                Object key = FeatureCompat.invoke(keyFactory, "b", "pref_watermark_function_key");
                Object watermark = FeatureCompat.invoke(data, "b", key, "off");
                showName = "on".equals(String.valueOf(watermark));
                Class<?> global = Class.forName("w9.d", false, loader);
                Object detailKey = global.getField("b2").get(null);
                Object selected = FeatureCompat.invoke(data, "b", detailKey,
                        FeatureCompat.invoke(Class.forName("com.oplus.camera.data.DataKey$StringSet", false, loader),
                                "valueOf", "phone"));
                if (selected instanceof java.util.Set) showName = showName && ((java.util.Set<?>) selected).contains("phone");
            } catch (Throwable ignored) { }
            String stamp = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                    .format(new java.util.Date());
            if (!showDate) stamp = "";
            Object label = paintType.getConstructor(int.class).newInstance(3);
            FeatureCompat.invoke(label, "setColor", 0xFFFFFFFF);
            FeatureCompat.invoke(label, "setTextSize", Math.max(18f, width * 0.018f));
            FeatureCompat.invoke(label, "setShadowLayer", Math.max(2f, width * 0.003f), 0f,
                    Math.max(1f, width * 0.0015f), 0xFF000000);
            float pad = Math.max(12f, width * 0.014f);
            float baseline = height - Math.max(24f, height * 0.035f);
            String text = (showName ? name : "") + (showDate && showName ? "  |  " : "") + stamp;
            float labelWidth = Math.min(width * 0.74f, Math.max(width * 0.30f, text.length() * width * 0.0105f));
            float boxLeft = width - inset - labelWidth - pad;
            float boxTop = baseline - Math.max(32f, width * 0.026f);
            Object background = paintType.getConstructor(int.class).newInstance(3);
            FeatureCompat.invoke(background, "setColor", 0x85000000);
            FeatureCompat.invoke(canvas, "drawRect", boxLeft, boxTop, width - inset, baseline + pad * 0.4f, background);
            FeatureCompat.invoke(label, "setTextSize", Math.max(16f, width * 0.015f));
            FeatureCompat.invoke(canvas, "drawText", text, boxLeft + pad * 0.45f,
                    baseline - pad * 0.15f, label);

            ByteArrayOutputStream output = new ByteArrayOutputStream(jpeg.length + 4096);
            Object jpegFormat = Class.forName("android.graphics.Bitmap$CompressFormat").getField("JPEG").get(null);
            Object encoded = FeatureCompat.invoke(bitmap, "compress", jpegFormat, 98, output);
            if (!Boolean.TRUE.equals(encoded)) throw new IllegalStateException("Watermarked JPEG encoding failed");
            byte[] result = output.toByteArray();
            if (result.length < 4 || result[0] != (byte) 0xFF || result[1] != (byte) 0xD8) {
                throw new IllegalStateException("Watermark renderer returned an invalid JPEG");
            }
            FeatureCompat.log("Visible photo frame watermark rendered for " + name + " (" + width + "x" + height + ")");
            return result;
        } catch (Throwable error) {
            FeatureCompat.error("Visible photo watermark rendering failed; preserving the original JPEG", error);
            return null;
        } finally {
            if (bitmap != null) {
                try { FeatureCompat.invoke(bitmap, "recycle"); } catch (Throwable ignored) { }
            }
        }
    }

    private static String currentDeviceName() {
        try {
            Class<?> thread = Class.forName("android.app.ActivityThread");
            Object application = FeatureCompat.invoke(thread, "currentApplication");
            if (application == null) return null;
            Object preferences = FeatureCompat.invoke(application, "getSharedPreferences", PREFS, 0);
            Object storedName = FeatureCompat.invoke(preferences, "getString", NAME_KEY, "");
            String custom = storedName instanceof String ? (String) storedName : "";
            custom = custom.trim();
            if (!custom.isEmpty()) return custom;
            Object resolver = FeatureCompat.invoke(application, "getContentResolver");
            Class<?> global = Class.forName("android.provider.Settings$Global");
            Object value = FeatureCompat.invoke(global, "getString", resolver, "device_name");
            if (!(value instanceof String)) return null;
            String name = ((String) value).trim();
            return name.isEmpty() ? null : name;
        } catch (Throwable error) {
            FeatureCompat.error("Unable to read Android device name for watermark", error);
            return null;
        }
    }

    private static void installNamePreference(Object module, ClassLoader loader) {
        try {
            Class<?> fragment = Class.forName("tp.j2", false, loader);
            Method createPreferences = fragment.getDeclaredMethod("e",
                    Class.forName("android.os.Bundle"), String.class);
            FeatureCompat.hook(module, createPreferences, chain -> {
                Object result = FeatureCompat.invoke(chain, "proceed");
                try {
                    addNamePreference(FeatureCompat.invoke(chain, "getThisObject"), loader);
                } catch (Throwable error) {
                    FeatureCompat.error("Watermark name setting row could not be added", error);
                }
                return result;
            });
            FeatureCompat.log("Editable watermark and gallery device-name row installed");
        } catch (Throwable error) {
            FeatureCompat.error("Editable watermark device-name row failed to install", error);
        }
    }

    private static void addNamePreference(Object fragment, ClassLoader loader) throws Throwable {
        Object watermark = FeatureCompat.invoke(fragment, "a", "pref_watermark_function_key");
        if (watermark == null || FeatureCompat.invoke(fragment, "a", ROW_KEY) != null) return;
        Object context = FeatureCompat.invoke(fragment, "getContext");
        if (context == null) return;

        Class<?> preferenceType = Class.forName("com.coui.appcompat.preference.COUIPreference", true, loader);
        Constructor<?> constructor = preferenceType.getConstructor(Class.forName("android.content.Context"));
        Object row = constructor.newInstance(context);
        setPreferenceField(row, "m", ROW_KEY);
        setPreferenceField(row, "i", "Custom device name");
        String savedName = customName(context);
        setPreferenceField(row, "j", savedName.isEmpty()
                ? "Used for watermark and gallery details. Blank uses the system device name."
                : savedName);

        Object author = FeatureCompat.invoke(fragment, "a", "pref_watermark_author_key");
        Object parent = author == null ? null : preferenceField(author, "q0");
        if (parent == null) parent = preferenceField(fragment, "t0");
        if (parent == null) return;
        if (author != null) {
            Object order = preferenceField(author, "g");
            if (order instanceof Number) setPreferenceField(row, "g", ((Number) order).intValue() + 1);
        }

        Class<?> clickType = Class.forName("androidx.preference.Preference$d", true, loader);
        Object listener = Proxy.newProxyInstance(clickType.getClassLoader(), new Class<?>[] {clickType},
                (proxy, method, args) -> {
                    if (method.getName().equals("r")) {
                        FeatureCompat.log("Custom device-name row tapped");
                        showNameDialog(context, row, loader);
                        return true;
                    }
                    if (method.getName().equals("toString")) return "OplusFix custom device-name preference";
                    if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                    if (method.getName().equals("equals")) return proxy == args[0];
                    return false;
                });
        setPreferenceField(row, "f", listener);
        FeatureCompat.invoke(parent, "i0", row);
        FeatureCompat.log("Added custom device-name row to watermark settings");
    }

    private static void showNameDialog(Object context, Object row, ClassLoader loader) throws Throwable {
        Object edit = Class.forName("android.widget.EditText").getConstructor(
                Class.forName("android.content.Context")).newInstance(context);
        FeatureCompat.invoke(edit, "setSingleLine", true);
        FeatureCompat.invoke(edit, "setInputType", 1);
        FeatureCompat.invoke(edit, "setHint", "Device name");
        FeatureCompat.invoke(edit, "setText", customName(context));

        Class<?> builderType = Class.forName("android.app.AlertDialog$Builder");
        Object builder = builderType.getConstructor(Class.forName("android.content.Context")).newInstance(context);
        FeatureCompat.invoke(builder, "setTitle", "Watermark and gallery device name");
        FeatureCompat.invoke(builder, "setView", edit);
        Class<?> clickType = Class.forName("android.content.DialogInterface$OnClickListener");
        Object saveListener = Proxy.newProxyInstance(clickType.getClassLoader(), new Class<?>[] {clickType},
                (proxy, method, args) -> {
                    if (method.getName().equals("onClick")) {
                        try {
                            Object editable = FeatureCompat.invoke(edit, "getText");
                            String name = String.valueOf(editable).trim();
                            saveCustomName(context, name);
                            setPreferenceField(row, "j", name.isEmpty()
                                    ? "Using the system device name for watermark and gallery details."
                                    : name);
                            FeatureCompat.invoke(row, "a0", String.valueOf(preferenceField(row, "j")));
                            FeatureCompat.log("Custom watermark and gallery device name saved");
                        } catch (Throwable error) {
                            FeatureCompat.error("Unable to save custom device name", error);
                        }
                    }
                    if (method.getName().equals("toString")) return "OplusFix custom device-name save listener";
                    if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                    if (method.getName().equals("equals")) return proxy == args[0];
                    return null;
                });
        FeatureCompat.invoke(builder, "setPositiveButton", "Save", saveListener);
        FeatureCompat.invoke(builder, "setNegativeButton", "Cancel", null);
        FeatureCompat.invoke(builder, "show");
    }

    private static String customName(Object context) throws Throwable {
        Object preferences = FeatureCompat.invoke(context, "getSharedPreferences", PREFS, 0);
        Object value = FeatureCompat.invoke(preferences, "getString", NAME_KEY, "");
        return value instanceof String ? (String) value : "";
    }

    private static void saveCustomName(Object context, String name) throws Throwable {
        Object preferences = FeatureCompat.invoke(context, "getSharedPreferences", PREFS, 0);
        Object editor = FeatureCompat.invoke(preferences, "edit");
        FeatureCompat.invoke(editor, "putString", NAME_KEY, name);
        FeatureCompat.invoke(editor, "apply");
    }

    private static Object preferenceField(Object instance, String name) throws Throwable {
        Field field = getPreferenceField(instance.getClass(), name);
        return field.get(instance);
    }

    private static void setPreferenceField(Object instance, String name, Object value) throws Throwable {
        Field field = getPreferenceField(instance.getClass(), name);
        field.set(instance, value);
    }

    private static Field getPreferenceField(Class<?> type, String name) throws Throwable {
        String cacheKey = type.getName() + "#" + name;
        Field cached = preferenceFields.get(type);
        if (cached != null && name.equals(cached.getName())) return cached;
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                preferenceFields.put(type, field);
                return field;
            } catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(cacheKey);
    }
}
