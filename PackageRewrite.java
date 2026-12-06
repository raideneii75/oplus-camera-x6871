import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Annotation;
import com.android.tools.smali.dexlib2.iface.instruction.formats.*;
import com.android.tools.smali.dexlib2.iface.reference.StringReference;
import com.android.tools.smali.dexlib2.iface.value.*;
import com.android.tools.smali.dexlib2.immutable.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference;
import com.android.tools.smali.dexlib2.immutable.value.ImmutableStringEncodedValue;
import com.android.tools.smali.dexlib2.rewriter.*;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import java.nio.file.*;
import java.util.*;

/** Rewrite application identity strings, preserving Java types and feature keys. */
public final class PackageRewrite {
    static final String[] OLD = {"com.oplus.camera1", "com.oplus.camera"};
    final Map<String,String> aliases = new LinkedHashMap<>();
    final String target;

    PackageRewrite(Path mapping, String target) throws Exception {
        this.target = target;
        for (String line : Files.readAllLines(mapping)) {
            String[] pair = line.split("\t", -1);
            if (pair.length != 2) throw new IllegalArgumentException("Invalid package alias");
            aliases.put(pair[0], pair[1]);
        }
    }

    String rewrite(String value) {
        String direct = aliases.get(value);
        if (direct != null) return direct;
        for (String old : OLD) {
            if (value.equals(old)) return target;
            if (value.startsWith(old + ".action.")) return target + value.substring(old.length());
            if (value.equals(old + "_preferences")) return target + "_preferences";
            for (String prefix : new String[]{"/data/user/0/", "/data/data/", "/Android/data/"}) {
                value = value.replace(prefix + old + "/", prefix + target + "/");
            }
        }
        if (value.startsWith("content://")) {
            int end = value.indexOf('/', 10);
            String authority = end == -1 ? value.substring(10) : value.substring(10, end);
            String replacement = aliases.get(authority);
            if (replacement != null) return "content://" + replacement + (end == -1 ? "" : value.substring(end));
        }
        return value;
    }

    static boolean changedValue(EncodedValue value, Map<String,String> changes) {
        if (value instanceof StringEncodedValue string) return changes.containsKey(string.getValue());
        if (value instanceof ArrayEncodedValue array)
            for (var item : array.getValue()) if (changedValue(item, changes)) return true;
        if (value instanceof AnnotationEncodedValue annotation)
            for (var item : annotation.getElements()) if (changedValue(item.getValue(), changes)) return true;
        return false;
    }

    static boolean changedAnnotations(Iterable<? extends Annotation> annotations, Map<String,String> changes) {
        for (var annotation : annotations)
            for (var item : annotation.getElements()) if (changedValue(item.getValue(), changes)) return true;
        return false;
    }

    static boolean changedClass(ClassDef cls, Map<String,String> changes) {
        if (changedAnnotations(cls.getAnnotations(), changes)) return true;
        for (var field : cls.getFields())
            if (changedValue(field.getInitialValue(), changes) || changedAnnotations(field.getAnnotations(), changes)) return true;
        for (var method : cls.getMethods()) {
            if (changedAnnotations(method.getAnnotations(), changes)) return true;
            for (var parameter : method.getParameters())
                if (changedAnnotations(parameter.getAnnotations(), changes)) return true;
            var code = method.getImplementation();
            if (code == null) continue;
            for (var instruction : code.getInstructions())
                if (instruction instanceof ReferenceInstruction ref && ref.getReference() instanceof StringReference string
                        && changes.containsKey(string.getString())) return true;
        }
        return false;
    }

    public static void main(String[] args) throws Exception {
        PackageRewrite identity = new PackageRewrite(Paths.get(args[2]), args[3]);
        Path input = Paths.get(args[0]), output = Paths.get(args[1]);
        Files.createDirectories(output);
        try (var paths = Files.list(input)) {
            for (Path path : paths.filter(p -> p.toString().endsWith(".dex")).sorted().toList()) {
                byte[] bytes = Files.readAllBytes(path);
                var dex = new DexBackedDexFile(Opcodes.forApi(34), bytes, 0);
                Map<String,String> changes = new LinkedHashMap<>();
                for (var string : dex.getStringReferences()) {
                    String before = string.getString(), after = identity.rewrite(before);
                    if (!before.equals(after)) changes.put(before, after);
                }
                Path destination = output.resolve(path.getFileName());
                if (changes.isEmpty()) {
                    Files.write(destination, bytes);
                    continue;
                }
                var rewriter = new DexRewriter(new RewriterModule() {
                    @Override public Rewriter<Instruction> getInstructionRewriter(Rewriters rewriters) {
                        return new InstructionRewriter(rewriters) {
                            @Override public Instruction rewrite(Instruction instruction) {
                                if (instruction instanceof ReferenceInstruction ref && ref.getReference() instanceof StringReference string) {
                                    String replacement = changes.get(string.getString());
                                    if (replacement != null) {
                                        var value = new ImmutableStringReference(replacement);
                                        if (instruction instanceof Instruction21c item)
                                            return new ImmutableInstruction21c(instruction.getOpcode(), item.getRegisterA(), value);
                                        if (instruction instanceof Instruction31c item)
                                            return new ImmutableInstruction31c(instruction.getOpcode(), item.getRegisterA(), value);
                                        throw new IllegalStateException("Unexpected string instruction");
                                    }
                                }
                                return super.rewrite(instruction);
                            }
                        };
                    }
                    @Override public Rewriter<EncodedValue> getEncodedValueRewriter(Rewriters rewriters) {
                        return new EncodedValueRewriter(rewriters) {
                            @Override public EncodedValue rewrite(EncodedValue value) {
                                if (value instanceof StringEncodedValue string && changes.containsKey(string.getValue()))
                                    return new ImmutableStringEncodedValue(changes.get(string.getValue()));
                                return super.rewrite(value);
                            }
                        };
                    }
                });
                var pool = new DexPool(Opcodes.forApi(34));
                for (var cls : dex.getClasses())
                    pool.internClass(changedClass(cls, changes) ? rewriter.getClassDefRewriter().rewrite(cls) : cls);
                var store = new FileDataStore(destination.toFile());
                try { pool.writeTo(store); } finally { store.close(); }
                System.out.println(path.getFileName() + ": " + changes.size() + " application identity strings rewritten");
            }
        }
    }
}
