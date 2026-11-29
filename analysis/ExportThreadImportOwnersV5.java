//@category FaceShift
// V5: resolve the two imported Thread symbols by their EXTERNAL addresses.

import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.address.AddressSpace;
import ghidra.program.model.symbol.Symbol;
import ghidra.program.model.symbol.ExternalLocation;
import java.lang.reflect.Method;

public class ExportThreadImportOwnersV5 extends GhidraScript {
    @Override
    public void run() throws Exception {
        println("=== FaceShift Thread import owner lookup V5 ===");
        println("Program: " + currentProgram.getName());

        AddressSpace ext = currentProgram.getAddressFactory().getAddressSpace("EXTERNAL");
        if (ext == null) {
            println("ERROR: EXTERNAL address space not found.");
            return;
        }

        dumpExternal(ext.getAddress(0x0d), "Thread (EXTERNAL:0000000d)");
        dumpExternal(ext.getAddress(0x0e), "~Thread (EXTERNAL:0000000e)");
        println("=== V5 export complete ===");
    }

    private void dumpExternal(Address address, String title) throws Exception {
        println("\n===== " + title + " =====");
        println("Address: " + address);
        Symbol[] symbols = currentProgram.getSymbolTable().getSymbols(address);
        println("Symbols at address: " + symbols.length);
        for (Symbol symbol : symbols) {
            println("Symbol: " + symbol.getName());
            println("  class: " + symbol.getClass().getName());
            println("  symbol type: " + symbol.getSymbolType());
            println("  namespace: " + symbol.getParentNamespace().getName(true));
            ExternalLocation loc = currentProgram.getExternalManager().getExternalLocation(symbol);
            if (loc == null) {
                println("  ExternalLocation: <null>");
                continue;
            }
            println("  ExternalLocation class: " + loc.getClass().getName());
            call(loc, "getLibraryName");
            call(loc, "getLabel");
            call(loc, "getOriginalImportedName");
            call(loc, "getExternalSpaceAddress");
            call(loc, "getAddress");
            call(loc, "isFunction");
            call(loc, "getParentNameSpace");
        }
    }

    private void call(Object target, String methodName) {
        try {
            Method m = target.getClass().getMethod(methodName);
            Object result = m.invoke(target);
            println("  " + methodName + " = " + result);
        } catch (Exception e) {
            println("  " + methodName + " unavailable: " + e.getClass().getSimpleName());
        }
    }
}