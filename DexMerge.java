import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import java.nio.file.*;
import java.util.*;

public class DexMerge {
    public static List<ClassDef> classes(String name) throws Exception {
        DexBackedDexFile dex = new DexBackedDexFile(Opcodes.forApi(35),Files.readAllBytes(Paths.get(name)),0);
        Iterable<?> values=dex.getClasses();
        List<ClassDef> result=new ArrayList<>();
        for(Object value:values)result.add((ClassDef)value);
        return result;
    }
    public static void main(String[] args) throws Exception {
        Map<String,ClassDef> replacements=new LinkedHashMap<>();
        for(ClassDef cls:classes(args[1]))replacements.put(cls.getType(),cls);
        DexPool pool=new DexPool(Opcodes.forApi(34));
        int count=0;
        for(ClassDef cls:classes(args[0])) {
            ClassDef replacement=replacements.remove(cls.getType());
            pool.internClass(replacement==null?cls:replacement);
            if(replacement!=null)count++;
        }
        for(ClassDef cls:replacements.values())pool.internClass(cls);
        pool.writeTo(new FileDataStore(new java.io.File(args[2])));
        System.out.println(Paths.get(args[2]).getFileName()+": "+count+" replaced, "+replacements.size()+" added");
    }
}
