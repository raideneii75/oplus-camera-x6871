import com.android.tools.smali.baksmali.BaksmaliOptions;
import com.android.tools.smali.baksmali.Adaptors.ClassDefinition;
import com.android.tools.smali.baksmali.formatter.BaksmaliWriter;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import java.io.StringWriter;
import java.nio.file.*;
import java.util.*;

/** Compare all DEX classes, permitting only explicit video compatibility changes. */
public final class VideoDexAudit {
    static Map<String,ClassDef> classes(Path path)throws Exception {
        Map<String,ClassDef> result=new TreeMap<>();
        var dex=new DexBackedDexFile(Opcodes.forApi(34),Files.readAllBytes(path),0);
        for(ClassDef item:dex.getClasses())if(result.put(item.getType(),item)!=null)throw new AssertionError("Duplicate class");
        return result;
    }
    static String render(ClassDef type)throws Exception {
        BaksmaliOptions options=new BaksmaliOptions();options.debugInfo=false;
        StringWriter out=new StringWriter();
        new ClassDefinition(options,type).writeTo(new BaksmaliWriter(out));
        // DexPool omits trailing encoded zero/false static initializers. ART
        // supplies the same defaults when they are absent; compare those two
        // encodings equally without ignoring any instructions or other values.
        return out.toString()
                .replaceAll("(?m)^(\\.field [^\\n]*\\bstatic\\b[^\\n]*:J) = 0x0L$", "$1")
                .replaceAll("(?m)^(\\.field [^\\n]*\\bstatic\\b[^\\n]*:Z) = false$", "$1");
    }
    public static void main(String[] args)throws Exception {
        Map<String,ClassDef> before=classes(Paths.get(args[0])),after=classes(Paths.get(args[1]));
        Set<String> allowed=new HashSet<>(Arrays.asList(args[2].split(",")));
        int same=0,changed=0,added=0;
        if(!after.keySet().containsAll(before.keySet()))throw new AssertionError("Class removed");
        for(String name:after.keySet()) {
            String b=render(after.get(name));
            if(!before.containsKey(name)) {
                if(!permitted(allowed,name))throw new AssertionError("Unexpected new class: "+name);
                added++;continue;
            }
            String a=render(before.get(name));
            if(a.equals(b)){same++;continue;}
            if(!permitted(allowed,name))throw new AssertionError("Unexpected changed class: "+name);
            if(name.equals("Lcom/oplus/ocs/camera/producer/device/Camera2Impl;")) {
                String marker="(?ms)^\\.method public closeOldSession\\(\\)V\\n.*?^\\.end method";
                if(!a.replaceAll(marker,"CLOSE").equals(b.replaceAll(marker,"CLOSE")))throw new AssertionError("Unrelated SDK methods changed");
            }
            changed++;
        }
        if(changed+added==0)throw new AssertionError("No patch");
        System.out.println("DEX audit passed: unchanged="+same+" changed="+changed+" added="+added);
    }
    static boolean permitted(Set<String> allowed,String name) {
        if(allowed.contains(name))return true;
        for(String item:allowed)if(item.endsWith("*")&&name.startsWith(item.substring(0,item.length()-1)))return true;
        return false;
    }
}
