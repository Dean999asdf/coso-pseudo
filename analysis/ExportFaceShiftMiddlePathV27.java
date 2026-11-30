// ExportFaceShiftMiddlePathV27.java
// Focused follow-up to V26: inspect the middle stream's buffer accessors,
// image allocation/copy helpers, and common image-buffer operations.
// Run in Ghidra Script Manager with fs-1_MSKinectSensorPlugin.dll open.

import ghidra.app.script.GhidraScript;
import ghidra.app.decompiler.*;
import ghidra.program.model.address.*;
import ghidra.program.model.listing.*;
import ghidra.program.model.symbol.*;
import java.io.*;

public class ExportFaceShiftMiddlePathV27 extends GhidraScript {
    private DecompInterface decompiler;
    private PrintWriter out;
    private void p(String s) { out.println(s); }

    private Function functionAt(long ea) {
        Address a = toAddr(ea);
        Function f = currentProgram.getFunctionManager().getFunctionAt(a);
        if (f == null) f = currentProgram.getFunctionManager().getFunctionContaining(a);
        return f;
    }

    private void dumpFunction(long ea, int timeout, int maxInstructions) throws Exception {
        Address a = toAddr(ea);
        p("\n===== V27 FUNCTION " + a + " BEGIN =====");
        Function f = functionAt(ea);
        if (f == null) {
            p("<NO FUNCTION DEFINED AT REQUESTED ADDRESS>");
            p("===== V27 FUNCTION " + a + " END =====");
            return;
        }
        p("REQUESTED_ENTRY=" + a);
        p("NAME=" + f.getName() + " ENTRY=" + f.getEntryPoint()
            + " BODY=" + f.getBody() + " SIGNATURE=" + f.getSignature());

        DecompileResults dr = decompiler.decompileFunction(f, timeout, monitor);
        if (dr != null && dr.decompileCompleted() && dr.getDecompiledFunction() != null) {
            p("--- DECOMPILED C ---");
            p(dr.getDecompiledFunction().getC());
        } else {
            p("--- DECOMPILATION UNAVAILABLE: "
                + (dr == null ? "null result" : dr.getErrorMessage()) + " ---");
        }

        p("--- BOUNDED LISTING ---");
        InstructionIterator it = currentProgram.getListing().getInstructions(f.getBody(), true);
        int n = 0;
        while (it.hasNext() && n < maxInstructions) {
            Instruction ins = it.next();
            p(ins.getAddress() + "  " + ins);
            for (Reference r : ins.getReferencesFrom()) {
                Function target = currentProgram.getFunctionManager().getFunctionAt(r.getToAddress());
                if (target != null)
                    p("    CALL -> " + target.getName() + " @ " + target.getEntryPoint());
            }
            n++;
        }
        p("LISTING_COUNT=" + n + (it.hasNext() ? " TRUNCATED" : " COMPLETE"));

        p("--- XREFS TO ENTRY ---");
        ReferenceIterator refs = currentProgram.getReferenceManager().getReferencesTo(f.getEntryPoint());
        int x = 0;
        while (refs.hasNext() && x < 120) {
            Reference r = refs.next();
            Function caller = currentProgram.getFunctionManager().getFunctionContaining(r.getFromAddress());
            p(r.getFromAddress() + " " + r.getReferenceType() + " caller="
                + (caller == null ? "<none>" : caller.getName() + " @ " + caller.getEntryPoint()));
            x++;
        }
        p("XREF_COUNT=" + x);
        p("===== V27 FUNCTION " + a + " END =====");
        out.flush();
    }

    @Override
    public void run() throws Exception {
        File target = askFile("Save focused V27 middle-path export", "Save");
        if (target == null) return;
        decompiler = new DecompInterface();
        decompiler.openProgram(currentProgram);
        try {
            out = new PrintWriter(new BufferedWriter(new FileWriter(target, false)));
            p("===== V27 START program=" + currentProgram.getName() + " =====");
            p("OUTPUT_FILE=" + target.getAbsolutePath());
            p("NOTE=Focused middle-path data-layout investigation; no broad export.");

            if (!currentProgram.getName().toLowerCase().contains("mskinect"))
                p("WARNING: expected fs-1_MSKinectSensorPlugin.dll");

            long[][] targets = {
                {0x180528fd0L, 300, 1200},
                {0x180529030L, 300, 1800},
                {0x180515560L, 300, 1400},
                {0x18052a9c0L, 300, 1400},
                {0x18051b2e0L, 300, 1600},
                {0x180524ea0L, 300, 800},
                {0x180524130L, 300, 800}
            };
            for (long[] t : targets) {
                if (monitor.isCancelled()) {
                    p("===== V27 CANCELLED =====");
                    break;
                }
                dumpFunction(t[0], (int)t[1], (int)t[2]);
            }
            p("===== V27 COMPLETE =====");
        } finally {
            if (out != null) { out.flush(); out.close(); }
            if (decompiler != null) decompiler.dispose();
        }
        println("V27 export saved to: " + target.getAbsolutePath());
    }
}
