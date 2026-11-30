// ExportFaceShiftIRSourceV48.java
// Consolidated V48: sensor initialization -> frame/image producers -> IR handoff and consumer.
// Run in Ghidra Script Manager with fs-1_MSKinectSensorPlugin.dll open.

import ghidra.app.script.GhidraScript;
import ghidra.app.decompiler.*;
import ghidra.program.model.address.*;
import ghidra.program.model.listing.*;
import ghidra.program.model.symbol.*;
import java.io.*;
import java.util.*;

public class ExportFaceShiftIRSourceV48 extends GhidraScript {
    private DecompInterface decompiler;
    private PrintWriter out;
    private Set<String> dumped = new HashSet<String>();
    private LinkedHashSet<Function> lineageFunctions = new LinkedHashSet<Function>();
    private void p(String s) { out.println(s); }

    private Function functionAt(Address a) {
        Function f = currentProgram.getFunctionManager().getFunctionAt(a);
        if (f == null) f = currentProgram.getFunctionManager().getFunctionContaining(a);
        return f;
    }

    private void dumpMemory(long ea, int length) {
        Address a = toAddr(ea);
        p("\n===== V48 MEMORY " + a + " length=" + length + " =====");
        try {
            for (int off = 0; off < length; off += 8) {
                Address at = a.add(off);
                StringBuilder line = new StringBuilder();
                line.append(at).append("  ");
                for (int j = 0; j < 8 && off + j < length; j++) {
                    try { line.append(String.format("%02X ", currentProgram.getMemory().getByte(at.add(j)) & 0xff)); }
                    catch (Exception ex) { line.append("?? "); }
                }
                p(line.toString());
                try {
                    Reference[] refs = currentProgram.getReferenceManager().getReferencesFrom(at);
                    for (int n = 0; n < refs.length && n < 8; n++) {
                        Reference rr = refs[n];
                        Function target = currentProgram.getFunctionManager().getFunctionContaining(rr.getToAddress());
                        p("  REF " + rr.getReferenceType() + " -> " + rr.getToAddress()
                            + (target == null ? "" : " (" + target.getName() + ")"));
                    }
                } catch (Exception ex) { p("  REF_ERROR=" + ex.getClass().getSimpleName() + ": " + ex.getMessage()); }
            }
        } catch (Exception ex) { p("MEMORY_DUMP_ERROR=" + ex.getClass().getSimpleName() + ": " + ex.getMessage()); }
        out.flush();
    }

    private void dumpXrefsToAddress(long ea) {
        Address a = toAddr(ea);
        p("\n===== V48 XREFS TO ADDRESS " + a + " =====");
        try {
            ReferenceIterator it = currentProgram.getReferenceManager().getReferencesTo(a);
            int n = 0;
            while (it.hasNext() && n < 500) {
                Reference rr = it.next();
                Function caller = currentProgram.getFunctionManager().getFunctionContaining(rr.getFromAddress());
                p(rr.getFromAddress() + " " + rr.getReferenceType() + " caller="
                    + (caller == null ? "<none>" : caller.getName() + " @ " + caller.getEntryPoint()));
                n++;
            }
            p("XREF_COUNT=" + n);
        } catch (Exception ex) { p("XREF_ERROR=" + ex.getClass().getSimpleName() + ": " + ex.getMessage()); }
    }

    private void dumpFunction(Function f, int maxInstructions) throws Exception {
        if (f == null) return;
        String key = f.getEntryPoint().toString();
        if (!dumped.add(key)) return;
        p("\n===== V48 FUNCTION " + f.getEntryPoint() + " BEGIN =====");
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
        while (refs.hasNext() && x < 250) {
            Reference r = refs.next();
            Function caller = currentProgram.getFunctionManager().getFunctionContaining(r.getFromAddress());
            p(r.getFromAddress() + " " + r.getReferenceType() + " caller="
                + (caller == null ? "<none>" : caller.getName() + " @ " + caller.getEntryPoint()));
            x++;
        }
        p("XREF_COUNT=" + x);
        p("===== V48 FUNCTION " + f.getEntryPoint() + " END =====");
        out.flush();
    }

