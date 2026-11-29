// ExportKinectStreamContractV19.java
// Resolve stream identity, per-stream frame callbacks, descriptors, and full config helper.
import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.*;
import ghidra.program.model.listing.*;
import ghidra.program.model.symbol.*;
import java.util.*;

public class ExportKinectStreamContractV19 extends GhidraScript {
    private Set<String> done = new HashSet<String>();

    private void dumpFunction(long ea, int limit) throws Exception {
        Address a = toAddr(ea);
        Function f = currentProgram.getFunctionManager().getFunctionAt(a);
        if (f == null) f = currentProgram.getFunctionManager().getFunctionContaining(a);
        println("\n===== FUNCTION @ " + a + " =====");
        if (f == null) { println("<no function>"); return; }
        String key = f.getEntryPoint().toString();
        if (done.contains(key)) { println("<already dumped " + f.getName() + ">"); return; }
        done.add(key);
        println(f.getName() + " " + f.getSignature() + " body=" + f.getBody());
        InstructionIterator it = currentProgram.getListing().getInstructions(f.getBody(), true);
        int n = 0;
        while (it.hasNext() && n < limit) {
            Instruction ins = it.next(); n++;
            println(ins.getAddress() + "  " + ins);
            for (Reference r : ins.getReferencesFrom()) {
                Function t = currentProgram.getFunctionManager().getFunctionAt(r.getToAddress());
                Symbol s = currentProgram.getSymbolTable().getPrimarySymbol(r.getToAddress());
                if (t != null) println("    -> " + t.getName() + " @ " + t.getEntryPoint() + " " + r.getReferenceType());
                else if (s != null) println("    -> " + s.getName() + " @ " + r.getToAddress() + " " + r.getReferenceType());
            }
        }
        println("instructions dumped=" + n + (it.hasNext() ? " (TRUNCATED)" : ""));
        ReferenceIterator ri = currentProgram.getReferenceManager().getReferencesTo(f.getEntryPoint());
        int k = 0;
        while (ri.hasNext() && k++ < 100) {
            Reference r = ri.next();
            Function caller = currentProgram.getFunctionManager().getFunctionContaining(r.getFromAddress());
            println("    XREF " + r.getFromAddress() + " caller=" + (caller == null ? "<none>" : caller.getName() + " @ " + caller.getEntryPoint()));
        }
    }

    private void dumpRange(long start, long end, String label) throws Exception {
        println("\n===== RANGE " + label + " =====");
        AddressSet set = new AddressSet(toAddr(start), toAddr(end));
        InstructionIterator it = currentProgram.getListing().getInstructions(set, true);
        int n = 0;
        while (it.hasNext() && n++ < 500) {
            Instruction ins = it.next();
            println(ins.getAddress() + "  " + ins);
            for (Reference r : ins.getReferencesFrom()) {
                Function t = currentProgram.getFunctionManager().getFunctionAt(r.getToAddress());
                Symbol s = currentProgram.getSymbolTable().getPrimarySymbol(r.getToAddress());
                if (t != null) println("    -> " + t.getName() + " @ " + t.getEntryPoint() + " " + r.getReferenceType());
                else if (s != null) println("    -> " + s.getName() + " @ " + r.getToAddress() + " " + r.getReferenceType());
            }
        }
        println("instructions dumped=" + (n - 1));
    }

    @Override public void run() throws Exception {
        println("Program: " + currentProgram.getName());
        if (!currentProgram.getName().toLowerCase().contains("mskinect"))
            println("WARNING: open fs-1_MSKinectSensorPlugin.dll");

        long[] funcs = {
            0x18050f2e0L, // stream wait/copy callback A
            0x18050f3e0L, // stream wait/copy callback B
            0x18050f760L, // stream-specific callback/setup
            0x18050f910L, // stream-specific callback/setup
            0x18050c0e0L, // frame descriptor/metadata helper
            0x18050b320L, // descriptor copy/access helper
            0x18051bab0L, // stream index validation/lookup
            0x18050ed60L, // image/geometry container helper
            0x18050fb20L  // full helper configuration; V18 hit 500-instruction cap
        };
        for (long ea : funcs) dumpFunction(ea, ea == 0x18050fb20L ? 1400 : 700);

        dumpRange(0x18050f2e0L, 0x18050f760L, "STREAM_CALLBACK_GAP");
        println("\n===== V19 COMPLETE; functions=" + done.size() + " =====");
    }
}
