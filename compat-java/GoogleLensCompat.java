package oplusfix;

import java.lang.reflect.Method;

/** Keeps the camera's Google Lens button connected to the installed Google Lens deep link. */
public final class GoogleLensCompat {
    private GoogleLensCompat() { }

    public static void install(Object module, ClassLoader loader) {
        try {
            Class<?> presenter = Class.forName("xd.f", false, loader);
            Method update = presenter.getDeclaredMethod("n1", String.class, String.class, boolean.class);
            FeatureCompat.hook(module, update, chain -> {
                Object key = FeatureCompat.invoke(chain, "getArg", 0);
                if (!"key_show_googlelens_icon".equals(key)) return FeatureCompat.invoke(chain, "proceed");
                try {
                    Object instance = FeatureCompat.invoke(chain, "getThisObject");
                    Object activity = FeatureCompat.field(instance, "f");
                    Object intent = Class.forName("android.content.Intent")
                            .getConstructor(String.class).newInstance("android.intent.action.VIEW");
                    Object uri = FeatureCompat.invoke(Class.forName("android.net.Uri"), "parse", "googleapp://lens");
                    FeatureCompat.invoke(intent, "setData", uri);
                    FeatureCompat.invoke(activity, "startActivityForResult", intent, 0);
                    FeatureCompat.log("Camera Google Lens button opened the installed Lens deep link");
                } catch (Throwable error) {
                    FeatureCompat.error("Unable to launch Google Lens from the camera button", error);
                }
                return null;
            });
            FeatureCompat.log("Camera Google Lens integration installed");
        } catch (Throwable error) {
            FeatureCompat.error("Camera Google Lens integration failed to install", error);
        }
    }
}
