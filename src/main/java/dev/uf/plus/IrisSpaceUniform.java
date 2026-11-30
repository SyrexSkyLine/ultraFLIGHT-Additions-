package dev.uf.plus;

import java.lang.reflect.Method;
import java.lang.reflect.Field;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** Optional Iris bridge. Neither Iris nor its classes are needed when shaders are absent. */
public final class IrisSpaceUniform {
    private IrisSpaceUniform() { }
    private static Method inSpace;
    private static boolean lookedUp, warned;
    private static Method irisInstance, irisInUse;
    private static boolean irisLookedUp, registrationSaid;
    private static int lastSpace = -1;
    private static Field starDirection, starAvailable;
    private static Object zeroDirection;
    private static boolean starLookedUp;
    private static boolean shadowAligned;

    private static void findStarFields() throws ReflectiveOperationException {
        if (starLookedUp) return;
        starLookedUp = true;
        Class<?> data = Class.forName("dev.uf.plus.ShadowData");
        starDirection = data.getDeclaredField("lockW");
        starAvailable = data.getDeclaredField("lockHas");
        starDirection.setAccessible(true);
        starAvailable.setAccessible(true);
        zeroDirection = Class.forName("org.joml.Vector3f").getConstructor().newInstance();
    }

    private static int starValid() {
        try {
            findStarFields();
            return starAvailable != null && starAvailable.getBoolean(null) ? 1 : 0;
        } catch (ReflectiveOperationException | LinkageError e) {
            warn(e);
            return 0;
        }
    }

    private static Object star() {
        try {
            findStarFields();
            return starDirection != null && starValid() != 0 ? starDirection.get(null) : zeroDirection;
        } catch (ReflectiveOperationException | LinkageError e) {
            warn(e);
            return zeroDirection;
        }
    }

    /** Rotate Iris' shadow camera toward the same world-space star used for lighting. */
    public static boolean orientShadow(Object stack) {
        if (!shadersActive() || space() == 0 || starValid() == 0) {
            shadowAligned = false;
            return false;
        }
        try {
            Object direction = star();
            Class<?> vector = direction.getClass();
            float x = ((Number) vector.getMethod("x").invoke(direction)).floatValue();
            float y = ((Number) vector.getMethod("y").invoke(direction)).floatValue();
            float z = ((Number) vector.getMethod("z").invoke(direction)).floatValue();
            if (x * x + y * y + z * z < 0.25f) {
                shadowAligned = false;
                return false;
            }
            Object pose = stack.getClass().getMethod("last").invoke(stack);
            Object matrix = pose.getClass().getMethod("pose").invoke(pose);
            Object normal = pose.getClass().getMethod("normal").invoke(pose);
            Class<?> matrixType = matrix.getClass();
            matrixType.getMethod("identity").invoke(matrix);
            boolean vertical = Math.abs(y) > 0.99f;
            matrixType.getMethod("lookAlong", float.class, float.class, float.class,
                    float.class, float.class, float.class)
                .invoke(matrix, -x, -y, -z, vertical ? 1f : 0f, vertical ? 0f : 1f, 0f);
            normal.getClass().getMethod("set", Class.forName("org.joml.Matrix4fc")).invoke(normal, matrix);
            shadowAligned = true;
            return true;
        } catch (ReflectiveOperationException | LinkageError e) {
            shadowAligned = false;
            warn(e);
            return false;
        }
    }

    public static int space() {
        try {
            if (!lookedUp) {
                lookedUp = true;
                inSpace = Class.forName("dev.spacemakers.ultraflight.client.EarthTerrainClient")
                    .getMethod("inSpaceForCapture");
            }
            int value = inSpace != null && Boolean.TRUE.equals(inSpace.invoke(null)) ? 1 : 0;
            if (value == 0) shadowAligned = false;
            if (value != lastSpace) {
                lastSpace = value;
                System.out.println("[ufplus] Iris space state: " + value);
                System.out.flush();
            }
            return value;
        } catch (ReflectiveOperationException | LinkageError e) {
            warn(e);
            return 0;
        }
    }

    public static boolean shadersActive() {
        try {
            if (!irisLookedUp) {
                irisLookedUp = true;
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                irisInstance = api.getMethod("getInstance");
                irisInUse = api.getMethod("isShaderPackInUse");
            }
            return irisInUse != null && Boolean.TRUE.equals(irisInUse.invoke(irisInstance.invoke(null)));
        } catch (ClassNotFoundException e) {
            return false;
        } catch (ReflectiveOperationException | LinkageError e) {
            warn(e);
            return false;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void register(Object holder) {
        try {
            Class<?> frequency = Class.forName("net.irisshaders.iris.gl.uniform.UniformUpdateFrequency");
            Object perFrame = Enum.valueOf((Class<? extends Enum>) frequency, "PER_FRAME");
            Class<?> type = Class.forName("net.irisshaders.iris.gl.uniform.UniformHolder");
            type.getMethod("uniform1i", frequency, String.class, IntSupplier.class)
                .invoke(holder, perFrame, "ufplusSpace", (IntSupplier) IrisSpaceUniform::space);
            type.getMethod("uniform1i", frequency, String.class, IntSupplier.class)
                .invoke(holder, perFrame, "ufplusStarValid", (IntSupplier) IrisSpaceUniform::starValid);
            type.getMethod("uniform1i", frequency, String.class, IntSupplier.class)
                .invoke(holder, perFrame, "ufplusShadowAligned", (IntSupplier) () -> shadowAligned ? 1 : 0);
            type.getMethod("uniform3f", frequency, String.class, Supplier.class)
                .invoke(holder, perFrame, "ufplusStarDir", (Supplier<Object>) IrisSpaceUniform::star);
            if (!registrationSaid) {
                registrationSaid = true;
                System.out.println("[ufplus] Registered Iris space uniform");
                System.out.flush();
            }
        } catch (ReflectiveOperationException | LinkageError e) {
            warn(e);
        }
    }

    private static void warn(Throwable error) {
        if (!warned) {
            warned = true;
            System.err.println("[ufplus] Iris space uniform unavailable: " + error);
        }
    }
}
