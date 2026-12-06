import java.nio.file.*;
import java.util.*;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Field;
import com.android.tools.smali.dexlib2.iface.MethodImplementation;
import com.android.tools.smali.dexlib2.iface.value.*;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation;
import com.android.tools.smali.dexlib2.immutable.ImmutableTryBlock;
import com.android.tools.smali.dexlib2.rewriter.*;

/** Verify every class and instruction; only application identity strings may change. */
public final class PackageDexAudit {
    static boolean defaultValue(Field field) {
        EncodedValue value = field.getInitialValue();
        if (value == null || (field.getAccessFlags() & 8) == 0) return false;
        return switch (field.getType().charAt(0)) {
            case 'Z' -> value instanceof BooleanEncodedValue item && !item.getValue();
            case 'B' -> value instanceof ByteEncodedValue item && item.getValue() == 0;
            case 'S' -> value instanceof ShortEncodedValue item && item.getValue() == 0;
            case 'C' -> value instanceof CharEncodedValue item && item.getValue() == 0;
            case 'I' -> value instanceof IntEncodedValue item && item.getValue() == 0;
            case 'J' -> value instanceof LongEncodedValue item && item.getValue() == 0;
            case 'F' -> value instanceof FloatEncodedValue item && Float.floatToRawIntBits(item.getValue()) == 0;
            case 'D' -> value instanceof DoubleEncodedValue item && Double.doubleToRawLongBits(item.getValue()) == 0;
            case 'L', '[' -> value instanceof NullEncodedValue;
            default -> false;
        };
    }

    static String rewriteLiterals(String text, PackageRewrite identity) {
        StringBuilder out = new StringBuilder(text.length());
        int copied = 0, pos = 0;
        // An iterative scanner also handles the donor's very large string
        // constants without the Java regex engine's recursive stack limit.
        while (pos < text.length()) {
            char token = text.charAt(pos++);
            if (token == '#') {
                while (pos < text.length() && text.charAt(pos) != '\n') pos++;
                continue;
            }
            if (token == '\'') {
                while (pos < text.length() && text.charAt(pos) != '\'') {
                    if (text.charAt(pos) == '\\') pos++;
                    pos++;
                }
                pos++;
                continue;
            }
            if (token != '"') continue;
            int start = pos;
            while (pos < text.length() && text.charAt(pos) != '"') {
                if (text.charAt(pos) == '\\') pos++;
                pos++;
            }
            if (pos >= text.length()) throw new AssertionError("Unterminated smali string near: " + text.substring(Math.max(0, start - 120), Math.min(text.length(), start + 160)));
            out.append(text, copied, start).append(identity.rewrite(text.substring(start, pos))).append('"');
            copied = ++pos;
        }
        return out.append(text, copied, text.length()).toString();
    }

    static String render(ClassDef cls) throws Exception {
        var canonical = new DexRewriter(new RewriterModule() {
            @Override public Rewriter<Field> getFieldRewriter(Rewriters rewriters) {
                return new FieldRewriter(rewriters) {
                    @Override public Field rewrite(Field original) {
                        return new RewrittenField(original) {
                            @Override public EncodedValue getInitialValue() {
                                return defaultValue(original) ? null : super.getInitialValue();
                            }
                        };
                    }
                };
            }
            @Override public Rewriter<MethodImplementation> getMethodImplementationRewriter(Rewriters rewriters) {
                return code -> {
                    List<ImmutableTryBlock> ranges = new ArrayList<>();
                    for (var block : code.getTryBlocks()) {
                        var item = ImmutableTryBlock.of(block);
                        if (!ranges.isEmpty()) {
                            var previous = ranges.get(ranges.size() - 1);
                            // DexPool joins touching try regions with identical
                            // ordered handlers. Their covered instructions and
                            // exception targets remain exactly the same.
                            if (previous.getStartCodeAddress() + previous.getCodeUnitCount() == item.getStartCodeAddress()
                                    && previous.getExceptionHandlers().equals(item.getExceptionHandlers())) {
                                ranges.set(ranges.size() - 1, new ImmutableTryBlock(previous.getStartCodeAddress(),
                                    previous.getCodeUnitCount() + item.getCodeUnitCount(), previous.getExceptionHandlers()));
                                continue;
                            }
                        }
                        ranges.add(item);
                    }
                    return new ImmutableMethodImplementation(code.getRegisterCount(), code.getInstructions(), ranges, Collections.emptyList());
                };
            }
        });
        return VideoDexAudit.render(canonical.getClassDefRewriter().rewrite(cls));
    }

    public static void main(String[] args) throws Exception {
        Path before = Paths.get(args[0]), after = Paths.get(args[1]);
        PackageRewrite identity = new PackageRewrite(Paths.get(args[2]), args[3]);
        int dexes = 0, same = 0, changed = 0;
        try (var files = Files.list(before)) {
            for (Path path : files.filter(p -> p.toString().endsWith(".dex")).sorted().toList()) {
                Path destination = after.resolve(path.getFileName());
                var a = VideoDexAudit.classes(path);
                var b = VideoDexAudit.classes(destination);
                if (!a.keySet().equals(b.keySet())) throw new AssertionError("Class set changed: " + path);
                if (Files.mismatch(path, destination) == -1) {
                    same += a.size(); dexes++; continue;
                }
                for (String name : a.keySet()) {
                    String rawBefore = VideoDexAudit.render(a.get(name));
                    String rawAfter = VideoDexAudit.render(b.get(name));
                    if (rawBefore.equals(rawAfter)) { same++; continue; }
                    if (rewriteLiterals(rawBefore, identity).equals(rawAfter)) { changed++; continue; }
                    // Only encoding differences need the more expensive
                    // default-value and equivalent-try-range normalization.
                    String original = render(a.get(name));
                    String expected = rewriteLiterals(original, identity);
                    String actual = render(b.get(name));
                    if (!expected.equals(actual)) {
                        int mismatch = 0;
                        while (mismatch < Math.min(expected.length(), actual.length()) && expected.charAt(mismatch) == actual.charAt(mismatch)) mismatch++;
                        throw new AssertionError("Non-identity DEX change: " + path.getFileName() + " " + name
                            + "\nExpected: " + expected.substring(Math.max(0, mismatch - 80), Math.min(expected.length(), mismatch + 160))
                            + "\nActual: " + actual.substring(Math.max(0, mismatch - 80), Math.min(actual.length(), mismatch + 160)));
                    }
                    if (original.equals(actual)) same++; else changed++;
                }
                dexes++;
            }
        }
        if (changed == 0) throw new AssertionError("No package references updated");
        System.out.println("Package DEX audit passed: dexes=" + dexes + " unchanged_classes=" + same + " identity_only_classes=" + changed);
    }
}
