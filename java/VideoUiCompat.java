package oplusfix;

import static oplusfix.FeatureCompat.*;

/** Resolve an explicit rear EIS selection before the donor builds its session. */
public final class VideoUiCompat {
    static boolean requiresVideoReset(String fps,String size) {
        boolean knownSize="video_size_1080p".equals(size)||"video_size_720p".equals(size)
                ||"video_size_4kuhd".equals(size);
        if(!knownSize || !("30".equals(fps)||"60".equals(fps)))return true;
        return !VideoCompat.electronicStabilization("0",true,Integer.parseInt(fps),"video_size_4kuhd".equals(size));
    }
    public static void prepare(Object presenter,Object key,Object value)throws Throwable {
        if(!"on".equals(value))return;
        String name=key instanceof String?(String)key:String.valueOf(invoke(key,"getName"));
        if(!"pref_video_super_eis_key".equals(name)
                || !"commonVideo".equals(invoke(presenter,"getCameraMode"))
                || Boolean.TRUE.equals(invoke(presenter,"isFrontCamera"))
                || Boolean.TRUE.equals(invoke(presenter,"isVideoRecording")))return;
        String id=String.valueOf(invoke(presenter,"getCameraId"));
        if(!VideoCompat.supportsEis(id))return;
        ClassLoader loader=presenter.getClass().getClassLoader();
        Class<?> scoped=Class.forName("ra.q0",false,loader);
        Object fpsKey=Class.forName("vd.a",false,loader).getField("d").get(null);
        Object sizeKey=Class.forName("ye.a",false,loader).getField("a").get(null);
        String fps=String.valueOf(invoke(scoped,"b",fpsKey,"commonVideo","30"));
        String size=String.valueOf(invoke(scoped,"b",sizeKey,"commonVideo","video_size_1080p"));
        if(!requiresVideoReset(fps,size))return;
        // Quietly change the two mode-scoped values as one user selection.
        // Notifying either observer here creates an intermediate 60-FPS EIS
        // session, which the donor immediately rejects and switches back off.
        invoke(scoped,"h",fpsKey,"commonVideo","30",false);
        invoke(scoped,"h",sizeKey,"commonVideo","video_size_1080p",false);
        Object settings=invoke(invoke(presenter,"getMainUIContainer"),"He");
        for(String option:new String[]{"pref_video_fps_key","pref_video_size_key","pref_video_size_and_fps"})
            invoke(settings,"yd",option);
        log("Host EIS selection: camera="+id+" "+size+"/"+fps+" -> video_size_1080p/30");
    }
}
