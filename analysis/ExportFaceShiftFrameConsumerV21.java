// ExportFaceShiftFrameConsumerV21.java
// Focused decompiler/xref export for the normal RGB-D frame consumer,
// calibration state, and per-camera lens-remap map consumers.
// Run against fs-1_MSKinectSensorPlugin.dll in Ghidra Script Manager.

import ghidra.app.script.GhidraScript;
import ghidra.app.decompiler.*;
import ghidra.program.model.address.*;
import ghidra.program.model.listing.*;
import ghidra.program.model.symbol.*;
import java.util.*;

public class ExportFaceShiftFrameConsumerV21 extends GhidraScript {
    private DecompInterface decompiler;

    private Function getFunction(long ea) {
        Address address = toAddr(ea);
        Function f = currentProgram.getFunctionManager().getFunctionAt(address);
        if (f == null) f = currentProgram.getFunctionManager().getFunctionContaining(address);
        return f;
    }

    private void decompileAt(long ea, int timeoutSeconds) throws Exception {
        Address address = toAddr(ea);
        println("\n===== DECOMPILE REQUEST @ " + address + " =====");
        Function f = getFunction(ea);
        if (f == null) {
            println("<no function defined>");
            return;
        }
        println("FUNCTION " + f.getName() + " " + f.getSignature()
            + " ENTRY=" + f.getEntryPoint() + " BODY=" + f.getBody());
        DecompileResults result = decompiler.decompileFunction(f, timeoutSeconds, monitor);
        if (result == null || !result.decompileCompleted()) {
            println("<decompile failed: " + (result == null ? "null result" : result.getErrorMessage()) + ">");
            return;
        }
        DecompiledFunction df = result.getDecompiledFunction();
        if (df == null) {
            println("<no decompiled C available>");
            return;
        }
        println(df.getC());
    }

    private void dumpXrefs(long ea, int max) {
        Address target = toAddr(ea);
        println("\n===== XREFS TO " + target + " =====");
        ReferenceIterator it = currentProgram.getReferenceManager().getReferencesTo(target);
        int n = 0;
        while (it.hasNext() && n < max) {
            Reference r = it.next();
            Function caller = currentProgram.getFunctionManager().getFunctionContaining(r.getFromAddress());
            println(r.getFromAddress() + " type=" + r.getReferenceType()
                + " caller=" + (caller == null ? "<none>" : caller.getName() + " @ " + caller.getEntryPoint()));
            n++;
        }
        println("xref count dumped=" + n);
    }

    private void dumpListing(long ea, int maxInstructions) {
        Address address = toAddr(ea);
        Function f = getFunction(ea);
        println("\n===== LISTING @ " + address + " =====");
        if (f == null) {
            println("<no function defined>");
            return;
        }
        println("FUNCTION " + f.getName() + " BODY=" + f.getBody());
        InstructionIterator it = currentProgram.getListing().getInstructions(f.getBody(), true);
        int n = 0;
        while (it.hasNext() && n < maxInstructions) {
            Instruction ins = it.next();
            println(ins.getAddress() + "  " + ins);
            for (Reference r : ins.getReferencesFrom()) {
                Function target = currentProgram.getFunctionManager().getFunctionAt(r.getToAddress());
                if (target != null) println("    CALL/XREF -> " + target.getName() + " @ " + target.getEntryPoint());
            }
            n++;
        }
        println("listing instructions=" + n + (it.hasNext() ? " (TRUNCATED)" : ""));
    }

    @Override
    public void run() throws Exception {
        println("Program: " + currentProgram.getName());
        if (!currentProgram.getName().toLowerCase().contains("mskinect")) {
            println("WARNING: open fs-1_MSKinectSensorPlugin.dll before running.");
        }

        decompiler = new DecompInterface();
        decompiler.openProgram(currentProgram);

        // Primary normal frame consumer and its immediate geometry helpers.
        long[][] functions = {
            {0x18051a3a0L, 900},
            {0x180510d40L, 180},
            {0x18050f1f0L, 600},
            {0x1805071b0L, 300},
            {0x18050c1b0L, 300},
            {0x18050b0a0L, 300},
            {0x180509b40L, 400},
            {0x18051b5b0L, 900},
            {0x180526a80L, 300},
            {0x180526df0L, 350},
            {0x180523c70L, 350},
            {0x180523ce0L, 350},
            {0x180526b40L, 350}
        };

        for (long[] item : functions) {
            decompileAt(item[0], (int)item[1]);
            dumpXrefs(item[0], 100);
        }

        // Include the complete frame consumer Listing even if decompilation is partial.
        dumpListing(0x18051a3a0L, 1600);

        // Key calibration and map-builder entry points for cross-reference triangulation.
        dumpXrefs(0x18050fb20L, 100);
        dumpXrefs(0x18050f1f0L, 100);
        dumpXrefs(0x18051b5b0L, 100);
        dumpXrefs(0x180526a80L, 100);
        dumpXrefs(0x180526b40L, 100);

        decompiler.dispose();
        println("\n===== V21 COMPLETE =====");
    }
}
