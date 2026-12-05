package oplusfix;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.*;
import java.util.Map;

/** Adapts the existing APS-disabled JPEG path to the app's completion contract. */
public final class CameraCompat {
    private static final ThreadLocal<Capture> capture = new ThreadLocal<>();
    private static ClassLoader cameraLoader;

    public static void setLoader(ClassLoader loader) {
        cameraLoader = loader;
    }

    private static final class Capture {
        Object image;
        Object tag;
        long timestamp;
        int width;
        int height;
        ClassLoader loader;
    }

    public static void startCapture(Object adapter) {
        try {
            Class<?> config = Class.forName("com.oplus.ocs.camera.consumer.apsAdapter.config.AlgoSwitchConfig", false,
                    adapter.getClass().getClassLoader());
            if (((Number) config.getMethod("getApsMode").invoke(null)).intValue() == 0) {
                Field index = adapter.getClass().getDeclaredField("innerShutterIndex");
                index.setAccessible(true);
                index.setInt(adapter, -1);
                log("Reset APS-disabled shutter index for new capture");
            }
        } catch (Throwable error) {
            logError("Shutter index adaptation failed", error);
        }
    }

    public static Object beginCapture(Object task) {
        Capture previous = capture.get();
        capture.remove();
        try {
            ClassLoader loader = task.getClass().getClassLoader();
            Class<?> config = Class.forName("com.oplus.ocs.camera.consumer.apsAdapter.config.AlgoSwitchConfig", false, loader);
            if (((Number) config.getMethod("getApsMode").invoke(null)).intValue() != 0
                    || field(task, "val$apsResult") != null) return previous;
            Object image = field(task, "val$image");
            Object request = field(task, "val$captureRequest");
            if (image == null || request == null) return previous;
            Capture current = new Capture();
            current.image = image;
            current.tag = call(request, "getTag");
            current.timestamp = ((Number) call(image, "getTimestamp")).longValue();
            current.width = ((Number) call(image, "getWidth")).intValue();
            current.height = ((Number) call(image, "getHeight")).intValue();
            current.loader = cameraLoader != null ? cameraLoader : loader;
            if (current.timestamp <= 0 || current.width <= 0 || current.height <= 0) return previous;
            capture.set(current);
            prepareJpeg(current);
            byte[] jpeg = (byte[]) call(image, "getImage");
            log("JPEG callback: timestamp=" + current.timestamp + " size=" + current.width + "x" + current.height
                    + " bytes=" + (jpeg == null ? -1 : jpeg.length)
                    + " jpegHeader=" + (jpeg != null && jpeg.length > 2 && jpeg[0] == (byte) 255 && jpeg[1] == (byte) 216));
            Object builder = Class.forName("com.oplus.ocs.camera.appinterface.CameraPictureCallbackAdapter$PictureResult$Builder", true, loader)
                    .getConstructor().newInstance();
            Object result = field(task, "val$captureResult");
            if (result != null) call(builder, "setCaptureResult", result);
            completeBuilder(builder);
            Class<?> otherKeys = Class.forName("com.oplus.ocs.camera.common.parameter.apsadapter.ApsOtherParameter", true, loader);
            @SuppressWarnings("unchecked")
            Map<String, Object> values = (Map<String, Object>) field(builder, "mCustomParameterMap");
            put(values, otherKeys, "KEY_REQUEST_TAG", field(current.tag, "mAppOpaqueObj"));
            Object adapter = field(field(task, "this$1"), "mCameraPictureCallbackAdapter");
            Object completion = call(builder, "build");
            call(adapter, "onCaptureCompleted", request, completion);
            call(adapter, "onFinishAddFrame", completion);
            call(adapter, "afterProcessImage", 0, completion);
            log("Delivered JPEG frame and processing completion for " + current.timestamp);
        } catch (Throwable error) {
            logError("JPEG completion adaptation failed", error);
        }
        return previous;
    }

