// ExportThreadLifecycleV14.java
// Trace shared worker ownership, launch and shutdown around the V13 findings.
import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.*;
import ghidra.program.model.symbol.*;

public class ExportThreadLifecycleV14 extends GhidraScript {
    private void dump(long ea) throws Exception {
        Address a = toAddr(ea);
        Function f = currentProgram.getFunctionManager().getFunctionAt(a);
        if (f == null) f = currentProgram.getFunctionManager().getFunctionContaining(a);
        println("\n===== " + a + " =====");
        if (f == null) { println("NO FUNCTION"); return; }
        println(f.getName()+" @ "+f.getEntryPoint()+" sig="+f.getSignature()+" body="+f.getBody());
        InstructionIterator it = currentProgram.getListing().getInstructions(f.getBody(), true);
        int n=0;
        while(it.hasNext() && n++<500) {
            Instruction ins=it.next();
            println(ins.getAddress()+"  "+ins);
            for(Reference r: ins.getReferencesFrom()) {
                Function tf=currentProgram.getFunctionManager().getFunctionAt(r.getToAddress());
                Symbol sy=currentProgram.getSymbolTable().getPrimarySymbol(r.getToAddress());
                println("   -> "+r.getReferenceType()+" "+r.getToAddress()
                    +(tf==null?"":" FUNCTION "+tf.getName()+" @ "+tf.getEntryPoint())
                    +(sy==null?"":" SYMBOL "+sy.getName()));
            }
        }
        println("-- XREFS --");
        ReferenceIterator ri=currentProgram.getReferenceManager().getReferencesTo(f.getEntryPoint());
        int x=0;
        while(ri.hasNext() && x++<150) {
            Reference r=ri.next();
            Function caller=currentProgram.getFunctionManager().getFunctionContaining(r.getFromAddress());
            println(r.getFromAddress()+" "+r.getReferenceType()+" caller="+(caller==null?"<none>":caller.getName()+" @ "+caller.getEntryPoint()));
        }
    }
    @Override public void run() throws Exception {
        println("Program: "+currentProgram.getName());
        long[] addrs={
            0x18000b5f0L, 0x18000b7c0L, 0x18000b7c9L,
            0x18000b890L, 0x18000b8c0L, 0x18000b910L,
            0x180012c60L, 0x180012c10L, 0x180012a90L,
            0x180012e80L, 0x180012ef0L, 0x180013000L,
            0x18001af40L, 0x18001af00L, 0x18001af18L
        };
        for(long ea:addrs) { if(monitor.isCancelled()) break; dump(ea); }
        println("\n===== V14 COMPLETE =====");
    }
}