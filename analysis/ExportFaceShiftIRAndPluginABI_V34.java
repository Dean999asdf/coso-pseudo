// ExportFaceShiftIRAndPluginABI_V34.java
// Consolidated follow-up to V32: inspect Qt plugin entrypoints, plugin metadata strings,
// and concrete vtable/function targets used by the unresolved middle source accessor.
// Run in Ghidra Script Manager with fs-1_MSKinectSensorPlugin.dll open.

import ghidra.app.script.GhidraScript;
import ghidra.app.decompiler.*;
import ghidra.program.model.address.*;
import ghidra.program.model.data.*;
import ghidra.program.model.listing.*;
import ghidra.program.model.symbol.*;
import java.io.*;
import java.util.*;

public class ExportFaceShiftIRAndPluginABI_V34 extends GhidraScript {
    private DecompInterface dec;
    private PrintWriter out;
    private Set<String> dumped = new HashSet<String>();
    private LinkedHashSet<Function> targets = new LinkedHashSet<Function>();
    private void p(String s) { out.println(s); }

    private Function at(Address a) {
        Function f=currentProgram.getFunctionManager().getFunctionAt(a);
        if(f==null) f=currentProgram.getFunctionManager().getFunctionContaining(a);
        return f;
    }

    private void dumpFunction(Function f, int limit) throws Exception {
        if(f==null || !dumped.add(f.getEntryPoint().toString())) return;
        p("\n===== V34 FUNCTION "+f.getEntryPoint()+" BEGIN =====");
        p("NAME="+f.getName()+" SIGNATURE="+f.getSignature()+" BODY="+f.getBody());
        DecompileResults d=dec.decompileFunction(f,300,monitor);
        if(d!=null && d.decompileCompleted() && d.getDecompiledFunction()!=null) {
            p("--- DECOMPILED C ---"); p(d.getDecompiledFunction().getC());
        } else p("--- DECOMPILATION ERROR "+(d==null?"null":d.getErrorMessage())+" ---");
        p("--- LISTING ---");
        InstructionIterator it=currentProgram.getListing().getInstructions(f.getBody(),true);
        int n=0;
        while(it.hasNext() && n<limit) {
            Instruction ins=it.next(); p(ins.getAddress()+" "+ins);
            for(Reference r:ins.getReferencesFrom()) {
                Function t=at(r.getToAddress());
                if(t!=null) p("  REF_FUNCTION "+t.getEntryPoint()+" "+t.getName());
            }
            n++;
        }
        p("LISTING_COUNT="+n+(it.hasNext()?" TRUNCATED":" COMPLETE"));
        p("--- ENTRY XREFS ---");
        ReferenceIterator ri=currentProgram.getReferenceManager().getReferencesTo(f.getEntryPoint());
        int x=0; while(ri.hasNext() && x<200) {
            Reference r=ri.next(); Function c=currentProgram.getFunctionManager().getFunctionContaining(r.getFromAddress());
            p(r.getFromAddress()+" "+r.getReferenceType()+" caller="+(c==null?"<none>":c.getEntryPoint()+" "+c.getName())); x++;
        }
        p("XREF_COUNT="+x);
        p("===== V34 FUNCTION "+f.getEntryPoint()+" END =====");
        out.flush();
    }

    private void inspectRegion(long ea, int before, int after) {
        Address center=toAddr(ea), start=center.subtract(before), end=center.add(after);
        p("\n===== V34 DATA REGION "+center+" BEGIN =====");
        p("RANGE="+start+".."+end);
        Listing listing=currentProgram.getListing();
        CodeUnitIterator it=listing.getCodeUnits(start,true);
        int count=0;
        while(it.hasNext() && count<500) {
            CodeUnit cu=it.next();
            if(cu.getAddress().compareTo(end)>0) break;
            String val="";
            String typeName=cu.getClass().getSimpleName();
            if(cu instanceof Data) {
                Data data=(Data)cu;
                typeName=data.getDataType().getName();
                Object v=data.getValue();
                val=" VALUE="+(v==null?"null":v.toString());
                if(v instanceof Address) {
                    Function f=at((Address)v);
                    if(f!=null) { p("POINTER_TARGET_FUNCTION "+f.getEntryPoint()+" "+f.getName()); targets.add(f); }
                }
            }
            p(cu.getAddress()+" "+typeName+val);
            ReferenceIterator refs=currentProgram.getReferenceManager().getReferencesTo(cu.getAddress());
            int x=0;
            while(refs.hasNext() && x<30) {
                Reference r=refs.next(); Function f=currentProgram.getFunctionManager().getFunctionContaining(r.getFromAddress());
                p("  XREF "+r.getFromAddress()+" caller="+(f==null?"<none>":f.getEntryPoint()+" "+f.getName()));
                x++;
            }
            count++;
        }
        p("CODE_UNITS="+count);
        p("===== V34 DATA REGION "+center+" END =====");
    }

