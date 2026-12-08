package oplusfix;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import static oplusfix.FeatureCompat.*;

/** Admit an SDR recorder codec before its persistent surface is configured. */
public final class VideoEncoderCompat {
    private static final Map<String,String> encoders=new ConcurrentHashMap<>();
    private static final Set<String> logged=Collections.synchronizedSet(new HashSet<String>());
    private static final Map<Object,Set<String>> failedEncoders=new WeakHashMap<>();
    private static final ThreadLocal<Attempt> surfaceAttempt=new ThreadLocal<>();
    interface Probe { String find(String mime,int width,int height,int fps)throws Throwable; }

    private static final class Request {
        final int width,height,fps;
        final String camera,key;
        Request(String camera,int width,int height,int fps) {
            this.camera=camera;
            this.width=width;this.height=height;this.fps=fps;
            key=camera+":"+width+"x"+height+"@"+fps;
        }
    }
    private static final class Attempt {
        final Object mode;
        String encoder;
        Request request;
        Attempt(Object mode){this.mode=mode;}
    }

    /** Scope failure recovery to the donor's temporary surface preparation. */
    public static Object surface(Object chain)throws Throwable {
        Attempt previous=surfaceAttempt.get();
        try {
            try {surfaceAttempt.set(new Attempt(field(invoke(chain,"getThisObject"),"Y")));}
            catch(Throwable error){surfaceAttempt.remove();error("Recorder surface context unavailable",error);}
            return invoke(chain,"proceed");
        } finally {
            if(previous==null)surfaceAttempt.remove();else surfaceAttempt.set(previous);
        }
    }

    public static Object prepare(Object chain)throws Throwable {
        return prepare(chain,VideoEncoderCompat::findEncoder);
    }
    static Object prepare(Object chain,Probe probe)throws Throwable {
        try {return invoke(chain,"proceed");}
        catch(IOException failure) {
            Attempt attempt=surfaceAttempt.get();
            try {
                // Preserve the original exception and let RecordProcessor release
                // this recorder and retry with a fresh codec/size configuration.
                if(attempt!=null&&supportedEncoder(attempt.encoder)&&attempt.request!=null
                        &&failure.getMessage()!=null&&failure.getMessage().startsWith("prepare failed")
                        &&((Number)field(invoke(chain,"getThisObject"),"v")).intValue()==1) {
                    Request request=attempt.request;
                    boolean recovery=available(attempt.mode,other(attempt.encoder),request,probe);
                    if(!recovery&&request.width==3840&&request.height==2160&&ordinaryVideo(attempt.mode)) {
                        Request lower=new Request(request.camera,1920,1080,request.fps);
                        recovery=available(attempt.mode,"H264",lower,probe)
                                ||available(attempt.mode,"H265",lower,probe);
                    }
                    if(recovery) {
                        synchronized(failedEncoders) {
                            Set<String> failures=failedEncoders.get(attempt.mode);
                            if(failures==null){failures=new HashSet<>();failedEncoders.put(attempt.mode,failures);}
                            if(failures.add(attempt.encoder+":"+request.key))log("Host "+attempt.encoder
                                    +" surface prepare failed at "+request.key
                                    +"; next donor retry will renegotiate codec/size");
                        }
                    }
                }
            } catch(Throwable error){error("Recorder failure fallback unavailable",error);}
            throw failure;
        }
    }

    private static String remember(Object mode,String encoder,Request request) {
        Attempt attempt=surfaceAttempt.get();
        if(attempt!=null&&attempt.mode==mode){attempt.encoder=encoder;attempt.request=request;}
        return encoder;
    }
    private static boolean failed(Object mode,String encoder,Request request) {
        synchronized(failedEncoders) {
            Set<String> failures=failedEncoders.get(mode);
            return failures!=null&&failures.contains(encoder+":"+request.key);
        }
    }
    private static boolean supportedEncoder(String encoder) {
        return "H265".equals(encoder)||"H264".equals(encoder);
    }
    private static String other(String encoder){return "H265".equals(encoder)?"H264":"H265";}
    private static String mime(String encoder){return "H265".equals(encoder)?"video/hevc":"video/avc";}
    private static boolean ordinaryVideo(Object mode)throws Throwable {
        return "commonVideo".equals(field(mode,"J0"));
    }
    private static boolean available(Object mode,String encoder,Request request,Probe probe)throws Throwable {
        return !failed(mode,encoder,request)
                &&probe.find(mime(encoder),request.width,request.height,request.fps)!=null;
    }

    /** Use the same virtual FPS getter as the recorder, including commonVideo's override. */
    private static int recorderFps(Object mode)throws Throwable {
        return ((Number)invoke(mode,"b4")).intValue();
    }

