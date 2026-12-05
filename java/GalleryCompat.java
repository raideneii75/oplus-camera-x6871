package oplusfix;

import java.lang.reflect.Method;

/** Routes the donor's real thumbnail handoff to an installed media viewer. */
public final class GalleryCompat {
    private GalleryCompat() { }

    public static void install(Object module, ClassLoader loader) {
        try {
            Class<?> helper = Class.forName("com.oplus.camera.helper.GalleryHelper", false, loader);
            Class<?> callback = Class.forName("com.oplus.camera.CameraManager$g", false, loader);
            Class<?> thumbnail = Class.forName("iq.g", false, loader);
            Method launch = helper.getDeclaredMethod("o", callback, thumbnail, boolean.class);
            FeatureCompat.hook(module, launch, chain -> {
                Object instance = FeatureCompat.invoke(chain, "getThisObject");
                Object media = FeatureCompat.invoke(chain, "getArg", 1);
                if (openThumbnail(instance, media)) return true;
                return FeatureCompat.invoke(chain, "proceed");
            });
            FeatureCompat.log("Installed native thumbnail gallery handoff");
        } catch (Throwable error) {
            FeatureCompat.error("Native thumbnail gallery handoff failed to install", error);
        }
    }

    private static boolean openThumbnail(Object helper, Object media) {
        try {
            if (media == null) return false;
            Object activity = FeatureCompat.field(helper, "a");
            if (activity == null) return false;
            Object keyguard = FeatureCompat.invoke(activity, "getSystemService", "keyguard");
            if (keyguard == null || Boolean.TRUE.equals(FeatureCompat.invoke(keyguard, "isKeyguardLocked"))) {
                return false;
            }
            Object uri = FeatureCompat.field(media, "b");
            if (uri == null) {
                FeatureCompat.log("Gallery handoff waiting for the displayed thumbnail URI");
                return false;
            }
            Object resolver = FeatureCompat.invoke(activity, "getContentResolver");
            Object mime = FeatureCompat.invoke(resolver, "getType", uri);
            if (!(mime instanceof String) || ((String) mime).isEmpty()) {
                mime = FeatureCompat.field(media, "c");
            }
            if (!(mime instanceof String) || !(((String) mime).startsWith("image/")
                    || ((String) mime).startsWith("video/"))) return false;
            Object intent = Class.forName("android.content.Intent").getConstructor(String.class)
                    .newInstance("android.intent.action.VIEW");
            FeatureCompat.invoke(intent, "setDataAndType", uri, mime);
            FeatureCompat.invoke(intent, "addFlags", 1);
            Object clip = FeatureCompat.invoke(Class.forName("android.content.ClipData"),
                    "newRawUri", "Camera capture", uri);
            FeatureCompat.invoke(intent, "setClipData", clip);
            Object packages = FeatureCompat.invoke(activity, "getPackageManager");
            FeatureCompat.invoke(intent, "setPackage", "com.gallery20");
            if (FeatureCompat.invoke(intent, "resolveActivity", packages) == null) {
                FeatureCompat.invoke(intent, "setPackage", new Object[] { null });
                if (FeatureCompat.invoke(intent, "resolveActivity", packages) == null) return false;
            }
            FeatureCompat.invoke(activity, "startActivity", intent);
            FeatureCompat.log("Opened displayed camera thumbnail: " + mime);
            return true;
        } catch (Throwable error) {
            FeatureCompat.error("Unable to open the displayed camera thumbnail", error);
            return false;
        }
    }
}
