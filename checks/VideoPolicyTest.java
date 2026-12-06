package oplusfix;

import java.lang.reflect.*;
import java.util.*;

/** Verify the X6871 video extension and conservative capability fallbacks. */
public final class VideoPolicyTest {
    private static int passed;

    private static void check(String label,boolean condition) {
        if(!condition)throw new AssertionError(label);
        passed++;
        System.out.println("PASS "+label);
    }

    @SuppressWarnings("unchecked")
    private static void caps(String id,boolean ois,boolean anti,boolean standard,String... keys)throws Exception {
        Class<?> type=Class.forName("oplusfix.VideoCompat$Caps");
        Constructor<?> ctor=type.getDeclaredConstructor();ctor.setAccessible(true);
        Object record=ctor.newInstance();
        for(String name:new String[]{"ois","anti","standardEis"}) {
            Field f=type.getDeclaredField(name);f.setAccessible(true);
            f.setBoolean(record,name.equals("ois")?ois:name.equals("anti")?anti:standard);
        }
        Field requests=type.getDeclaredField("requests");requests.setAccessible(true);
        ((Set<String>)requests.get(record)).addAll(Arrays.asList(keys));
        Field cameras=VideoCompat.class.getDeclaredField("cameras");cameras.setAccessible(true);
        ((Map<String,Object>)cameras.get(null)).put(id,record);
    }

    private static void host(boolean enabled,boolean hfps,boolean uhd60)throws Exception {
        Field x=VideoCompat.class.getDeclaredField("x6871");x.setAccessible(true);x.set(null,enabled);
        Class<?> type=Class.forName("oplusfix.VideoCompat$Caps");
        Field map=VideoCompat.class.getDeclaredField("cameras");map.setAccessible(true);
        Object record=((Map<?,?>)map.get(null)).get("0");
        for(String name:new String[]{"hfps","uhd60"}) {
            Field f=type.getDeclaredField(name);f.setAccessible(true);f.setBoolean(record,name.equals("hfps")?hfps:uhd60);
        }
    }

    public static final class Replacement {
        int replacements,closes;
        public void replaceSessionClose(){replacements++;}
        public void close(){closes++;}
    }
    public static final class Legacy {
        int closes;
        public void close(){closes++;}
    }
    public static final class Failure {
        public void replaceSessionClose(){throw new SecurityException("unexpected camera failure");}
        public void close(){throw new AssertionError("must not retry a failed replacement close");}
    }

