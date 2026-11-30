// ExportFaceShiftFrameConsumerV23.java
// Smaller, bounded export: keep consumer and calibration output independently
// inspectable. Run in Ghidra Script Manager with fs-1_MSKinectSensorPlugin.dll open.

import ghidra.app.script.GhidraScript;
import ghidra.app.decompiler.*;
import ghidra.program.model.address.*;
import ghidra.program.model.listing.*;
import ghidra.program.model.symbol.*;

public class ExportFaceShiftFrameConsumerV23 extends GhidraScript {
    private DecompInterface decompiler;

    private Function functionAt(long ea) {
        Address a = toAddr(ea);
        Function f = currentProgram.getFunctionManager().getFunctionAt(a);
        if (f == null) f = currentProgram.getFunctionManager().getFunctionContaining(a);
        return f;
    }

    private void dumpFunction(long ea, int timeout, int maxInstructions) throws Exception {
        Address a = toAddr(ea);
        println("\n===== V23 FUNCTION " + a + " BEGIN =====");
        Function f = functionAt(ea);
        if (f == null) {
            println("<NO FUNCTION DEFINED>");
            println("===== V23 FUNCTION " + a + " END =====");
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
        while (refs.hasNext() && x < 80) {
            Reference r = refs.next();
            Function caller = currentProgram.getFunctionManager().getFunctionContaining(r.getFromAddress());
            println(r.getFromAddress() + " " + r.getReferenceType() + " caller="
                + (caller == null ? "<none>" : caller.getName() + " @ " + caller.getEntryPoint()));
            x++;
        }
        println("XREF_COUNT=" + x);
        println("===== V23 FUNCTION " + a + " END =====");
    }

    @Override
    public void run() throws Exception {
        println("===== V23 START program=" + currentProgram.getName() + " =====");
        if (!currentProgram.getName().toLowerCase().contains("mskinect"))
            println("WARNING: expected fs-1_MSKinectSensorPlugin.dll");

        decompiler = new DecompInterface();
        decompiler.openProgram(currentProgram);

        // Run these first. Each output is bounded to avoid a monolithic export.
        long[][] consumers = {
            {0x180514de0L, 120, 500},
            {0x180515030L, 120, 500},
            {0x180515280L, 120, 500},
            {0x18051a3a0L, 180, 900}
        };
        for (long[] f : consumers) dumpFunction(f[0], (int)f[1], (int)f[2]);

        // Startup calibration and its immediate helpers.
        long[][] calibration = {
            {0x18050fb20L, 180, 700},
            {0x18050f1f0L, 180, 700},
            {0x180507fd0L, 180, 700},
            {0x1805071b0L, 120, 400},
            {0x18050b0a0L, 120, 300},
            {0x180509b40L, 120, 400}
        };
        for (long[] f : calibration) dumpFunction(f[0], (int)f[1], (int)f[2]);

        // Parameter/map construction and conversion helpers.
        long[][] mapping = {
            {0x18051b5b0L, 180, 700},
            {0x180526a80L, 120, 400},
            {0x180526df0L, 180, 700},
            {0x180526b40L, 120, 500},
            {0x180523c70L, 120, 500},
            {0x1805266c0L, 120, 250},
            {0x180521bb0L, 60, 120},
            {0x180521c80L, 60, 120}
        };
        for (long[] f : mapping) dumpFunction(f[0], (int)f[1], (int)f[2]);

        decompiler.dispose();
        println("===== V23 COMPLETE =====");
    }
}
