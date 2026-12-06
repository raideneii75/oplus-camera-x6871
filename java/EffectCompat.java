package oplusfix;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import static oplusfix.FeatureCompat.*;

/** Preserve normal preview if an optional donor effect cannot load its engine. */
public final class EffectCompat {
    private static final Map<Object,String> unavailable=Collections.synchronizedMap(new WeakHashMap<Object,String>());
    private static final AtomicBoolean noticeShown=new AtomicBoolean();

    public static Object process(Object chain,ClassLoader loader) throws Throwable {
        Object preview=invoke(chain,"getThisObject");
        String effect=signature(preview);
        if(effect.equals(unavailable.get(preview)))return false;
        try {return invoke(chain,"proceed");}
        catch(Throwable error) {
            if(!apsDisabled(loader)||!missingAps(error))throw error;
            unavailable.put(preview,effect);
            log("Unavailable host effect: "+effect+"; OnePlus APS engine could not load; original preview retained");
            notifyUnavailable();
            // TexturePreview.process(false) is the donor's existing no-effect
            // contract. Do not claim a processed texture or change the image.
            return false;
        }
    }

    private static String signature(Object preview) throws Throwable {
        StringBuilder key=new StringBuilder();
        for(String name:new String[]{"u","v","w","x","z","B","y"})
            key.append(name).append('=').append(field(preview,name)).append(';');
        return key.toString();
    }

    private static boolean missingAps(Throwable error) {
        for(int depth=0;error!=null&&depth<8;depth++,error=error.getCause()) {
            String message=String.valueOf(error.getMessage());
            if(error instanceof UnsatisfiedLinkError&&message.contains("APSClient"))return true;
            if(error instanceof NoClassDefFoundError&&message.contains("APSClient"))return true;
        }
        return false;
    }

    private static void notifyUnavailable() {
        if(!noticeShown.compareAndSet(false,true))return;
        try {
            Class<?> looper=Class.forName("android.os.Looper");
            Object main=invoke(looper,"getMainLooper");
            Object handler=Class.forName("android.os.Handler").getConstructor(looper).newInstance(main);
            invoke(handler,"post",(Runnable)()->{
                try {
                    Object toast=invoke(Class.forName("android.widget.Toast"),"makeText",PortRuntime.context,
                        "This effect needs the OnePlus APS engine and is unavailable on this device.",0);
                    invoke(toast,"show");
                } catch(Throwable error) {error("Effect availability notice failed",error);}
            });
        } catch(Throwable error) {error("Effect availability notice failed",error);}
    }
}
