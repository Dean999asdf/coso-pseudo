// ExportFaceShiftFrameConsumerV24.java
// Focused export of the missing consumers/dispatcher and startup calibration.
// Run in Ghidra Script Manager with fs-1_MSKinectSensorPlugin.dll open.

import ghidra.app.script.GhidraScript;
import ghidra.app.decompiler.*;
import ghidra.program.model.address.*;
import ghidra.program.model.listing.*;
import ghidra.program.model.symbol.*;

public class ExportFaceShiftFrameConsumerV24 extends GhidraScript {
    private DecompInterface decompiler;

    private Function functionAt(long ea) {
        Address a = toAddr(ea);
        Function f = currentProgram.getFunctionManager().getFunctionAt(a);
        if (f == null) f = currentProgram.getFunctionManager().getFunctionContaining(a);
        return f;
    }

    private void dumpFunction(long ea, int timeout, int maxInstructions) throws Exception {
        Address a = toAddr(ea);
        println("\n===== V24 FUNCTION " + a + " BEGIN =====");
        Function f = functionAt(ea);
        if (f == null) {
            println("<NO FUNCTION DEFINED>");
            println("===== V24 FUNCTION " + a + " END =====");
            return;
        }
        println("NAME=" + f.getName() + " ENTRY=" + f.getEntryPoint()
            + " BODY=" + f.getBody() + " SIGNATURE=" + f.getSignature());

        DecompileResults dr = decompiler.decompileFunction(f, timeout, monitor);
        if (dr != null && dr.decompileCompleted() && dr.getDecompiledFunction() != null) {
            println("--- DECOMPILED C ---");
            println(dr.getDecompiledFunction().getC());
        } else {
            println("--- DECOMPILATION UNAVAILABLE: "
                + (dr == null ? "null result" : dr.getErrorMessage()) + " ---");
        }

        println("--- BOUNDED LISTING ---");
        InstructionIterator it = currentProgram.getListing().getInstructions(f.getBody(), true);
        int n = 0;
        while (it.hasNext() && n < maxInstructions) {
            Instruction ins = it.next();
            println(ins.getAddress() + "  " + ins);
            for (Reference r : ins.getReferencesFrom()) {
                Function target = currentProgram.getFunctionManager().getFunctionAt(r.getToAddress());
                if (target != null)
                    println("    CALL -> " + target.getName() + " @ " + target.getEntryPoint());
            }
            n++;
        }
        println("LISTING_COUNT=" + n + (it.hasNext() ? " TRUNCATED" : " COMPLETE"));

        println("--- XREFS TO ENTRY ---");
        ReferenceIterator refs = currentProgram.getReferenceManager().getReferencesTo(f.getEntryPoint());
        int x = 0;
        while (refs.hasNext() && x < 100) {
            Reference r = refs.next();
            Function caller = currentProgram.getFunctionManager().getFunctionContaining(r.getFromAddress());
            println(r.getFromAddress() + " " + r.getReferenceType() + " caller="
                + (caller == null ? "<none>" : caller.getName() + " @ " + caller.getEntryPoint()));
            x++;
        }
        println("XREF_COUNT=" + x);
        println("===== V24 FUNCTION " + a + " END =====");
    }

    @Override
    public void run() throws Exception {
        println("===== V24 START program=" + currentProgram.getName() + " =====");
        if (!currentProgram.getName().toLowerCase().contains("mskinect"))
            println("WARNING: expected fs-1_MSKinectSensorPlugin.dll");

        decompiler = new DecompInterface();
        decompiler.openProgram(currentProgram);

        // Batch A: map consumers and dispatcher.
        long[][] consumers = {
            {0x180514de0L, 300, 1200},
            {0x180515030L, 300, 1200},
            {0x180515280L, 300, 1200},
            {0x18051a3a0L, 300, 1600}
        };
        for (long[] f : consumers) {
            if (monitor.isCancelled()) break;
            dumpFunction(f[0], (int)f[1], (int)f[2]);
        }

        // Batch B: startup calibration path. Kept separate in the output.
        long[][] calibration = {
            {0x18050fb20L, 300, 1200},
            {0x18050f1f0L, 300, 1200},
            {0x180507fd0L, 300, 1200},
            {0x1805071b0L, 240, 800},
            {0x18050b0a0L, 240, 800},
            {0x180509b40L, 240, 1000}
        };
        for (long[] f : calibration) {
            if (monitor.isCancelled()) break;
            dumpFunction(f[0], (int)f[1], (int)f[2]);
        }

        decompiler.dispose();
        println("===== V24 COMPLETE =====");
    }
}
