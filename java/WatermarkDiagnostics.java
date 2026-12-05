package oplusfix;

import java.io.*;
import java.util.Properties;
import static oplusfix.FeatureCompat.*;

/** Root-command tests use real preferences and retain a restart-safe restore point. */
public final class WatermarkDiagnostics {
    private static final String[] KEYS={"pref_watermark_function_key","pref_hasselblad_watermark_function_key",
            "pref_watermark_capture_switch_key","pref_watermark_apply_scope_key","pref_watermark_border_color_key",
            "pref_watermark_color_extraction_function_key"};

    private static String fallback(String key) {
        return key.endsWith("scope_key")?"Photo":key.endsWith("color_key")?"white":"off";
    }

    public static Object run(String action,ClassLoader loader) throws Throwable {
        Object manager=invoke(Class.forName("com.oplus.camera.data.DataManager",false,loader),"getInstance");
        Class<?> factory=Class.forName("jb.a",false,loader);
        File restore=new File((File)invoke(PortRuntime.context,"getFilesDir"),"oplusfix-watermark-restore.properties");
        if(action.equals("watermark-restore")) {
            if(restore.isFile()) {
                Properties saved=new Properties();
                try(InputStream in=new FileInputStream(restore)){saved.load(in);}
                for(String key:KEYS)if(saved.containsKey(key))invoke(manager,"g",invoke(factory,"b",key),saved.getProperty(key));
                if(!restore.delete())throw new IOException("Unable to remove watermark restore point");
            }
        } else if(!action.equals("watermark-state")) {
            Properties saved=new Properties();
            if(restore.isFile())try(InputStream in=new FileInputStream(restore)){saved.load(in);}
            for(String key:KEYS)if(!saved.containsKey(key))
                saved.setProperty(key,String.valueOf(invoke(manager,"b",invoke(factory,"b",key),fallback(key))));
            try(OutputStream out=new FileOutputStream(restore)){saved.store(out,"Watermark test restore point");}
            if(action.equals("watermark-palette-on") || action.equals("watermark-palette-off")) {
                invoke(manager,"g",invoke(factory,"b",KEYS[5]),action.endsWith("-on")?"on":"off");
            } else {
                boolean general=action.equals("watermark-general");
                boolean border=action.equals("watermark-border") || action.equals("watermark-border-dark") || action.equals("watermark-border-light");
                String[] values={general?"on":"off",border?"on":"off",general?"on":"off","Photo"};
                for(int i=0;i<values.length;i++)invoke(manager,"g",invoke(factory,"b",KEYS[i]),values[i]);
                if(action.equals("watermark-border-dark") || action.equals("watermark-border-light"))
                    invoke(manager,"g",invoke(factory,"b",KEYS[4]),action.endsWith("dark")?"black":"white");
            }
        }
        StringBuilder state=new StringBuilder();
        for(String key:KEYS)state.append(key).append('=').append(invoke(manager,"b",invoke(factory,"b",key),fallback(key))).append(' ');
        Object detailsKey=Class.forName("w9.d",false,loader).getField("h2").get(null);
        Object defaultDetails=Class.forName("com.oplus.camera.data.DataKey$StringSet",false,loader).getConstructor().newInstance();
        invoke(defaultDetails,"add","Phone");
        state.append("details=").append(invoke(manager,"b",detailsKey,defaultDetails));
        log("Watermark preferences: "+state);
        return state.toString();
    }
}
