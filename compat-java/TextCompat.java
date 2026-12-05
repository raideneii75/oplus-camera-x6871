package oplusfix;

import java.lang.reflect.*;
import java.util.*;
import static oplusfix.FeatureCompat.*;

/** Bounds-checked luminance document detection for the fallback preview frames. */
public final class TextCompat {
    private static long frames;

    public static void install(Object module, ClassLoader loader) {
        try {
            Class<?> util = Class.forName("com.common.Util", false, loader);
            hook(module, util.getDeclaredMethod("loadJNILibrary", String.class), chain -> {
                if ("XDocProcessSDK-jni".equals(invoke(chain, "getArg", 0))) return null;
                return invoke(chain, "proceed");
            });
            Class<?> engine = Class.forName("com.oplus.camera.feature.supertext.e", false, loader);
            for (Method method : engine.getDeclaredMethods()) {
                if (!method.getName().equals("b") || method.getParameterCount() != 2) continue;
                hook(module, method, chain -> {
                    Object instance = invoke(chain, "getThisObject");
                    Field ready = engine.getDeclaredField("b");
                    ready.setAccessible(true);
                    ready.setBoolean(instance, true);
                    return null;
                });
            }
            Class<?> helper = Class.forName("com.oplus.ocs.camera.SuperTextHelper", false, loader);
            for (Method method : helper.getDeclaredMethods()) {
                if (method.getName().equals("detectTextByByteNative")) {
                    hook(module, method, chain -> {
                        byte[] image = (byte[]) invoke(chain, "getArg", 0);
                        int width = ((Number) invoke(chain, "getArg", 1)).intValue();
                        int height = ((Number) invoke(chain, "getArg", 2)).intValue();
                        int[] points = corners(image, width, height);
                        if (frames++ % 120 == 0) log("Host document detector: " + width + "x" + height + " found=" + (points != null));
                        return json(points);
                    });
                } else if (method.getName().equals("xnnReleaseGLSource")) {
                    hook(module, method, chain -> null);
                } else if (method.getName().equals("FindQuadByTextureNative")) {
                    hook(module, method, chain -> "");
                } else if (method.getName().equals("SetOESTextureID")) {
                    hook(module, method, chain -> false);
                }
            }
            log("Host document detector installed");
        } catch (Throwable error) {
            error("Document detection hooks failed", error);
        }
    }

    static String json(int[] points) {
        if (points == null) return "";
        StringBuilder result = new StringBuilder("{\"hasResult\":true,\"pointArr\":[");
        for (int i = 0; i < 4; i++) {
            if (i > 0) result.append(',');
            result.append("{\"x\":").append(points[i * 2]).append(",\"y\":").append(points[i * 2 + 1]).append('}');
        }
        return result.append("]}").toString();
    }

    public static int[] corners(byte[] yuv, int width, int height) {
        if (yuv == null || width < 32 || height < 32 || (long) width * height > yuv.length) return null;
        int step = Math.max(1, Math.max(width, height) / 240);
        int w = width / step, h = height / step, n = w * h;
        int[] gray = new int[n], histogram = new int[256];
        long sum = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int value = yuv[y * step * width + x * step] & 255;
            gray[y * w + x] = value;
            histogram[value]++;
            sum += value;
        }
        long lowSum = 0;
        int lowCount = 0, threshold = 0;
        double bestVariance = 0;
        for (int value = 0; value < 255; value++) {
            lowCount += histogram[value];
            lowSum += (long) value * histogram[value];
            int highCount = n - lowCount;
            if (lowCount == 0 || highCount == 0) continue;
            double difference = lowSum / (double) lowCount - (sum - lowSum) / (double) highCount;
            double variance = (double) lowCount * highCount * difference * difference;
            if (variance > bestVariance) { bestVariance = variance; threshold = value; }
        }
        if (bestVariance / ((double) n * n) < 180) return null;
        threshold = Math.max(90, Math.min(225, threshold + 12));
        boolean[] bright = new boolean[n], seen = new boolean[n];
        for (int i = 0; i < n; i++) bright[i] = gray[i] > threshold;
        int[] queue = new int[n], best = null;
        double bestArea = 0;
        for (int start = w + 1; start < n - w - 1; start++) {
            if (seen[start] || !bright[start]) continue;
            int read = 0, write = 1, border = 0;
            queue[0] = start; seen[start] = true;
            int tl = start, tr = start, br = start, bl = start;
            while (read < write) {
                int current = queue[read++], x = current % w, y = current / w;
                if (x <= 1 || y <= 1 || x >= w - 2 || y >= h - 2) border++;
                if (x + y < tl % w + tl / w) tl = current;
                if (x - y > tr % w - tr / w) tr = current;
                if (x + y > br % w + br / w) br = current;
                if (x - y < bl % w - bl / w) bl = current;
                if (x > 0) write = add(current - 1, bright, seen, queue, write);
                if (x + 1 < w) write = add(current + 1, bright, seen, queue, write);
                if (y > 0) write = add(current - w, bright, seen, queue, write);
                if (y + 1 < h) write = add(current + w, bright, seen, queue, write);
            }
            if (write < n * 0.10 || write > n * 0.92 || border > Math.sqrt(write) * 0.35) continue;
            int[] quad = {tl % w, tl / w, tr % w, tr / w, br % w, br / w, bl % w, bl / w};
            double area = 0;
            boolean valid = true;
            for (int i = 0; i < 4; i++) {
                int next = (i + 1) % 4, after = (i + 2) % 4;
                double dx = quad[next * 2] - quad[i * 2], dy = quad[next * 2 + 1] - quad[i * 2 + 1];
                double ex = quad[after * 2] - quad[next * 2], ey = quad[after * 2 + 1] - quad[next * 2 + 1];
                double length = Math.sqrt(dx * dx + dy * dy), second = Math.sqrt(ex * ex + ey * ey);
                if (length < Math.min(w, h) * 0.16 || Math.abs(dx * ex + dy * ey) > length * second * 0.65) valid = false;
                area += (double) quad[i * 2] * quad[next * 2 + 1] - (double) quad[next * 2] * quad[i * 2 + 1];
            }
            area = Math.abs(area) * 0.5;
            if (valid && area > n * 0.12 && area > bestArea && write / area > 0.70 && write / area < 1.15) {
                bestArea = area;
                best = quad;
            }
        }
        if (best != null) for (int i = 0; i < best.length; i++) best[i] *= step;
        return best;
    }

    private static int add(int index, boolean[] bright, boolean[] seen, int[] queue, int size) {
        if (bright[index] && !seen[index]) { seen[index] = true; queue[size++] = index; }
        return size;
    }
}