    private void dumpCallerLineage(long[] seeds, int maxNodes, int maxRefsPerNode) {
        LinkedHashSet<Function> frontier = new LinkedHashSet<Function>();
        LinkedHashSet<Function> visited = new LinkedHashSet<Function>();
        for (long ea : seeds) {
            Function f = functionAt(toAddr(ea));
            if (f != null) frontier.add(f);
        }
        p("\n===== V48 SENSOR CALLER LINEAGE BEGIN =====");
        int depth = 0;
        while (!frontier.isEmpty() && depth < 3 && visited.size() < maxNodes) {
            LinkedHashSet<Function> next = new LinkedHashSet<Function>();
            for (Function f : frontier) {
                if (visited.contains(f) || visited.size() >= maxNodes) continue;
                visited.add(f);
                p("NODE depth=" + depth + " " + f.getEntryPoint() + " " + f.getName() + " " + f.getSignature());
                ReferenceIterator refs = currentProgram.getReferenceManager().getReferencesTo(f.getEntryPoint());
                int n = 0;
                while (refs.hasNext() && n < maxRefsPerNode) {
                    Reference rr = refs.next();
                    Function caller = currentProgram.getFunctionManager().getFunctionContaining(rr.getFromAddress());
                    p("  PARENT " + rr.getFromAddress() + " -> "
                        + (caller == null ? "<none>" : caller.getEntryPoint() + " " + caller.getName()));
                    if (caller != null && caller != f && !visited.contains(caller)) { next.add(caller); lineageFunctions.add(caller); }
                    n++;
                }
                p("  PARENT_XREFS=" + n);
            }
            frontier = next;
            depth++;
        }
        p("LINEAGE_NODES=" + visited.size() + " DEPTHS=" + depth);
        p("===== V48 SENSOR CALLER LINEAGE END =====");
        out.flush();
    }