    private static void prepareJpeg(Capture current) {
        try {
            // buildJpegImage converts sensor YUV without rotating its pixels or adding EXIF.
            // Its source type is 4; APS/native JPEGs must retain their existing orientation.
            if (((Number) call(current.image, "getSourceType")).intValue() != 4
                    || ((Number) call(current.image, "getFormat")).intValue() != 256) return;
            byte[] jpeg = (byte[]) call(current.image, "getImage");
            if (jpeg == null || jpeg.length < 2 || jpeg[0] != (byte) 255 || jpeg[1] != (byte) 216) return;
            int rotation = ((Number) field(current.tag, "mOrientation")).intValue();
            rotation = (rotation % 360 + 360) % 360;
            if (rotation % 90 != 0) return;
            Class<?> type = Class.forName("com.oplus.exif.OplusExifInterface", true, current.loader);
            Object exif = type.getConstructor().newInstance();
            call(exif, "readExif", jpeg);
            int key = type.getField("TAG_ORIENTATION").getInt(null);
            Object existing = call(exif, "getTagIntValue", key);
            if (existing == null || ((Number) existing).intValue() < 1
                    || ((Number) existing).intValue() > 8) {
                int orientation = ((Number) type.getMethod("getOrientationValueForRotation", int.class)
                        .invoke(null, rotation)).intValue();
                Object tag = call(exif, "buildTag", key, orientation);
                if (tag == null) throw new IllegalStateException("Unable to build JPEG orientation tag");
                call(exif, "setTag", tag);
                ByteArrayOutputStream output = new ByteArrayOutputStream(jpeg.length + 512);
                call(exif, "writeExif", jpeg, output);
                jpeg = output.toByteArray();
                setField(current.image, "mOrientation", rotation);
                log("JPEG orientation restored: rotation=" + rotation + " exif=" + orientation
                        + " size=" + current.width + "x" + current.height);
            }
            byte[] watermarked = WatermarkCompat.applySavedPhotoWatermark(jpeg, current.loader);
            if (watermarked != null) {
                jpeg = watermarked;
                try {
                    int orientation = ((Number) type.getMethod("getOrientationValueForRotation", int.class)
                            .invoke(null, rotation)).intValue();
                    Object restoredExif = type.getConstructor().newInstance();
                    call(restoredExif, "readExif", jpeg);
                    Object restored = call(restoredExif, "getTagIntValue", key);
                    if (restored == null || ((Number) restored).intValue() < 1
                            || ((Number) restored).intValue() > 8) {
                        Object tag = call(restoredExif, "buildTag", key, orientation);
                        if (tag != null) {
                            call(restoredExif, "setTag", tag);
                            ByteArrayOutputStream output = new ByteArrayOutputStream(jpeg.length + 512);
                            call(restoredExif, "writeExif", jpeg, output);
                            jpeg = output.toByteArray();
                            log("JPEG orientation retained after visible watermark rendering: " + orientation);
                        }
                    }
                } catch (Throwable error) {
                    logError("Watermarked JPEG orientation restoration failed", error);
                }
            }
            setField(current.image, "mImage", jpeg);
            setField(current.image, "mDataSize", (long) jpeg.length);
        } catch (Throwable error) {
            logError("JPEG orientation adaptation failed", error);
        }
    }

    public static void endCapture(Object previous) {
        if (previous == null) capture.remove();
        else capture.set((Capture) previous);
    }

