package oplusfix;

import java.lang.reflect.Method;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Uses the phone's displayed device name with both donor watermark styles. */
public final class WatermarkCompat {
    private static final String PREFS = "oplusfix_camera_settings";
    private static final String NAME_KEY = "watermark_device_name";
    private static final String ROW_KEY = "oplusfix_watermark_device_name";
    private static volatile String lastLoggedName;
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
            FeatureCompat.log("General and border photo-watermark gates installed");
        } catch (Throwable error) {
            FeatureCompat.error("Photo-watermark gate adaptation failed", error);
        }
    }

    /** Read the selection without changing switches or the selected detail fields. */
    private static boolean photoWatermarkEnabled() {
        try {
            return OriginalWatermark.photoEnabled(cameraLoader);
        } catch (Throwable error) {
            FeatureCompat.error("Unable to read photo-watermark switches", error);
            return false;
        }
    }

    public static byte[] applySavedPhotoWatermark(byte[] jpeg, ClassLoader loader) {
        return OriginalWatermark.apply(jpeg, loader);
    }

    public static byte[] applySavedPhotoWatermark(byte[] jpeg,ClassLoader loader,Object captureResult,Object requestTag) {
        return OriginalWatermark.apply(jpeg,loader,captureResult,requestTag);
    }

    static String currentDeviceName() {
        try {
            Object application = FeatureCompat.invoke(Class.forName("android.app.ActivityThread"), "currentApplication");
            if (application == null) return null;
            Object preferences = FeatureCompat.invoke(application, "getSharedPreferences", PREFS, 0);
            Object storedName = FeatureCompat.invoke(preferences, "getString", NAME_KEY, "");
            String custom = storedName instanceof String ? ((String) storedName).trim() : "";
            if (!custom.isEmpty()) return custom;
            Object resolver = FeatureCompat.invoke(application, "getContentResolver");
            Object value = FeatureCompat.invoke(Class.forName("android.provider.Settings$Global"), "getString", resolver, "device_name");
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
            Method createPreferences = fragment.getDeclaredMethod("e", Class.forName("android.os.Bundle"), String.class);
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
        if (watermark == null) watermark = FeatureCompat.invoke(fragment, "a", "pref_hasselblad_watermark_function_key");
        if (watermark == null) watermark = FeatureCompat.invoke(fragment, "a", "pref_watermark_border_color_key");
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
                ? "Used for photo, frame, video and gallery details. Blank uses the system device name." : savedName);
        Object author = FeatureCompat.invoke(fragment, "a", "pref_watermark_author_key");
        Object parent = author == null ? null : preferenceField(author, "q0");
        if (parent == null) parent = preferenceField(watermark, "q0");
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
                        showNameDialog(context, row, fragment, loader);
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

    private static void showNameDialog(Object context, Object row, Object fragment, ClassLoader loader) throws Throwable {
        Object edit = Class.forName("android.widget.EditText").getConstructor(Class.forName("android.content.Context")).newInstance(context);
        FeatureCompat.invoke(edit, "setSingleLine", true);
        FeatureCompat.invoke(edit, "setInputType", 1);
        FeatureCompat.invoke(edit, "setHint", "Device name");
        FeatureCompat.invoke(edit, "setText", customName(context));
        Object builder = Class.forName("android.app.AlertDialog$Builder").getConstructor(Class.forName("android.content.Context")).newInstance(context);
        FeatureCompat.invoke(builder, "setTitle", "Custom watermark device name");
        FeatureCompat.invoke(builder, "setView", edit);
        Class<?> clickType = Class.forName("android.content.DialogInterface$OnClickListener");
        Object saveListener = Proxy.newProxyInstance(clickType.getClassLoader(), new Class<?>[] {clickType},
                (proxy, method, args) -> {
                    if (method.getName().equals("onClick")) {
                        try {
                            String name = String.valueOf(FeatureCompat.invoke(edit, "getText")).trim();
                            saveCustomName(context, name);
                            setPreferenceField(row, "j", name.isEmpty()
                                    ? "Using the system device name for watermark and gallery details." : name);
                            FeatureCompat.invoke(row, "a0", String.valueOf(preferenceField(row, "j")));
                            FeatureCompat.log("Custom photo/frame/video watermark device name saved");
                            // Recreate this settings activity so its cached native frame
                            // preview is rebuilt with the new name as well as saved photos.
                            Object activity = FeatureCompat.invoke(fragment, "getActivity");
                            if (activity != null) FeatureCompat.invoke(activity, "recreate");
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
        return getPreferenceField(instance.getClass(), name).get(instance);
    }

    private static void setPreferenceField(Object instance, String name, Object value) throws Throwable {
        getPreferenceField(instance.getClass(), name).set(instance, value);
    }

    private static Field getPreferenceField(Class<?> type, String name) throws Throwable {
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
        throw new NoSuchFieldException(type.getName() + "#" + name);
    }
}
