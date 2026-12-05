package oplusfix;

import java.lang.reflect.Method;

/** Opens the saved thumbnail with the installed Gallery20 viewer. */
public final class GalleryCompat {
    private static final int THUMBNAIL_ID = 0x7f09076e;

    private GalleryCompat() { }

    public static void install(Object module, ClassLoader loader) {
        try {
            Class<?> adapter = Class.forName("com.oplus.camera.util.AndroidTestAdapter", false, loader);
            Method click = adapter.getDeclaredMethod("onClickThumbnail");
            FeatureCompat.hook(module, click, chain -> {
                if (openLatestThumbnail(FeatureCompat.invoke(chain, "getThisObject"))) return true;
                return FeatureCompat.invoke(chain, "proceed");
            });
            FeatureCompat.log("Installed Gallery20 thumbnail handoff");
        } catch (Throwable error) {
            FeatureCompat.error("Gallery20 thumbnail handoff failed to install", error);
        }
        try {
            Class<?> view = Class.forName("android.view.View", false, loader);
            FeatureCompat.hook(module, view.getDeclaredMethod("performClick"), chain -> {
                Object instance = FeatureCompat.invoke(chain, "getThisObject");
                Object id = FeatureCompat.invoke(instance, "getId");
                if (id instanceof Number && ((Number) id).intValue() == THUMBNAIL_ID
                        && openThumbnailView(instance)) return true;
                return FeatureCompat.invoke(chain, "proceed");
            });
            FeatureCompat.log("Camera thumbnail click route installed");
        } catch (Throwable error) {
            FeatureCompat.error("Camera thumbnail click route failed to install", error);
        }
    }

    private static boolean openLatestThumbnail(Object adapter) {
        try {
            Object activity = FeatureCompat.field(adapter, "mActivity");
            if (activity == null) return false;
            Object view = FeatureCompat.invoke(activity, "findViewById", THUMBNAIL_ID);
            if (view == null) return false;
            Object uri = latestThumbnailUri(adapter);
            return openThumbnailView(view, uri);
        } catch (Throwable error) {
            FeatureCompat.error("Gallery20 could not open the camera thumbnail", error);
            return false;
        }
    }

    private static boolean openThumbnailView(Object view) {
        return openThumbnailView(view, latestThumbnailUriFromContext(view));
    }

    private static Object latestThumbnailUriFromContext(Object view) {
        try {
            Object activity = FeatureCompat.invoke(view, "getContext");
            while (activity != null && !Class.forName("android.app.Activity").isInstance(activity)) {
                if (!Class.forName("android.content.ContextWrapper").isInstance(activity)) return null;
                activity = FeatureCompat.invoke(activity, "getBaseContext");
            }
            if (activity == null) return null;
            Object manager = FeatureCompat.field(activity, "mCameraManager");
            return latestThumbnailUri(manager);
        } catch (Throwable error) {
            FeatureCompat.error("Unable to read the saved thumbnail URI", error);
            return null;
        }
    }

    private static Object latestThumbnailUri(Object adapterOrManager) {
        try {
            Object manager = adapterOrManager;
            try { manager = FeatureCompat.field(adapterOrManager, "mCameraManager"); }
            catch (Throwable ignored) { }
            Object modeManager = FeatureCompat.field(manager, "k0");
            Object captureManager = FeatureCompat.field(modeManager, "q0");
            Object latest = FeatureCompat.field(captureManager, "w");
            if (latest == null) latest = FeatureCompat.field(captureManager, "H");
            return latest == null ? null : FeatureCompat.field(latest, "b");
        } catch (Throwable error) {
            FeatureCompat.error("Camera has no finalized thumbnail URI available", error);
            return null;
        }
    }

    private static boolean openThumbnailView(Object view, Object uri) {
        try {
            if (uri == null) {
                FeatureCompat.log("Gallery handoff waiting for a thumbnail media URI");
                return false;
            }
            Object activity = FeatureCompat.invoke(view, "getContext");
            while (activity != null && !Class.forName("android.app.Activity").isInstance(activity)) {
                if (!Class.forName("android.content.ContextWrapper").isInstance(activity)) return false;
                activity = FeatureCompat.invoke(activity, "getBaseContext");
            }
            if (activity == null) return false;
            Object resolver = FeatureCompat.invoke(activity, "getContentResolver");
            Object mime = FeatureCompat.invoke(resolver, "getType", uri);
            String type = mime instanceof String && !((String) mime).isEmpty()
                    ? (String) mime : "image/*";
            Object intent = Class.forName("android.content.Intent").getConstructor(String.class)
                    .newInstance("android.intent.action.VIEW");
            FeatureCompat.invoke(intent, "setDataAndType", uri, type);
            FeatureCompat.invoke(intent, "setPackage", "com.gallery20");
            FeatureCompat.invoke(intent, "addFlags", 1);
            FeatureCompat.invoke(activity, "startActivity", intent);
            FeatureCompat.log("Opened camera thumbnail in Gallery20: " + type);
            return true;
        } catch (Throwable error) {
            FeatureCompat.error("Unable to route the camera thumbnail to Gallery20", error);
            return false;
        }
    }
}
