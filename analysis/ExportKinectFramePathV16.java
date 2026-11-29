// ExportKinectFramePathV16.java
// Focused exporter: force function recovery at acquisition/conversion addresses,
// then export callers/callees and all xrefs to Windows event API IAT slots.
import ghidra.app.script.GhidraScript;
import ghidra.app.cmd.disassemble.DisassembleCommand;
import ghidra.app.cmd.function.CreateFunctionCmd;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.*;
import ghidra.program.model.symbol.*;
import java.util.*;

public class ExportKinectFramePathV16 extends GhidraScript {
    private Set<String> dumped = new HashSet<String>();

    private Function recover(long ea) throws Exception {
        Address a = toAddr(ea);
        Function f = currentProgram.getFunctionManager().getFunctionAt(a);
        if (f == null) f = currentProgram.getFunctionManager().getFunctionContaining(a);
        if (f != null) return f;

        println("RECOVERY attempt @ " + a);
        DisassembleCommand dc = new DisassembleCommand(a, null, true);
        dc.applyTo(currentProgram, monitor);
        f = currentProgram.getFunctionManager().getFunctionAt(a);
        if (f == null) {
            CreateFunctionCmd fc = new CreateFunctionCmd(a);
            fc.applyTo(currentProgram, monitor);
            f = currentProgram.getFunctionManager().getFunctionAt(a);
        }
        println("RECOVERY result: " + (f == null ? "<no function>" : f.getName()+" @ "+f.getEntryPoint()));
        return f;
    }

    private void dump(Function f, String why) throws Exception {
        if (f == null) return;
        String key=f.getEntryPoint().toString();
        if(dumped.contains(key)) return;
        dumped.add(key);

        println("\n===== FUNCTION "+f.getName()+" @ "+f.getEntryPoint()+" ["+why+"] =====");
        println("Signature: "+f.getSignature());
        println("Body: "+f.getBody());
        println("Thunk: "+f.isThunk());
        if(f.isThunk()) {
            Function t=f.getThunkedFunction(false);
            println("Thunk target: "+(t==null?"<null>":t.getName()+" @ "+t.getEntryPoint()));
        }

        InstructionIterator it=currentProgram.getListing().getInstructions(f.getBody(),true);
        int count=0;
        while(it.hasNext() && count++<500) {
            Instruction ins=it.next();
            println(ins.getAddress()+"  "+ins);
            for(Reference r:ins.getReferencesFrom()) {
                Function target=currentProgram.getFunctionManager().getFunctionAt(r.getToAddress());
                Symbol sym=currentProgram.getSymbolTable().getPrimarySymbol(r.getToAddress());
                if(target!=null) println("    TARGET FUNCTION "+target.getName()+" @ "+target.getEntryPoint()+" ["+r.getReferenceType()+"]");
                else if(sym!=null) println("    TARGET SYMBOL "+sym.getName()+" @ "+r.getToAddress()+" ["+r.getReferenceType()+"]");
            }
        }
        if(count>=500) println("TRUNCATED at 500 instructions");

        println("-- INCOMING REFERENCES --");
        ReferenceIterator ri=currentProgram.getReferenceManager().getReferencesTo(f.getEntryPoint());
        int n=0;
        while(ri.hasNext() && n++<150) {
            Reference r=ri.next();
            Function caller=currentProgram.getFunctionManager().getFunctionContaining(r.getFromAddress());
            println("FROM "+r.getFromAddress()+" "+r.getReferenceType()+" caller="+
                (caller==null?"<none>":caller.getName()+" @ "+caller.getEntryPoint()));
        }
    }

    private void dumpXrefs(long ea, String label) throws Exception {
        Address a=toAddr(ea);
        println("\n===== XREFS "+label+" @ "+a+" =====");
        ReferenceIterator ri=currentProgram.getReferenceManager().getReferencesTo(a);
        int n=0;
        while(ri.hasNext() && n++<250) {
            Reference r=ri.next();
            Function caller=currentProgram.getFunctionManager().getFunctionContaining(r.getFromAddress());
            println("FROM "+r.getFromAddress()+" "+r.getReferenceType()+" caller="+
                (caller==null?"<none>":caller.getName()+" @ "+caller.getEntryPoint()));
            if(caller!=null) dump(caller,"caller of "+label);
        }
        if(n==0) println("<no references>");
    }

    private void dumpSymbolRefs(String[] names) throws Exception {
        println("\n===== EVENT API SYMBOLS AND XREFS =====");
        SymbolIterator si=currentProgram.getSymbolTable().getAllSymbols(true);
        while(si.hasNext()) {
            Symbol s=si.next();
            String nm=s.getName();
            boolean match=false;
            for(String q:names) if(nm.toLowerCase().contains(q.toLowerCase())) { match=true; break; }
            if(!match) continue;
            println("\nSYMBOL "+nm+" @ "+s.getAddress()+" type="+s.getSymbolType()+" source="+s.getSource());
            ReferenceIterator ri=currentProgram.getReferenceManager().getReferencesTo(s.getAddress());
            int n=0;
            while(ri.hasNext() && n++<200) {
                Reference r=ri.next();
                Function caller=currentProgram.getFunctionManager().getFunctionContaining(r.getFromAddress());
                println("  FROM "+r.getFromAddress()+" "+r.getReferenceType()+" caller="+
                    (caller==null?"<none>":caller.getName()+" @ "+caller.getEntryPoint()));
                if(caller!=null) dump(caller,"uses "+nm);
            }
        }
    }

    @Override public void run() throws Exception {
        println("Program: "+currentProgram.getName());
        if(!currentProgram.getName().toLowerCase().contains("mskinect"))
            println("WARNING: Open fs-1_MSKinectSensorPlugin.dll, not fs-1_common.dll.");

        long[] targets={
            0x180510990L, // synchronized acquisition
            0x180510d40L, // RGB-D frame conversion
            0x18051a3a0L, // downstream processing
            0x18051c4c0L, // SensorDriver ctor
            0x18051bf60L, // worker ctor
            0x18051d7e0L, // worker loop
            0x18051d990L, // worker wrapper
            0x18051c600L, // worker cleanup
            0x18051c7b0L  // SensorDriver dtor
        };
        for(long ea:targets) {
            if(monitor.isCancelled()) break;
            Function f=recover(ea);
            dump(f,"target address");
        }

        // Known IAT slots from V15 inventory. Export references even if Ghidra
        // names only the PTR_ symbol rather than the imported function.
        long[] eventSlots={
            0x1805c9018L, // ResetEvent
            0x1805c9020L, // SetEvent
            0x1805c9028L, // OpenEventA
            0x1805c9030L, // CreateEventA
            0x1805c9108L, // CreateEventW
            0x1805c9110L  // WaitForSingleObject
        };
        String[] eventNames={"ResetEvent","SetEvent","OpenEventA","CreateEventA","CreateEventW","WaitForSingleObject"};
        for(int i=0;i<eventSlots.length;i++) dumpXrefs(eventSlots[i],eventNames[i]);

        dumpSymbolRefs(new String[]{"ResetEvent","SetEvent","OpenEventA","CreateEventA","CreateEventW","WaitForSingleObject"});
        println("\n===== V16 COMPLETE; functions dumped="+dumped.size()+" =====");
    }
}