    public static void main(String[] args)throws Throwable {
        check("FPS selection stays visible with EIS",Boolean.TRUE.equals(ConfigCompat.override("com.oplus.feature.video.eis.fps.setting.suppot")));
        check("unknown host does not advertise all-FPS EIS",Boolean.FALSE.equals(ConfigCompat.override("com.oplus.feature.video.super.eis.all.fps.support")));
        check("unknown host does not advertise 4K EIS",Boolean.FALSE.equals(ConfigCompat.override("com.oplus.feature.video.super.eis.4k.support")));
        caps("0",true,true,false,"com.transsion.antivideoMode");
        check("X6871 vendor EIS admitted",VideoCompat.supportsEis("0"));
        caps("0",false,true,false,"com.transsion.antivideoMode");
        check("vendor EIS without OIS admitted",VideoCompat.supportsEis("0"));
        caps("0",false,false,true,"android.control.videoStabilizationMode");
        check("standard EIS without vendor or OIS admitted",VideoCompat.supportsEis("0"));
        caps("0",true,true,false);
        check("vendor availability alone is insufficient",!VideoCompat.supportsEis("0"));
        caps("0",true,false,false,"com.transsion.antivideoMode");
        check("OIS and a vendor key do not imply EIS support",!VideoCompat.supportsEis("0"));
        caps("0",true,true,false,"com.transsion.antivideoMode");
        caps("1",false,false,false);
        check("rear capability does not enable front EIS",!VideoCompat.supportsEis("1"));
        check("front EIS feature default uses front capabilities",Boolean.FALSE.equals(ConfigCompat.override("com.oplus.feature.front.eis.support")));
        check("rear capability survives front query",VideoCompat.supportsEis("0"));
        host(false,true,true);
        check("1080p30 EIS on",VideoCompat.electronicStabilization("0",true,30,false));
        check("unverified host keeps its 60 FPS restriction",!VideoCompat.electronicStabilization("0",true,60,false));
        check("unverified host keeps its 4K30 restriction",!VideoCompat.electronicStabilization("0",true,30,true));
        check("unverified host keeps its 4K60 restriction",!VideoCompat.electronicStabilization("0",true,60,true));
        check("EIS off remains off",!VideoCompat.electronicStabilization("0",false,30,false));
        check("EIS selection retains compatible 1080p30",!VideoUiCompat.requiresVideoReset("30","video_size_1080p"));
        check("EIS selection changes 1080p60 to 30",VideoUiCompat.requiresVideoReset("60","video_size_1080p"));
        check("EIS selection changes 4K30 to 1080p",VideoUiCompat.requiresVideoReset("30","video_size_4kuhd"));
        check("EIS selection changes 4K60 to 1080p30",VideoUiCompat.requiresVideoReset("60","video_size_4kuhd"));
        check("X6871 identifier accepted",VideoCompat.isX6871("Infinix-X6871"));
        check("unrelated device identifier rejected",!VideoCompat.isX6871("Infinix-X6833B"));
        caps("0",true,true,false,"com.transsion.antivideoMode","com.mediatek.streamingfeature.hfpsMode");
        host(true,true,true);
        check("X6871 exposes 60 FPS EIS",Boolean.TRUE.equals(ConfigCompat.override("com.oplus.feature.video.super.eis.all.fps.support")));
        check("X6871 exposes 4K EIS",Boolean.TRUE.equals(ConfigCompat.override("com.oplus.feature.video.super.eis.4k.support")));
        check("X6871 1080p60 EIS on",VideoCompat.electronicStabilization("0",true,60,false));
        check("X6871 4K30 EIS on",VideoCompat.electronicStabilization("0",true,30,true));
        check("X6871 4K60 EIS on",VideoCompat.electronicStabilization("0",true,60,true));
        check("X6871 60 FPS EIS off is respected",!VideoCompat.electronicStabilization("0",false,60,false));
        check("front does not inherit rear 60 FPS EIS",!VideoCompat.electronicStabilization("1",true,60,false));
        check("120 FPS EIS is not inferred",!VideoCompat.electronicStabilization("0",true,120,false));
        check("X6871 EIS retains 1080p60",!VideoUiCompat.requiresVideoReset("60","video_size_1080p"));
        check("X6871 EIS retains 4K60",!VideoUiCompat.requiresVideoReset("60","video_size_4kuhd"));
        check("unsupported 8K still requires reset",VideoUiCompat.requiresVideoReset("60","video_size_8k"));
        host(true,false,true);
        check("missing hfps capability disables 60 FPS EIS",!VideoCompat.supportsRear60Eis());
        host(true,true,false);
        check("missing UHD60 capability disables 4K EIS",!VideoCompat.supportsRear4kEis());
        caps("0",true,true,false,"com.transsion.antivideoMode");host(true,true,true);
        check("missing hfps request key disables 60 FPS EIS",!VideoCompat.supportsRear60Eis());
        Replacement outgoing=new Replacement();
        CameraSessionCompat.closeForReplacement(outgoing);
        check("outgoing session skips deferred unconfigure",outgoing.replacements==1&&outgoing.closes==0);
        Legacy legacy=new Legacy();
        CameraSessionCompat.closeForReplacement(legacy);
        check("unknown session retains public close",legacy.closes==1);
        boolean thrown=false;
        try{CameraSessionCompat.closeForReplacement(new Failure());}
        catch(SecurityException expected){thrown=true;}
        check("camera errors are not swallowed",thrown);
        System.out.println("Synthetic video policy cases passed: "+passed);
    }
}
