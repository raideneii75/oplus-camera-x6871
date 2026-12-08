package oplusfix;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** Optional vendor calls must not terminate the camera when access is denied. */
public final class OplusPermissionTest {
    public static final class FakeContext {
        int permissionResult;
        String checkedPermission;
        public int checkSelfPermission(String permission) {
            checkedPermission = permission;
            return permissionResult;
        }
    }

    public static final class FakeChain {
        int calls;
        Throwable failure;
        final Object result = new Object();
        public Object proceed() throws Throwable {
            calls++;
            if (failure != null) throw failure;
            return result;
        }
    }

    private static Object call(Method guard, FakeChain chain, String permission, String service) throws Throwable {
        try {
            return guard.invoke(null, chain, permission, service, "test optional integration");
        } catch (InvocationTargetException error) {
            throw error.getCause();
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Throwable {
        Method guard = PortRuntime.class.getDeclaredMethod("optionalOplusCall",
                Object.class, String.class, String.class, String.class);
        guard.setAccessible(true);
        FakeContext context = new FakeContext();
        PortRuntime.context = context;
        String[][] targets = {
                {"oplus.permission.OPLUS_COMPONENT_SAFE", null},
                {"com.oplus.permission.safe.AUTHENTICATE", "com.oplus.aiunit"},
                {"oplus.permission.OPLUS_COMPONENT_SAFE", "com.oplus.athena"}
        };
        int scenarios = 0;
        for (String[] target : targets) {
            String permission = target[0];
            String service = target[1];
            context.permissionResult = -1;
            FakeChain blocked = new FakeChain();
            blocked.failure = new AssertionError("Denied operation executed");
            check(call(guard, blocked, permission, service) == null, "Denied call must be skipped");
            check(blocked.calls == 0, "Denied call reached proceed");
            check(permission.equals(context.checkedPermission), "Wrong permission checked");
            scenarios++;

            context.permissionResult = 0;
            FakeChain allowed = new FakeChain();
            check(call(guard, allowed, permission, service) == allowed.result, "Allowed result was lost");
            check(allowed.calls == 1, "Allowed call must execute exactly once");
            scenarios++;

            FakeChain denied = new FakeChain();
            denied.failure = new SecurityException("Permission Denial: requires " + permission);
            check(call(guard, denied, permission, service) == null, "Known permission denial escaped");
            scenarios++;

            if (service != null) {
                FakeChain serviceDenied = new FakeChain();
                serviceDenied.failure = new SecurityException("Not allowed to bind to service " + service);
                check(call(guard, serviceDenied, permission, service) == null, "Known service denial escaped");
                scenarios++;
            }

            for (Throwable error : new Throwable[] {
                    new SecurityException("Unrelated access denial"),
                    new SecurityException(),
                    new IllegalStateException("Unrelated camera failure")}) {
                FakeChain unrelated = new FakeChain();
                unrelated.failure = error;
                try {
                    call(guard, unrelated, permission, service);
                    throw new AssertionError("Unrelated failure was hidden");
                } catch (Throwable actual) {
                    check(actual == error, "Wrong failure propagated");
                }
                scenarios++;
            }
        }
        System.out.println("PASS: " + scenarios + " optional OPlus permission scenarios");
    }
}
