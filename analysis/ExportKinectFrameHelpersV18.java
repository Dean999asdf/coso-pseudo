// ExportKinectFrameHelpersV18.java
// Targeted follow-up for RGB-D frame assembly and conversion helpers.
import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.*;
import ghidra.program.model.listing.*;
import ghidra.program.model.symbol.*;
import java.util.*;

public class ExportKinectFrameHelpersV18 extends GhidraScript {
    private Set<String> done=new HashSet<String>();

    private void dumpFunction(long ea) throws Exception {
        Address a=toAddr(ea);
        Function f=currentProgram.getFunctionManager().getFunctionAt(a);
        if(f==null) f=currentProgram.getFunctionManager().getFunctionContaining(a);
        println("\n===== FUNCTION @ "+a+" =====");
        if(f==null) { println("<no function>"); return; }
        String key=f.getEntryPoint().toString();
        if(done.contains(key)) { println("<already dumped "+f.getName()+">"); return; }
        done.add(key);
        println(f.getName()+" "+f.getSignature()+" body="+f.getBody());
        InstructionIterator it=currentProgram.getListing().getInstructions(f.getBody(),true);
        int n=0;
        while(it.hasNext() && n++<500) {
            Instruction ins=it.next();
            println(ins.getAddress()+"  "+ins);
            for(Reference r:ins.getReferencesFrom()) {
                Function t=currentProgram.getFunctionManager().getFunctionAt(r.getToAddress());
                Symbol s=currentProgram.getSymbolTable().getPrimarySymbol(r.getToAddress());
                if(t!=null) println("    -> "+t.getName()+" @ "+t.getEntryPoint()+" "+r.getReferenceType());
                else if(s!=null) println("    -> "+s.getName()+" @ "+r.getToAddress()+" "+r.getReferenceType());
            }
        }
        println("instructions="+(n-1));
        ReferenceIterator ri=currentProgram.getReferenceManager().getReferencesTo(f.getEntryPoint());
        int k=0;
        while(ri.hasNext() && k++<100) {
            Reference r=ri.next();
            Function caller=currentProgram.getFunctionManager().getFunctionContaining(r.getFromAddress());
            println("    XREF "+r.getFromAddress()+" caller="+(caller==null?"<none>":caller.getName()+" @ "+caller.getEntryPoint()));
        }
    }

    private void dumpRange(long start,long end,String label) throws Exception {
        println("\n===== RANGE "+label+" =====");
        AddressSet set=new AddressSet(toAddr(start),toAddr(end));
        InstructionIterator it=currentProgram.getListing().getInstructions(set,true);
        int n=0;
        while(it.hasNext() && n++<300) {
            Instruction ins=it.next();
            println(ins.getAddress()+"  "+ins);
            for(Reference r:ins.getReferencesFrom()) {
                Function t=currentProgram.getFunctionManager().getFunctionAt(r.getToAddress());
                Symbol s=currentProgram.getSymbolTable().getPrimarySymbol(r.getToAddress());
                if(t!=null) println("    -> "+t.getName()+" @ "+t.getEntryPoint()+" "+r.getReferenceType());
                else if(s!=null) println("    -> "+s.getName()+" @ "+r.getToAddress()+" "+r.getReferenceType());
            }
        }
        println("instructions="+(n-1));
    }

    @Override public void run() throws Exception {
        println("Program: "+currentProgram.getName());
        if(!currentProgram.getName().toLowerCase().contains("mskinect"))
            println("WARNING: open fs-1_MSKinectSensorPlugin.dll");

        dumpRange(0x180511140L,0x1805111c0L,"RGBD_CONVERSION_TAIL");
        long[] funcs={
            0x180509550L, // frame/interface acquisition
            0x180519350L, // stream/frame selector
            0x1805193f0L, // depth-related frame accessor
            0x1805198a0L, // color-related frame accessor
            0x180509460L, // depth destination setup
            0x180509370L, // color destination setup
            0x18050fb20L, // helper initialization/configuration
            0x180524140L, // attach depth image
            0x180524190L, // finalize depth image
            0x1805259f0L, // attach color image
            0x180525a80L, // finalize color image
            0x180525a40L  // frame metadata/setup
        };
        for(long ea:funcs) dumpFunction(ea);
        println("\n===== V18 COMPLETE; functions="+done.size()+" =====");
    }
}