    @Override
    public void run() throws Exception {
        File target = askFile("Save V48 sensor-side IR source producer trace", "Save");
        if (target == null) return;
        decompiler = new DecompInterface();
        decompiler.openProgram(currentProgram);
        try {
            out = new PrintWriter(new BufferedWriter(new FileWriter(target, false)));
            p("===== V48 START program=" + currentProgram.getName() + " =====");
            p("GOAL=Consolidated trace of plugin/sensor initialization, sensor/frame/image producers, incoming IR accessor handoff, and the two-uint16 IR remap consumer.");
            if (!currentProgram.getName().toLowerCase().contains("mskinect"))
                p("WARNING=Expected fs-1_MSKinectSensorPlugin.dll");

            // Roots include the IR consumer/dispatch gate, wrapper accessors, shared-owner setters,
            // image/accessor constructors, and the previously observed producer families.
            long[] roots = {
                0x180503a10L, 0x18050b770L, 0x18050f000L, 0x180510d40L,
                0x180510990L, 0x180519350L, 0x1805193f0L, 0x1805198a0L,
                0x180519c60L, 0x180506d10L, 0x18050f760L, 0x18050f910L,
                0x1804ff8e0L, 0x18050bb50L, 0x1805145f0L,
                0x1805158d0L, 0x18051bcc0L,
                0x18050636eL, 0x180506e50L, 0x1805111d0L,
                0x1804ff8e0L, 0x18050bb50L, 0x18050b320L, 0x18050b600L,
                0x1805145f0L, 0x1805158d0L, 0x18051bcc0L
                0x180509370L, 0x180509460L, 0x180509550L, 0x18050f680L,
                0x1804fee90L, 0x1804ff8e0L, 0x18050bb50L, 0x180509910L,
                0x18050fb20L, 0x18050f1f0L, 0x180515560L, 0x180515650L,
                0x180515740L, 0x180515030L, 0x180522f80L, 0x180529030L,
                0x1805271d0L,
                0x180515030L, 0x18051a3a0L, 0x180524120L, 0x180529030L,
                0x180528fd0L, 0x18052a9c0L, 0x180528230L, 0x180527eb0L,
                0x1805286d0L, 0x1805271d0L, 0x180525a60L, 0x180528c90L,
                0x1805295d0L, 0x1805299a0L, 0x1805296e0L, 0x180529a20L,
                0x18052ab60L, 0x18052ad00L, 0x180524ea0L, 0x180524130L,
                0x180522f80L, 0x180522e80L, 0x180522bd0L, 0x180522c20L,
                0x180522840L, 0x180522a40L, 0x180522c60L, 0x1805235e0L,
                0x180522dc0L, 0x180525620L, 0x180525a70L, 0x1805224e0L,
                0x180525180L, 0x180524140L, 0x1805258b0L, 0x1805290c0L,
                0x180529150L, 0x1805227f0L, 0x180522c40L, 0x180528a30L,
                0x180522d40L, 0x18052cf90L, 0x18050be20L,
                0x18052a7a0L, 0x180525bc0L, 0x18052a850L, 0x18052a9b0L,
                0x18051dab0L, 0x18051c840L, 0x1805248e0L, 0x1805249e0L, 0x1805243d0L, 0x1805285f0L,
                0x1805247e0L, 0x1805246e0L,
                0x180528f90L, 0x180528b40L, 0x180528ba0L, 0x18052aea0L, 0x18052a9b0L,
                0x180528880L, 0x180528b70L, 0x180528ab0L, 0x180528bd0L,
                0x18052c840L, 0x18052c8a0L, 0x18052c900L, 0x18052c960L,
                0x18052d040L, 0x18052d140L, 0x18052d1c0L, 0x18052d240L,
                0x180524bf0L, 0x180528910L, 0x1805289a0L, 0x180528ae0L,
                0x180528a30L, 0x180528bd0L, 0x180528ab0L, 0x180528b70L,
                0x180528f90L, 0x1805271d0L, 0x180529030L, 0x180522f80L,
                0x180525620L, 0x1805258b0L, 0x1805224e0L, 0x18051c840L,
                0x180528020L, 0x180528190L, 0x1805280c0L, 0x180527f50L,
                0x180527eb0L, 0x1805286d0L, 0x180528760L, 0x1805287f0L,
                0x180528310L, 0x1805283f0L, 0x1805285f0L, 0x1805285b0L,
                0x1805295d0L, 0x1805299a0L, 0x1805296e0L, 0x180529a20L,
                0x18052ab60L, 0x18052ad00L, 0x180525a60L, 0x180525a70L,
                0x180525a80L, 0x180525a90L, 0x180525a50L, 0x180524140L
            };

            dumpMemory(0x1805cb3b0L, 0x100); // IRGBDFrame vtable
            dumpMemory(0x1805ce728L, 0x180); // RGBDFrame vtable
            dumpMemory(0x1805ce700L, 0x40);  // nearby RTTI/vtable metadata
            dumpMemory(0x1805cf000L, 0x240); // nearby wrapper/accessor RTTI and vtables candidates
            dumpMemory(0x1805cf400L, 0x180); // nearby type metadata candidates
            dumpMemory(0x1805cf1a8L, 0x100); // RAMAccessor<Image<unsigned_char,1>> object vtable
            dumpMemory(0x1805cf020L, 0x240); // nearby polymorphic accessor vtable candidates
            dumpMemory(0x1805cf228L, 0x80); // shared control-block vtable (not object vtable)
            dumpMemory(0x1805cf400L, 0x180); // alternate accessor/type vtable family
            dumpXrefsToAddress(0x1805cf000L);
            dumpXrefsToAddress(0x1805cf110L);
            dumpXrefsToAddress(0x1805cf148L);
            dumpXrefsToAddress(0x1805cf1a8L);
            dumpXrefsToAddress(0x1805cf400L);
            dumpXrefsToAddress(0x180528f90L);
            dumpXrefsToAddress(0x180525620L);
            dumpXrefsToAddress(0x1805258b0L);
            dumpXrefsToAddress(0x180528020L);
            dumpXrefsToAddress(0x180528190L);
            dumpXrefsToAddress(0x1805280c0L);
            dumpXrefsToAddress(0x1805cf1a8L);
            dumpXrefsToAddress(0x1805cf020L);
            dumpXrefsToAddress(0x1805cf228L);
            dumpXrefsToAddress(0x180524bf0L);
            dumpXrefsToAddress(0x180528f90L);
            long[] sensorLineageSeeds = {
                0x1804fef70L, 0x1804fee90L, 0x180503a10L, 0x180510d40L,
                0x180519350L, 0x1805193f0L, 0x1805198a0L, 0x180506d10L,
                0x18050b770L, 0x18050f680L, 0x18050f000L,
                0x180516ee0L, 0x180509550L, 0x180509370L,
                0x180509460L, 0x180522f80L, 0x180515030L,
                0x180529030L, 0x1805271d0L
            };
            dumpCallerLineage(sensorLineageSeeds, 180, 160);

            LinkedHashSet<Function> callerSet = new LinkedHashSet<Function>();
            p("\n===== V48 ROOT XREF DISCOVERY BEGIN =====");
            for (long ea : roots) {
                Address a = toAddr(ea);
                Function f = functionAt(a);
                p("ROOT " + a + " function=" + (f == null ? "<none>" : f.getName()));
                if (f == null) continue;
                ReferenceIterator refs = currentProgram.getReferenceManager().getReferencesTo(f.getEntryPoint());
                int count = 0;
                while (refs.hasNext() && count < 400) {
                    Reference r = refs.next();
                    Function caller = currentProgram.getFunctionManager().getFunctionContaining(r.getFromAddress());
                    p("  XREF " + r.getFromAddress() + " type=" + r.getReferenceType()
                        + " caller=" + (caller == null ? "<none>" : caller.getName() + " @ " + caller.getEntryPoint()));
                    if (caller != null && caller != f) callerSet.add(caller);
                    count++;
                }
                p("  XREF_COUNT=" + count);
            }
            callerSet.addAll(lineageFunctions);
            p("LINEAGE_CALLER_FUNCTIONS_ADDED=" + lineageFunctions.size());
            p("UNIQUE_CALLER_FUNCTIONS=" + callerSet.size());
            p("===== V48 ROOT XREF DISCOVERY END =====");

            // Inventory names that may expose concrete frame/accessor implementations or source producers; V48 adds IRGBDFrame ctor/dtor and wrapper copy/install helpers.
            p("\n===== V48 NAME INVENTORY BEGIN =====");
            FunctionIterator all = currentProgram.getFunctionManager().getFunctions(true);
            int named = 0;
            while (all.hasNext()) {
                Function f = all.next();
                String n = f.getName().toLowerCase();
                if (n.matches(".*(accessor|ram|frame|image|infra|\\bir\\b|source|stream|sensor|buffer|depth|color|rgb|copy|convert|capture|update|setdata|getdata).*")) {
                    p(f.getEntryPoint() + " " + f.getName() + " " + f.getSignature());
                    named++;
                }
            }
            p("NAME_MATCH_COUNT=" + named);
            p("===== V48 NAME INVENTORY END =====");

            for (long ea : roots) {
                if (monitor.isCancelled()) break;
                dumpFunction(functionAt(toAddr(ea)), 1800);
            }
            int callerCount = 0;
            for (Function f : callerSet) {
                if (monitor.isCancelled() || callerCount >= 140) break;
                dumpFunction(f, 1800);
                callerCount++;
            }
            p("CALLER_FUNCTIONS_DUMPED=" + callerCount);
            p("===== V48 COMPLETE =====");
        } finally {
            if (out != null) { out.flush(); out.close(); }
            if (decompiler != null) decompiler.dispose();
        }
        println("V48 export saved to: " + target.getAbsolutePath());
    }
}
