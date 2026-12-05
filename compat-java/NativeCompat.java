package oplusfix;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.zip.*;
import static oplusfix.FeatureCompat.*;

/** Supply the existing text engine with its missing isolated native dependencies. */
public final class NativeCompat {
    private static boolean loaded;

    public static void install(Object module, ClassLoader loader) {
        try {
            Class<?> util = Class.forName("com.common.Util", false, loader);
            hook(module, util.getDeclaredMethod("loadJNILibrary", String.class), chain -> {
                if (!"XDocProcessSDK-jni".equals(invoke(chain, "getArg", 0))) return invoke(chain, "proceed");
                loadText(util);
                return null;
            });
            log("Text-engine native dependency loader installed");
        } catch (Throwable error) {
            error("Text-engine loader installation failed", error);
        }
    }

    private static synchronized void loadText(Class<?> caller) throws Throwable {
        if (loaded) return;
        Object app = invoke(Class.forName("android.app.ActivityThread"), "currentApplication");
        Object pm = invoke(app, "getPackageManager");
        Object info = invoke(pm, "getApplicationInfo", "io.github.lsposed.disableflagsecure", 0);
        String apk = String.valueOf(field(info, "sourceDir"));
        File cache = new File((File) invoke(app, "getFilesDir"), "oplusfix-text-v2");
        if (!cache.isDirectory() && !cache.mkdirs()) throw new IOException("Cannot create text dependency directory");
        Object runtime = invoke(Runtime.class, "getRuntime");
        Method load = Runtime.class.getDeclaredMethod("load0", Class.class, String.class);
        load.setAccessible(true);
        try (ZipFile zip = new ZipFile(apk)) {
            for (String name : new String[] {"libYTCommon.so", "libYTCommonXImage.so", "libXDocProcessSDK.so", "libSuperTextWrapper.so", "libXDocProcessSDK-jni.so"}) {
                ZipEntry entry = zip.getEntry("assets/oplusfix-libs/" + name);
                if (entry == null) throw new IOException("Missing text dependency " + name);
                File destination = new File(cache, name);
                if (!destination.isFile() || destination.length() != entry.getSize()) {
                    if (destination.exists() && !destination.delete()) throw new IOException("Cannot replace dependency " + name);
                    try (InputStream source = zip.getInputStream(entry)) {
                        Files.copy(source, destination.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    }
                    destination.setReadOnly();
                }
                try { load.invoke(runtime, caller, destination.getAbsolutePath()); }
                catch (InvocationTargetException error) { throw error.getCause(); }
                log("Loaded text dependency " + name);
            }
        }
        loaded = true;
    }
}