    @Override public void run() throws Exception {
        File file=askFile("Save unified V34 Qt and vtable export","Save");
        if(file==null) return;
        dec=new DecompInterface(); dec.openProgram(currentProgram);
        try {
            out=new PrintWriter(new BufferedWriter(new FileWriter(file,false)));
            p("===== V34 START program="+currentProgram.getName()+" =====");
            long[] entries={0x1804ffbd0L,0x1804ffc50L,
                0x180513390L,0x180513500L,0x1805137e0L,0x180513920L,
                0x180515030L,0x180515bc0L,0x180515b30L,
                0x180516ee0L,0x180516ad0L,0x180516c20L,0x180516610L,
                0x180521ee0L,0x180522f80L,0x18051a3a0L};
            for(long ea:entries) {
                Function f=at(toAddr(ea));
                p("QT_ENTRY "+toAddr(ea)+" "+(f==null?"<no function>":f.getName()));
                if(f!=null) targets.add(f);
            }

            // V32 references to accessor/template vtables and source-side virtual dispatch structures.
            long[] regions={0x1805c9b70L,0x1805c9bd0L,0x1805cbc60L,0x1805cbc80L,
                            0x1805c9bf8L,0x1805ccff0L,0x1805cbb40L,
                            0x180661480L,0x180661570L,0x180661750L,0x1806617c8L,
                            0x1806619a8L,0x180617338L,0x1806177f8L,0x1806169c4L,
                            0x1806169d4L,0x180617270L,0x1806172f8L};
            for(long ea:regions) inspectRegion(ea,0x30,0x70);

            // Search string/data labels for plugin/interface metadata clues.
            p("\n===== V34 PLUGIN STRING SEARCH BEGIN =====");
            String[] needles={"faceshift","sensor","kinect","plugin","qt_plugin","iid","interface","camera","depth","infrared"};
            DataIterator data=currentProgram.getListing().getDefinedData(true);
            int hits=0;
            while(data.hasNext() && hits<1000) {
                Data d=data.next(); Object v=d.getValue();
                if(v==null) continue;
                String value=v.toString(); String lower=value.toLowerCase();
                boolean match=false;
                for(String needle:needles) if(lower.contains(needle)) { match=true; break; }
                if(match) {
                    p(d.getAddress()+" "+d.getDataType().getName()+" "+value);
                    ReferenceIterator refs=currentProgram.getReferenceManager().getReferencesTo(d.getAddress());
                    int x=0;
                    while(refs.hasNext() && x<20) {
                        Reference r=refs.next(); Function f=currentProgram.getFunctionManager().getFunctionContaining(r.getFromAddress());
                        p("  STRING_XREF "+r.getFromAddress()+" caller="+(f==null?"<none>":f.getEntryPoint()+" "+f.getName()));
                        if(f!=null) targets.add(f);
                        x++;
                    }
                    hits++;
                }
            }
            p("PLUGIN_STRING_HITS="+hits);
            p("===== V34 PLUGIN STRING SEARCH END =====");

            // Include direct references to Qt entrypoints and function targets recovered from vtable regions.
            for(long ea:entries) {
                ReferenceIterator refs=currentProgram.getReferenceManager().getReferencesTo(toAddr(ea));
                int n=0; while(refs.hasNext() && n<100) {
                    Reference r=refs.next(); Function f=currentProgram.getFunctionManager().getFunctionContaining(r.getFromAddress());
                    if(f!=null) targets.add(f); n++;
                }
            }
            p("\nV34_FUNCTION_TARGET_COUNT="+targets.size());
            int dumpedCount=0;
            for(Function f:targets) {
                if(monitor.isCancelled() || dumpedCount>=100) break;
                dumpFunction(f,1800); dumpedCount++;
            }
            p("V34_FUNCTIONS_DUMPED="+dumpedCount);
            p("===== V34 COMPLETE =====");
        } finally {
            if(out!=null){out.flush();out.close();}
            if(dec!=null)dec.dispose();
        }
        println("V34 export saved to "+file.getAbsolutePath());
    }
}
