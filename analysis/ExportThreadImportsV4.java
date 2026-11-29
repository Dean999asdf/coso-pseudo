//@category FaceShift
// V4: inspect Ghidra external import metadata using reflection to tolerate API variations.

import ghidra.app.script.GhidraScript;
import java.lang.reflect.Method;
import java.lang.reflect.Array;
import java.util.Iterator;

public class ExportThreadImportsV4 extends GhidraScript {
    @Override
    public void run() throws Exception {
        println("=== FaceShift Thread import metadata V4 ===");
        println("Program: " + currentProgram.getName());
        Object manager = currentProgram.getExternalManager();
        println("ExternalManager class: " + manager.getClass().getName());

        Method[] methods = manager.getClass().getMethods();
        for (Method m : methods) {
            String n = m.getName();
            if (n.toLowerCase().contains("externallibrary") ||
                n.toLowerCase().contains("externallocation")) {
                println("API: " + m.toString());
            }
        }

        Object namesObj = invokeNoArg(manager, "getExternalLibraryNames");
        if (namesObj == null) {
            println("Could not enumerate external library names through this Ghidra API.");
            println("=== V4 export complete ===");
            return;
        }

        int libraryCount = namesObj.getClass().isArray() ? Array.getLength(namesObj) : 0;
        println("External libraries: " + libraryCount);
        for (int i = 0; i < libraryCount; i++) {
            Object nameObj = Array.get(namesObj, i);
            String library = String.valueOf(nameObj);
            println("\n===== LIBRARY: " + library + " =====");
            Object locations = invokeOneString(manager, "getExternalLocations", library);
            dumpLocations(locations);
        }
        println("\n=== V4 export complete ===");
    }

    private Object invokeNoArg(Object target, String name) {
        for (Method m : target.getClass().getMethods()) {
            if (m.getName().equals(name) && m.getParameterTypes().length == 0) {
                try { return m.invoke(target); }
                catch (Exception e) { println("Invoke " + name + " failed: " + e); }
            }
        }
        return null;
    }

    private Object invokeOneString(Object target, String name, String arg) {
        for (Method m : target.getClass().getMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if (m.getName().equals(name) && p.length == 1 && p[0] == String.class) {
                try { return m.invoke(target, arg); }
                catch (Exception e) { println("Invoke " + name + "(" + arg + ") failed: " + e); }
            }
        }
        println("No compatible " + name + "(String) method found.");
        return null;
    }

    private void dumpLocations(Object value) {
        if (value == null) {
            println("  <no locations returned>");
            return;
        }
        if (value.getClass().isArray()) {
            int len = Array.getLength(value);
            println("  location count: " + len);
            for (int i = 0; i < len; i++) dumpLocation(Array.get(value, i));
            return;
        }
        if (value instanceof Iterator) {
            Iterator<?> it = (Iterator<?>) value;
            int count = 0;
            while (it.hasNext() && count++ < 2000) dumpLocation(it.next());
            println("  iterated locations: " + (count - 1));
            return;
        }
        // Ghidra iterator types may expose hasNext/next without implementing java.util.Iterator.
        try {
            Method hasNext = value.getClass().getMethod("hasNext");
            Method next = value.getClass().getMethod("next");
            int count = 0;
            while (Boolean.TRUE.equals(hasNext.invoke(value)) && count++ < 2000)
                dumpLocation(next.invoke(value));
            println("  iterated locations: " + (count - 1));
        } catch (Exception e) {
            println("  Unrecognized location container: " + value.getClass().getName() + " (" + e + ")");
        }
    }

    private void dumpLocation(Object location) {
        if (location == null) return;
        println("  LOCATION class=" + location.getClass().getName());
        String[] getters = {"getLibraryName", "getLabel", "getOriginalImportedName",
            "getExternalSpaceAddress", "getAddress", "isFunction"};
        for (String getter : getters) {
            Object result = invokeNoArg(location, getter);
            if (result != null) println("    " + getter + " = " + result);
        }
    }
}
