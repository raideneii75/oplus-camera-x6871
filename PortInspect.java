import com.android.tools.smali.baksmali.BaksmaliOptions;
import com.android.tools.smali.baksmali.Adaptors.ClassDefinition;
import com.android.tools.smali.baksmali.formatter.BaksmaliWriter;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
public class PortInspect {
    static int number(Path path) {
        String n=path.getFileName().toString().replace("classes","").replace(".dex","");
        return n.isEmpty()?1:Integer.parseInt(n);
    }
    public static void main(String[] args)throws Exception {
        Path root=Paths.get(args[0]);
        Pattern needle=Pattern.compile(args[1]);
        List<Path> paths=new ArrayList<>();
        try(var files=Files.list(root)){files.filter(p->p.toString().endsWith(".dex")).forEach(paths::add);}
        paths.sort(Comparator.comparingInt(PortInspect::number));
        Set<String> seen=new HashSet<>();
        for(Path path:paths){
            DexBackedDexFile dex=new DexBackedDexFile(Opcodes.forApi(34),Files.readAllBytes(path),0);
            for(ClassDef cls:dex.getClasses()){
                if(!seen.add(cls.getType()) || !needle.matcher(cls.getType()).find())continue;
                BaksmaliOptions options=new BaksmaliOptions();options.debugInfo=false;
                StringWriter output=new StringWriter();
                new ClassDefinition(options,cls).writeTo(new BaksmaliWriter(output));
                Path dest=Paths.get(args[2],cls.getType().substring(1,cls.getType().length()-1)+".smali");
                Files.createDirectories(dest.getParent());Files.writeString(dest,output.toString());
                System.out.println(path.getFileName()+" "+cls.getType()+" "+dest);
            }
        }
    }
}
