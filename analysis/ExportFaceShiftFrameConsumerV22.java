// ExportFaceShiftFrameConsumerV22.java
// Focused follow-up for the three active per-slot lens-remap consumers and
// the calibration state feeding their CameraParameters.
// Run against fs-1_MSKinectSensorPlugin.dll in Ghidra Script Manager.

import ghidra.app.script.GhidraScript;
import ghidra.app.decompiler.*;
import ghidra.program.model.address.*;
import ghidra.program.model.listing.*;
import ghidra.program.model.symbol.*;

public class ExportFaceShiftFrameConsumerV22 extends GhidraScript {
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

        // V21 proved these three routines consume the three per-slot remap maps.
        // Decompile each consumer and the shared camera/geometry helper.
        long[][] consumers = {
            {0x180514de0L, 600},
            {0x180515030L, 600},
            {0x180515280L, 600},
            {0x180524f90L, 600},
            {0x180522f80L, 400},
            {0x180522c60L, 400},
            {0x180518450L, 300},
            {0x180524bf0L, 300},
            {0x180527c90L, 300}
        };

        for (long[] item : consumers) {
            decompileAt(item[0], (int)item[1]);
            dumpXrefs(item[0], 100);
        }

        // Full frame-consumer decompilation plus complete Listing as fallback.
        decompileAt(0x18051a3a0L, 1200);
        dumpListing(0x18051a3a0L, 2200);
        dumpXrefs(0x18051a3a0L, 100);

        // Calibration creation/solver and map generation: establish whether
        // solver output reaches any of the CameraParameters objects.
        long[][] calibration = {
            {0x18050fb20L, 700},
            {0x18050f1f0L, 700},
            {0x180507fd0L, 700},
            {0x1805071b0L, 500},
            {0x18050c1b0L, 500},
            {0x18050b0a0L, 500},
            {0x180509b40L, 500},
            {0x18051b5b0L, 900},
            {0x180521bb0L, 300},
            {0x180521c80L, 300},
            {0x1805266c0L, 400},
            {0x180523ab0L, 400},
            {0x18050b320L, 400}
        };

        for (long[] item : calibration) {
            decompileAt(item[0], (int)item[1]);
            dumpXrefs(item[0], 100);
        }

        // Data references to the per-slot map storage and calibration constants.
        dumpXrefs(0x180514de0L, 100);
        dumpXrefs(0x180515030L, 100);
        dumpXrefs(0x180515280L, 100);
        dumpXrefs(0x18050f1f0L, 100);
        dumpXrefs(0x180507fd0L, 100);

        decompiler.dispose();
        println("\n===== V22 COMPLETE =====");
    }
}