    @SuppressWarnings("unchecked")
    public static void completeBuilder(Object builder) {
        Capture current = capture.get();
        if (current == null) return;
        try {
            if (field(builder, "mApsResult") != null || field(builder, "mImageItemInfo") != null) return;
            Map<String, Object> values = (Map<String, Object>) field(builder, "mCustomParameterMap");
            Class<?> keys = Class.forName("com.oplus.ocs.camera.common.parameter.apsadapter.ApsImageCategoryParameter", true, current.loader);
            put(values, keys, "KEY_IMAGE_CATEGORY_IS_VALID", true);
            put(values, keys, "KEY_IMAGE_CATEGORY_MERGE_IDENTITY", current.timestamp);
            put(values, keys, "KEY_IMAGE_CATEGORY_IMAGE_TIME_STAMP", current.timestamp);
            put(values, keys, "KEY_IMAGE_CATEGORY_META_TIME_STAMP", current.timestamp);
            put(values, keys, "KEY_IMAGE_CATEGORY_WIDTH", current.width);
            put(values, keys, "KEY_IMAGE_CATEGORY_HEIGHT", current.height);
            put(values, keys, "KEY_IMAGE_CATEGORY_FORMAT", 256);
            boolean burst = Boolean.TRUE.equals(field(current.tag, "mbBurstShot"));
            put(values, keys, "KEY_IMAGE_CATEGORY_BURST_SHOT", burst);
            put(values, keys, "KEY_IMAGE_CATEGORY_BURST_SHOT_FLAG_ID", burst ? field(current.tag, "mBurstShotFlagId") : -1L);
            put(values, keys, "KEY_IMAGE_CATEGORY_BURST_CAPTURE_TYPE", field(current.tag, "mBurstCaptureType"));
            put(values, keys, "KEY_IMAGE_CATEGORY_REC_BURST_NUMBER", 1);
            put(values, keys, "KEY_IMAGE_CATEGORY_MERGE_CAPTURE_JOB_TYPE", field(current.tag, "mCaptureJobType"));
            put(values, keys, "KEY_IMAGE_CATEGORY_END_OF_CAPTURE", true);
            put(values, keys, "KEY_RESULT_CAPTURE_FOR_VIDEO", field(current.tag, "mbCaptureForVideo"));
            put(values, keys, "KEY_CAPTURES_STILL_PENDING", false);
            put(values, keys, "KEY_CAPTURE_REQUEST_ID", field(current.tag, "mRequestId"));
            // This path supplies a finished standard JPEG. Avoid the optional OPlus-only
            // trailer writer, whose FileExtender native dependency fails on this device.
            Class<?> imageKeys = Class.forName("com.oplus.ocs.camera.common.parameter.apsadapter.ApsImageResultParameter", true, current.loader);
            put(values, imageKeys, "KEY_IMAGE_RESULT_EXTEND_IN_APS", true);
            log("Completed JPEG metadata for " + current.timestamp);
        } catch (Throwable error) {
            log("JPEG metadata adaptation failed: " + error);
        }
    }

    private static void put(Map<String, Object> values, Class<?> holder, String name, Object value) throws Exception {
        Object key = holder.getField(name).get(null);
        values.put((String) call(key, "getName"), value);
    }

    private static Object field(Object instance, String name) throws Exception {
        for (Class<?> type = instance.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(instance);
            } catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(instance.getClass().getName() + "." + name);
    }

    private static void setField(Object instance, String name, Object value) throws Exception {
        Field field = instance.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(instance, value);
    }

    private static Object call(Object instance, String name, Object... arguments) throws Exception {
        for (Method method : instance.getClass().getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == arguments.length) {
                Class<?>[] types = method.getParameterTypes();
                boolean matches = true;
                for (int i = 0; i < types.length; i++) {
                    if (arguments[i] != null && !types[i].isInstance(arguments[i])
                            && !(types[i] == int.class && arguments[i] instanceof Integer)) matches = false;
                }
                if (!matches) continue;
                method.setAccessible(true);
                return method.invoke(instance, arguments);
            }
        }
        throw new NoSuchMethodException(instance.getClass().getName() + "." + name);
    }

    private static void log(String message) {
        try {
            Class.forName("android.util.Log").getMethod("i", String.class, String.class)
                    .invoke(null, "OplusFix", message);
        } catch (Exception ignored) { }
    }

    private static void logError(String message, Throwable error) {
        while (error instanceof InvocationTargetException && error.getCause() != null) error = error.getCause();
        try {
            Class.forName("android.util.Log").getMethod("e", String.class, String.class, Throwable.class)
                    .invoke(null, "OplusFix", message, error);
        } catch (Exception ignored) { }
    }
}
