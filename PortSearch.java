import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

/** Find DEX references without decoding an entire APK. */
public class PortSearch {
    public static void main(String[] args) throws Exception {
        Pattern pattern=Pattern.compile(args[1]);
        Set<String> seen=new HashSet<>();
        List<Path> paths=new ArrayList<>();
        try(var stream=Files.list(Paths.get(args[0]))) {
            stream.filter(p->p.toString().endsWith(".dex")).forEach(paths::add);
        }
        paths.sort(Comparator.comparingInt(PortInspect::number));
        for(Path path:paths) {
            var dex=new DexBackedDexFile(Opcodes.forApi(34),Files.readAllBytes(path),0);
            for(ClassDef cls:dex.getClasses()) {
                if(!seen.add(cls.getType()))continue;
                for(Method method:cls.getMethods()) {
                    if(method.getImplementation()==null)continue;
                    Set<String> matches=new LinkedHashSet<>();
                    for(var instruction:method.getImplementation().getInstructions()) {
                        if(!(instruction instanceof ReferenceInstruction))continue;
                        String reference=((ReferenceInstruction)instruction).getReference().toString();
                        if(pattern.matcher(reference).find())matches.add(reference);
                    }
                    for(String match:matches) System.out.println(path.getFileName()+" "+cls.getType()+"->"+method.getName()+method.getParameterTypes()+method.getReturnType()+" : "+match);
                }
            }
        }
    }
}
