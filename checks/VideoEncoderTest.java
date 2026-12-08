package oplusfix;

import java.io.IOException;

/** Exercise codec admission and the donor's prepare-failure/retry lifecycle. */
public final class VideoEncoderTest {
    private static int assertions;
    interface Action { Object run() throws Throwable; }
    public static final class Mode {
        boolean hdr;
        int fps=30,configuredFps=0;
        String size="video_size_1080p",camera="0";
        public String J0="commonVideo";
        public boolean we(){return hdr;}
        public int Cj(){return configuredFps;}
        public int b4(){return fps;}
        public String X6(){return size;}
        public String getCameraId(){return camera;}
    }
    public static final class Processor {
        public final Object Y;
        Processor(Object mode){Y=mode;}
    }
    public static final class Recorder { public int v=1; }
    public static final class Chain {
        final Object receiver;
        final Action action;
        int calls;
        Chain(Object receiver,Action action){this.receiver=receiver;this.action=action;}
        public Object getThisObject(){return receiver;}
        public Object proceed()throws Throwable{calls++;return action.run();}
    }
    private static final class Probe implements VideoEncoderCompat.Probe {
        boolean hevc=true,avc=true;
        int calls,width,height,fps;
        int hevcMaxWidth=Integer.MAX_VALUE,avcMaxWidth=Integer.MAX_VALUE;
        Throwable failure;
        public String find(String mime,int width,int height,int fps)throws Throwable {
            calls++;this.width=width;this.height=height;this.fps=fps;
            if(failure!=null)throw failure;
            boolean available=mime.equals("video/hevc")?hevc&&width<=hevcMaxWidth:avc&&width<=avcMaxWidth;
            return available?"test.encoder."+mime:null;
        }
    }
    private static void check(boolean value,String message) {
        assertions++;
        if(!value)throw new AssertionError(message);
    }
    private static void expect(Throwable expected,Action action)throws Throwable {
        try {action.run();throw new AssertionError("Original failure was hidden");}
        catch(Throwable actual){check(actual==expected,"Original exception identity was lost: "+actual);}
    }
    private static Object surface(Mode mode,Action action)throws Throwable {
        return VideoEncoderCompat.surface(new Chain(new Processor(mode),action));
    }
    private static String select(Mode mode,Probe probe) {
        return VideoEncoderCompat.select(mode,"H265",probe);
    }
    private static void failure(Mode mode,Probe probe,Throwable failure,int type)throws Throwable {
        Recorder recorder=new Recorder();recorder.v=type;
        Chain prepare=new Chain(recorder,()->{throw failure;});
        expect(failure,()->surface(mode,()->{
            select(mode,probe);
            return VideoEncoderCompat.prepare(prepare,probe);
        }));
        check(prepare.calls==1,"Failed prepare was executed more than once");
    }
    public static void main(String[] args)throws Throwable {
        Mode mode=new Mode();Probe probe=new Probe();
        check(select(mode,probe).equals("H265"),"Available HEVC must remain selected");
        probe.hevc=false;
        check(select(mode,probe).equals("H264"),"Missing HEVC must fall back to available AVC");
        probe.avc=false;
        check(select(mode,probe).equals("H265"),"Do not choose unavailable AVC");
        String[] sizes={"480p","720p","1080p","2k","4kuhd","8k"};
        int[][] dimensions={{720,480},{1280,720},{1920,1080},{2560,1440},{3840,2160},{7680,4320}};
        probe.avc=true;
        for(int i=0;i<sizes.length;i++)for(int fps:new int[]{30,60}) {
            mode.size="video_size_"+sizes[i];mode.fps=fps;
            check(select(mode,probe).equals("H264"),"Known SDR size/fps fallback failed");
            check(probe.width==dimensions[i][0]&&probe.height==dimensions[i][1]&&probe.fps==fps,
                    "Codec was probed with the wrong dimensions/fps");
        }
        for(String encoder:new String[]{"H264","other",null}) {
            int calls=probe.calls;
            check(VideoEncoderCompat.select(null,encoder,probe)==encoder,"Unrelated encoder changed");
            check(probe.calls==calls,"Unrelated encoder triggered a probe");
        }
        mode=new Mode();mode.hdr=true;
        int calls=probe.calls;
        check(select(mode,probe).equals("H265")&&probe.calls==calls,"HDR path was changed");
        mode.hdr=false;mode.fps=120;
        check(select(mode,probe).equals("H265")&&probe.calls==calls,"Unsupported fps was changed");
        mode.fps=30;mode.size="unknown";
        check(select(mode,probe).equals("H265")&&probe.calls==calls,"Unknown size was changed");
        probe.failure=new IllegalStateException("probe unavailable");
        check(select(new Mode(),probe).equals("H265"),"Probe error changed encoder");

        Mode failed=new Mode();Probe available=new Probe();
        IOException prepareFailure=new IOException("prepare failed.");
        failure(failed,available,prepareFailure,1);
        check(select(failed,available).equals("H264"),"Advertised but failing HEVC was retried unchanged");
        failed.camera="1";
        check(select(failed,available).equals("H265"),"Failure leaked to another camera");
        failed.camera="0";failed.fps=60;
        check(select(failed,available).equals("H265"),"Failure leaked to another fps");
        failed.fps=30;failed.size="video_size_720p";
        check(select(failed,available).equals("H265"),"Failure leaked to another size");
        check(select(new Mode(),available).equals("H265"),"Failure leaked to another mode instance");

        for(Throwable unrelated:new Throwable[]{new IOException("No space left"),
                new IOException(),new SecurityException("permission denied"),
                new IllegalStateException("invalid state")}) {
            Mode untouched=new Mode();failure(untouched,available,unrelated,1);
            check(select(untouched,available).equals("H265"),"Unrelated error disabled HEVC");
        }
        Mode hdr=new Mode();hdr.hdr=true;failure(hdr,available,prepareFailure,1);hdr.hdr=false;
        check(select(hdr,available).equals("H265"),"HDR failure disabled SDR HEVC");
        Mode alternate=new Mode();failure(alternate,available,prepareFailure,2);
        check(select(alternate,available).equals("H265"),"Non-MediaRecorder failure disabled HEVC");
        Probe noAvc=new Probe();noAvc.avc=false;Mode noFallback=new Mode();
        failure(noFallback,noAvc,prepareFailure,1);noAvc.avc=true;
        check(select(noFallback,noAvc).equals("H265"),"Failure cached without an available fallback");
        Probe brokenProbe=new Probe();Mode probeError=new Mode();
        expect(prepareFailure,()->surface(probeError,()->{
            select(probeError,available);brokenProbe.failure=new IOException("probe failed");
            return VideoEncoderCompat.prepare(new Chain(new Recorder(),()->{throw prepareFailure;}),brokenProbe);
        }));
        check(select(probeError,available).equals("H265"),"Fallback probe error cached a failure");

        Mode success=new Mode();Object result=new Object();
        Chain successful=new Chain(new Recorder(),()->result);
        check(surface(success,()->{select(success,available);return VideoEncoderCompat.prepare(successful,available);})==result,
                "Successful prepare result was changed");
        check(successful.calls==1&&select(success,available).equals("H265"),"Successful HEVC was disabled");
        expect(prepareFailure,()->VideoEncoderCompat.prepare(new Chain(new Recorder(),()->{throw prepareFailure;}),available));
        check(select(success,available).equals("H265"),"Surface context leaked after success");

        Mode outer=new Mode(),inner=new Mode();
        expect(prepareFailure,()->surface(outer,()->{
            select(outer,available);
            surface(inner,()->{select(inner,available);return null;});
            return VideoEncoderCompat.prepare(new Chain(new Recorder(),()->{throw prepareFailure;}),available);
        }));
        check(select(outer,available).equals("H264"),"Nested context did not restore its parent");
        check(select(inner,available).equals("H265"),"Failure was attributed to a nested mode");

        Mode threaded=new Mode();Throwable[] threadError={null};
        surface(threaded,()->{
            select(threaded,available);
            Thread thread=new Thread(()->{
                try {expect(prepareFailure,()->VideoEncoderCompat.prepare(
                        new Chain(new Recorder(),()->{throw prepareFailure;}),available));}
                catch(Throwable error){threadError[0]=error;}
            });
            thread.start();thread.join();return null;
        });
        check(threadError[0]==null,"Thread isolation test failed");
        check(select(threaded,available).equals("H265"),"Surface context leaked across threads");

        // The real commonVideo b4() overrides q0.b4(), whereas Cj() can still
        // return its uninitialized default (0) while the persistent surface is built.
        Mode fourk=new Mode();fourk.size="video_size_4kuhd";
        Probe limitedHevc=new Probe();limitedHevc.hevcMaxWidth=2560;
        check(fourk.Cj()==0&&fourk.b4()==30,"Cold-start FPS fixture does not match the donor");
        check(select(fourk,limitedHevc).equals("H264"),"4K30 did not use supported AVC when Cj was zero");
        check(limitedHevc.width==3840&&limitedHevc.height==2160&&limitedHevc.fps==30,
                "4K admission did not use actual recorder dimensions/FPS");
        check(VideoEncoderCompat.size(fourk,fourk.size,limitedHevc).equals(fourk.size),
                "AVC-capable 4K was unnecessarily reduced");
        fourk.configuredFps=60;
        check(select(fourk,limitedHevc).equals("H264")&&limitedHevc.fps==30,
                "Stale configured FPS overrode the actual recorder FPS");
        fourk.fps=60;
        check(select(fourk,limitedHevc).equals("H264")&&limitedHevc.fps==60,"Actual 4K60 FPS was lost");

        Probe limitedBoth=new Probe();limitedBoth.hevcMaxWidth=limitedBoth.avcMaxWidth=2560;
        fourk.fps=30;
        check(Boolean.FALSE.equals(VideoEncoderCompat.supports4k(limitedBoth)),"Unsupported 4K was advertised");
        check(Boolean.TRUE.equals(VideoEncoderCompat.supports4k(limitedHevc)),"AVC-only 4K was hidden");
        Probe hevcOnly=new Probe();hevcOnly.avc=false;
        check(Boolean.TRUE.equals(VideoEncoderCompat.supports4k(hevcOnly)),"HEVC-only 4K was hidden");
        check(VideoEncoderCompat.select(fourk,"H264",hevcOnly).equals("H265"),"Missing AVC did not use available HEVC");
        check(VideoEncoderCompat.size(fourk,fourk.size,limitedBoth).equals("video_size_1080p"),
                "Saved unsupported 4K did not fall back to 1080p");
        check(limitedBoth.width==1920&&limitedBoth.height==1080&&limitedBoth.fps==30,
                "Lower-resolution fallback was not probed");
        fourk.fps=60;
        check(VideoEncoderCompat.size(fourk,fourk.size,limitedBoth).equals("video_size_1080p")&&limitedBoth.fps==60,
                "Size fallback silently changed FPS");
        fourk.fps=30;fourk.hdr=true;int before=limitedBoth.calls;
        check(VideoEncoderCompat.size(fourk,fourk.size,limitedBoth).equals(fourk.size)&&limitedBoth.calls==before,
                "HDR size was changed by the SDR fallback");
        fourk.hdr=false;fourk.J0="masterVideo";
        check(VideoEncoderCompat.size(fourk,fourk.size,limitedBoth).equals(fourk.size),"Professional mode size was changed");
        fourk.J0="commonVideo";fourk.fps=120;
        check(VideoEncoderCompat.size(fourk,fourk.size,limitedBoth).equals(fourk.size),"Unsupported FPS size was changed");
        fourk.fps=0;fourk.configuredFps=30;
        check(select(fourk,limitedBoth).equals("H265"),"Unknown recorder FPS was guessed from configuration");
        fourk.fps=30;
        for(String size:new String[]{"video_size_720p","video_size_1080p","video_size_8k",null}) {
            before=limitedBoth.calls;
            check(VideoEncoderCompat.size(fourk,size,limitedBoth)==size&&before==limitedBoth.calls,
                    "Unrelated size was changed or probed");
        }
        Probe unavailable=new Probe();unavailable.hevc=unavailable.avc=false;
        check(VideoEncoderCompat.size(fourk,fourk.size,unavailable).equals(fourk.size),
                "An unavailable 1080p fallback was selected");
        Probe sizeProbeError=new Probe();sizeProbeError.failure=new IOException("capabilities unavailable");
        check(VideoEncoderCompat.supports4k(sizeProbeError)==null,"Unknown codec capability became a false negative");
        check(VideoEncoderCompat.size(fourk,fourk.size,sizeProbeError).equals(fourk.size),"Probe error changed size");

        // A codec XML may advertise 4K even though the vendor rejects it during
        // prepare. Exhaust the two codecs once, then rebuild at a supported size.
        Mode advertised=new Mode();advertised.size="video_size_4kuhd";Probe advertisedProbe=new Probe();
        failure(advertised,advertisedProbe,prepareFailure,1);
        check(select(advertised,advertisedProbe).equals("H264"),"Rejected HEVC was reused at 4K");
        check(VideoEncoderCompat.size(advertised,advertised.size,advertisedProbe).equals(advertised.size),
                "4K was reduced before trying the other supported codec");
        failure(advertised,advertisedProbe,prepareFailure,1);
        check(VideoEncoderCompat.size(advertised,advertised.size,advertisedProbe).equals("video_size_1080p"),
                "Two rejected 4K codecs did not trigger a lower resolution");
        advertised.camera="1";
        check(VideoEncoderCompat.size(advertised,advertised.size,advertisedProbe).equals(advertised.size),
                "4K failures leaked to another camera");
        advertised.camera="0";advertised.fps=60;
        check(VideoEncoderCompat.size(advertised,advertised.size,advertisedProbe).equals(advertised.size),
                "4K failures leaked to another FPS");
        advertised.fps=30;advertised.size="video_size_1080p";
        check(select(advertised,advertisedProbe).equals("H265"),"4K rejection disabled supported 1080p HEVC");
        check(select(new Mode(),advertisedProbe).equals("H265"),"4K rejection leaked to another mode instance");

        Mode noOther4k=new Mode();noOther4k.size="video_size_4kuhd";
        Probe noOther4kProbe=new Probe();noOther4kProbe.avcMaxWidth=2560;
        failure(noOther4k,noOther4kProbe,prepareFailure,1);
        check(VideoEncoderCompat.size(noOther4k,noOther4k.size,noOther4kProbe).equals("video_size_1080p"),
                "Rejected HEVC with no 4K AVC remained stuck at 4K");
        System.out.println("PASS: "+assertions+" video encoder assertions");
    }
}
