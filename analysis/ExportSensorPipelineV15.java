// ExportSensorPipelineV15.java
// One-pass export of the known MS Kinect sensor pipeline, lifecycle and adjacent callees/callers.
import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.*;
import ghidra.program.model.symbol.*;
import java.util.*;

public class ExportSensorPipelineV15 extends GhidraScript {
    private Set<String> dumped = new HashSet<String>();

    private Function functionAt(long ea) {
        Address a = toAddr(ea);
        Function f = currentProgram.getFunctionManager().getFunctionAt(a);
        if (f == null) f = currentProgram.getFunctionManager().getFunctionContaining(a);
        return f;
    }

    private void dumpFunction(Function f, String reason) throws Exception {
        if (f == null || dumped.contains(f.getEntryPoint().toString())) return;
        dumped.add(f.getEntryPoint().toString());
        println("\n===== FUNCTION " + f.getName() + " @ " + f.getEntryPoint() + " [" + reason + "] =====");
        println("Signature: " + f.getSignature());
        println("Body: " + f.getBody());
        println("Thunk: " + f.isThunk());
        if (f.isThunk()) {
            Function t = f.getThunkedFunction(false);
            println("Thunk target: " + (t == null ? "<null>" : t.getName()+" @ "+t.getEntryPoint()));
        }
        InstructionIterator it = currentProgram.getListing().getInstructions(f.getBody(), true);
        int n=0;
        while(it.hasNext() && n++<350) {
            Instruction ins=it.next();
            println(ins.getAddress()+"  "+ins);
            for(Reference r: ins.getReferencesFrom()) {
                Function tf=currentProgram.getFunctionManager().getFunctionAt(r.getToAddress());
                Symbol sy=currentProgram.getSymbolTable().getPrimarySymbol(r.getToAddress());
                if(tf!=null) println("    CALL/REF FUNCTION "+tf.getName()+" @ "+tf.getEntryPoint()+" ["+r.getReferenceType()+"]");
                else if(sy!=null && (sy.getSymbolType()==SymbolType.FUNCTION || sy.getSymbolType()==SymbolType.LABEL))
                    println("    REF SYMBOL "+sy.getName()+" @ "+r.getToAddress()+" ["+r.getReferenceType()+"]");
            }
        }
        if(n>=350) println("TRUNCATED after 350 instructions");
        println("-- INCOMING REFERENCES --");
        ReferenceIterator ri=currentProgram.getReferenceManager().getReferencesTo(f.getEntryPoint());
        int x=0;
        while(ri.hasNext() && x++<100) {
            Reference r=ri.next();
            Function caller=currentProgram.getFunctionManager().getFunctionContaining(r.getFromAddress());
            println("FROM "+r.getFromAddress()+" "+r.getReferenceType()+" caller="+
                (caller==null?"<none>":caller.getName()+" @ "+caller.getEntryPoint()));
        }
    }

    private void dumpNamedImports() {
        println("\n===== SENSOR / THREAD / STREAM IMPORTS =====");
        SymbolIterator si=currentProgram.getSymbolTable().getAllSymbols(true);
        while(si.hasNext()) {
            Symbol s=si.next();
            String name=s.getName().toLowerCase();
            if(name.contains("kinect") || name.contains("sensor") || name.contains("depth") ||
               name.contains("color") || name.contains("stream") || name.contains("thread") ||
               name.contains("event") || name.contains("wait") || name.contains("mutex") ||
               name.contains("signal") || name.contains("image") || name.contains("frame") ||
               name.contains("memory") || name.contains("buffer")) {
                println(s.getName()+" @ "+s.getAddress()+" type="+s.getSymbolType()+" source="+s.getSource());
            }
        }
    }

    @Override public void run() throws Exception {
        println("Program: "+currentProgram.getName());
        if(!currentProgram.getName().toLowerCase().contains("mskinect")) {
            println("WARNING: expected fs-1_MSKinectSensorPlugin.dll; current program may be the wrong DLL.");
        }
        long[] core = {
            0x180510990L, // synchronized acquisition
            0x180510d40L, // RGB-D frame conversion
            0x18051a3a0L, // downstream processing
            0x18051c4c0L, // SensorDriver constructor
            0x18051bf60L, // worker constructor
            0x18051c1d0L, // worker state/signals init
            0x18051c600L, // worker cleanup
            0x18051c7b0L, // SensorDriver destructor
            0x18051d7e0L, // worker loop
            0x18051d990L, // worker virtual wrapper
            0x18051d500L, // periodic dispatch
            0x18051d9a0L, // state getter
            0x18051dab0L  // state/count helper
        };
        for(long ea:core) {
            if(monitor.isCancelled()) break;
            dumpFunction(functionAt(ea),"known pipeline/lifecycle address");
        }
        dumpNamedImports();
        println("\n===== V15 COMPLETE; unique functions dumped="+dumped.size()+" =====");
    }
}