    public static Boolean supports4k(){return supports4k(VideoEncoderCompat::findEncoder);}
    static Boolean supports4k(Probe probe) {
        try{return probe.find("video/hevc",3840,2160,30)!=null
                ||probe.find("video/avc",3840,2160,30)!=null;}
        catch(Throwable error){error("Host 4K codec capabilities unavailable",error);return null;}
    }

    /** Sanitize a saved 4K choice before either the recorder or SDK consumes it. */
    public static String size(Object mode,String requested) {
        String admitted=size(mode,requested,VideoEncoderCompat::findEncoder);
        if(!Objects.equals(requested,admitted))try {
            Class<?> manager=Class.forName("com.oplus.camera.data.DataManager",false,mode.getClass().getClassLoader());
            Object data=invoke(manager,"getInstance");
            // Update the donor's actual camera/mode-scoped size key without
            // notifying observers in the middle of building a capture session.
            invoke(data,"h",invoke(mode,"Q1"),admitted,false);
        }catch(Throwable error){error("Host video size preference update failed",error);}
        return admitted;
    }
    static String size(Object mode,String requested,Probe probe) {
        if(!"video_size_4kuhd".equals(requested)||mode==null)return requested;
        try {
            if(!ordinaryVideo(mode)||Boolean.TRUE.equals(invoke(mode,"we")))return requested;
            int fps=recorderFps(mode);
            if(fps!=30&&fps!=60)return requested;
            String camera=String.valueOf(invoke(mode,"getCameraId"));
            Request original=new Request(camera,3840,2160,fps);
            if(available(mode,"H265",original,probe)||available(mode,"H264",original,probe))return requested;
            Request lower=new Request(camera,1920,1080,fps);
            if(!available(mode,"H265",lower,probe)&&!available(mode,"H264",lower,probe))return requested;
            if(logged.add("size:"+original.key))log("Host video size fallback: "+original.key
                    +" -> 1920x1080@"+fps+"; no usable 4K SDR encoder");
            return "video_size_1080p";
        }catch(Throwable error){error("Host video size admission failed",error);return requested;}
    }

    private static String findEncoder(String mime,int width,int height,int fps)throws Throwable {
        String key=mime+":"+width+"x"+height+"@"+fps;
        String known=encoders.get(key);
        if(known!=null)return known.isEmpty()?null:known;
        Class<?> formats=Class.forName("android.media.MediaFormat");
        Object format=invoke(formats,"createVideoFormat",mime,width,height);
        int surface=Class.forName("android.media.MediaCodecInfo$CodecCapabilities")
                .getField("COLOR_FormatSurface").getInt(null);
        invoke(format,"setInteger","color-format",surface);
        invoke(format,"setInteger","frame-rate",fps);
        Class<?> lists=Class.forName("android.media.MediaCodecList");
        Object list=lists.getConstructor(int.class).newInstance(lists.getField("REGULAR_CODECS").getInt(null));
        String encoder=(String)invoke(list,"findEncoderForFormat",format);
        encoders.put(key,encoder==null?"":encoder);
        if(logged.add(key))log("Host recorder encoder: format="+key+" encoder="+encoder);
        return encoder;
    }

    public static String select(Object mode,String requested) {
        return select(mode,requested,VideoEncoderCompat::findEncoder);
    }

    static String select(Object mode,String requested,Probe probe) {
        if(!supportedEncoder(requested)||mode==null)return remember(mode,requested,null);
        try {
            // The donor uses a separate 10-bit/HDR encoder and profile path.
            if(Boolean.TRUE.equals(invoke(mode,"we")))return remember(mode,requested,null);
            int fps=recorderFps(mode);
            if(fps!=30&&fps!=60)return remember(mode,requested,null);
            String size=String.valueOf(invoke(mode,"X6"));
            int width,height;
            switch(size) {
                case "video_size_480p": width=720;height=480;break;
                case "video_size_720p": width=1280;height=720;break;
                case "video_size_1080p": width=1920;height=1080;break;
                case "video_size_2k": width=2560;height=1440;break;
                case "video_size_4kuhd": width=3840;height=2160;break;
                case "video_size_8k": width=7680;height=4320;break;
                default:return remember(mode,requested,null);
            }
            Request request=new Request(String.valueOf(invoke(mode,"getCameraId")),width,height,fps);
            boolean prepareFailed=failed(mode,requested,request);
            if(available(mode,requested,request,probe))
                return remember(mode,requested,request);
            String fallback=other(requested);
            if(!available(mode,fallback,request,probe))return remember(mode,requested,request);
            String key="fallback:"+requested+":"+request.key+":"+prepareFailed;
            if(logged.add(key))log("Host SDR recorder fallback: "+requested+" -> "+fallback+" at "+width+"x"+height
                    +"@"+fps+"; "+(prepareFailed?"surface prepare failed":"requested encoder unavailable"));
            return remember(mode,fallback,request);
        }catch(Throwable error){error("Host recorder codec admission failed",error);return remember(mode,requested,null);}
    }
}
