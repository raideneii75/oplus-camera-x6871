package oplusfix;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Dispatch for methods instrumented into this APK at build time. */
public final class PortBridge {
    public interface Hooker { Object intercept(Chain chain) throws Throwable; }
    private static final Map<String, Entry> entries = new ConcurrentHashMap<>();

    public static final class Module {
        public Builder hook(Executable executable) {
            if (!(executable instanceof Method)) throw new IllegalArgumentException("Method required");
            Method target = (Method) executable;
            if (target.getDeclaringClass().getClassLoader() == null)
                throw new IllegalArgumentException("Framework methods are adapted at call sites: " + target);
            return new Builder(target);
        }
    }
    public static final class Builder {
        private final Method target;
        Builder(Method method) { target = method; }
        public Object intercept(Hooker callback) throws Exception {
            Method original = target.getDeclaringClass().getDeclaredMethod("$port$" + target.getName(), target.getParameterTypes());
            original.setAccessible(true);
            String id = target.getDeclaringClass().getName() + "#" + signature(target);
            Entry e = entries.computeIfAbsent(id, ignored -> new Entry(original));
            e.hooks.add(callback);
            return callback;
        }
    }
    private static final class Entry {
        final Method original;
        final List<Hooker> hooks = new ArrayList<>();
        Entry(Method m) { original = m; }
    }
    public static final class Chain {
        private final Entry entry;
        private final Object receiver;
        private final Object[] args;
        private final int next;
        Chain(Entry e, Object r, Object[] a, int n) { entry=e; receiver=r; args=a; next=n; }
        public Object getThisObject() { return receiver; }
        public Object getArg(int i) { return args[i]; }
        public Object[] getArgs() { return args; }
        public Object proceed() throws Throwable {
            if (next < entry.hooks.size()) return entry.hooks.get(next).intercept(new Chain(entry,receiver,args,next+1));
            try { return entry.original.invoke(receiver, args); }
            catch (InvocationTargetException error) { throw error.getCause(); }
        }
    }
    public static Object call(Class<?> owner, String signature, Object receiver, Object[] args) throws Throwable {
        String id = owner.getName() + "#" + signature;
        Entry entry = entries.get(id);
        if (entry == null) {
            for (Method method : owner.getDeclaredMethods()) {
                if (method.getName().startsWith("$port$") && signature.equals(signature(method).substring(6))) {
                    method.setAccessible(true);
                    entry = new Entry(method);
                    Entry old = entries.putIfAbsent(id, entry);
                    if (old != null) entry = old;
                    break;
                }
            }
        }
        if (entry == null) throw new NoSuchMethodException(id);
        return new Chain(entry, receiver, args, 0).proceed();
    }
    static String signature(Method method) {
        StringBuilder out = new StringBuilder(method.getName()).append('(');
        for (Class<?> type : method.getParameterTypes()) out.append(descriptor(type));
        return out.append(')').append(descriptor(method.getReturnType())).toString();
    }
    static String descriptor(Class<?> type) {
        if (type.isArray()) return type.getName().replace('.', '/');
        if (!type.isPrimitive()) return "L" + type.getName().replace('.', '/') + ";";
        if (type==void.class) return "V";
        if (type==boolean.class) return "Z";
        if (type==byte.class) return "B";
        if (type==char.class) return "C";
        if (type==short.class) return "S";
        if (type==int.class) return "I";
        if (type==long.class) return "J";
        if (type==float.class) return "F";
        return "D";
    }
}
