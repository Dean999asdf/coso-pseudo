// ExportFaceShiftDiscoveryV32.java
// One-pass discovery export: trace middle-path descriptor producers/callers and inventory plugin lifecycle symbols.
// Run in Ghidra Script Manager with fs-1_MSKinectSensorPlugin.dll open.
// Saves directly to a user-selected file; no console-sized output dependency.

import ghidra.app.script.GhidraScript;
import ghidra.app.decompiler.*;
import ghidra.program.model.address.*;
import ghidra.program.model.listing.*;
import ghidra.program.model.symbol.*;
import java.io.*;
import java.util.*;

public class ExportFaceShiftDiscoveryV32 extends GhidraScript {
    private DecompInterface decompiler;
    private PrintWriter out;
    private Set<String> dumped = new HashSet<String>();
    private void p(String s) { out.println(s); }

    private Function functionAt(Address a) {
        Function f = currentProgram.getFunctionManager().getFunctionAt(a);
        if (f == null) f = currentProgram.getFunctionManager().getFunctionContaining(a);
        return f;
    }

    private void dumpFunction(Function f, int maxInstructions) throws Exception {
        if (f == null) return;
        String key = f.getEntryPoint().toString();
        if (!dumped.add(key)) return;
        p("\n===== V32 FUNCTION " + f.getEntryPoint() + " BEGIN =====");
        p("NAME=" + f.getName() + " ENTRY=" + f.getEntryPoint()
            + " BODY=" + f.getBody() + " SIGNATURE=" + f.getSignature());
        DecompileResults dr = decompiler.decompileFunction(f, 300, monitor);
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
                if (target != null) p("    CALL -> " + target.getName() + " @ " + target.getEntryPoint());
            }
            n++;
        }
        p("LISTING_COUNT=" + n + (it.hasNext() ? " TRUNCATED" : " COMPLETE"));
        p("--- XREFS TO ENTRY ---");
        ReferenceIterator refs = currentProgram.getReferenceManager().getReferencesTo(f.getEntryPoint());
        int x = 0;
        while (refs.hasNext() && x < 200) {
            Reference r = refs.next();
            Function caller = currentProgram.getFunctionManager().getFunctionContaining(r.getFromAddress());
            p(r.getFromAddress() + " " + r.getReferenceType() + " caller="
                + (caller == null ? "<none>" : caller.getName() + " @ " + caller.getEntryPoint()));
            x++;
        }
        p("XREF_COUNT=" + x);
        p("===== V32 FUNCTION " + f.getEntryPoint() + " END =====");
        out.flush();
    }

    @Override
    public void run() throws Exception {
        File target = askFile("Save unified V32 FaceShift discovery export", "Save");
        if (target == null) return;
        decompiler = new DecompInterface();
        decompiler.openProgram(currentProgram);
        try {
            out = new PrintWriter(new BufferedWriter(new FileWriter(target, false)));
            p("===== V32 START program=" + currentProgram.getName() + " =====");
            p("NOTE=One-pass discovery: middle descriptor/source callers plus plugin lifecycle symbol inventory.");
            if (!currentProgram.getName().toLowerCase().contains("mskinect"))
                p("WARNING: expected fs-1_MSKinectSensorPlugin.dll");

            // Inventory likely lifecycle/API functions by name. This is a lead list, not semantic proof.
            p("\n===== V32 LIFECYCLE NAME INVENTORY BEGIN =====");
            FunctionIterator all = currentProgram.getFunctionManager().getFunctions(true);
            int named = 0;
            while (all.hasNext()) {
                Function f = all.next();
                String n = f.getName().toLowerCase();
                if (n.matches(".*(sensor|plugin|factory|create|destroy|init|initialize|enumerat|device|register|unregister|start|stop|connect|disconnect|queryinterface|classfactory|dllgetclassobject|dllregisterserver|dllunregisterserver).*")) {
                    p(f.getEntryPoint() + " " + f.getName() + " " + f.getSignature());
                    named++;
                }
            }
            p("LIFECYCLE_NAME_COUNT=" + named);
            p("===== V32 LIFECYCLE NAME INVENTORY END =====");

            // Core middle-path nodes: getter, descriptor extraction, conversion, and accessor installation.
            long[] roots = {
                0x180525620L, 0x1805255f0L, 0x180529030L, 0x18052a9c0L,
                0x1805271d0L, 0x180528230L, 0x180528c90L, 0x180528bf0L,
                0x180528310L, 0x180528020L, 0x180525010L
            };
            LinkedHashSet<Function> callerSet = new LinkedHashSet<Function>();
            p("\n===== V32 ROOT XREF DISCOVERY BEGIN =====");
            for (long ea : roots) {
                Address a = toAddr(ea);
                Function f = functionAt(a);
                p("ROOT " + a + " function=" + (f == null ? "<none>" : f.getName()));
                if (f == null) continue;
                ReferenceIterator refs = currentProgram.getReferenceManager().getReferencesTo(f.getEntryPoint());
                int count = 0;
                while (refs.hasNext() && count < 300) {
                    Reference r = refs.next();
                    Function caller = currentProgram.getFunctionManager().getFunctionContaining(r.getFromAddress());
                    p("  XREF " + r.getFromAddress() + " type=" + r.getReferenceType()
                        + " caller=" + (caller == null ? "<none>" : caller.getName() + " @ " + caller.getEntryPoint()));
                    if (caller != null && caller != f) callerSet.add(caller);
                    count++;
                }
                p("  XREF_COUNT=" + count);
            }
            p("UNIQUE_CALLER_FUNCTIONS=" + callerSet.size());
            p("===== V32 ROOT XREF DISCOVERY END =====");

            // Dump root implementations and all direct callers, deduplicated.
            for (long ea : roots) {
                if (monitor.isCancelled()) break;
                dumpFunction(functionAt(toAddr(ea)), 1800);
            }
            int callerCount = 0;
            for (Function f : callerSet) {
                if (monitor.isCancelled() || callerCount >= 80) break;
                dumpFunction(f, 1200);
                callerCount++;
            }
            p("CALLER_FUNCTIONS_DUMPED=" + callerCount);
            p("===== V32 COMPLETE =====");
        } finally {
            if (out != null) { out.flush(); out.close(); }
            if (decompiler != null) decompiler.dispose();
        }
        println("V32 export saved to: " + target.getAbsolutePath());
    }
}
