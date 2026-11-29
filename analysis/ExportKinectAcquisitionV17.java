// ExportKinectAcquisitionV17.java
// Dumps fixed address windows even when Ghidra has not defined functions there.
import ghidra.app.script.GhidraScript;
import ghidra.app.cmd.disassemble.DisassembleCommand;
import ghidra.app.cmd.function.CreateFunctionCmd;
import ghidra.program.model.address.*;
import ghidra.program.model.listing.*;
import ghidra.program.model.symbol.*;
import java.util.*;

public class ExportKinectAcquisitionV17 extends GhidraScript {
    private void dumpWindow(long start, long end, String label) throws Exception {
        Address a=toAddr(start), z=toAddr(end);
        println("\n===== WINDOW "+label+" ["+a+" - "+z+"] =====");
        Function f=currentProgram.getFunctionManager().getFunctionAt(a);
        if(f==null) f=currentProgram.getFunctionManager().getFunctionContaining(a);
        println("Before: "+(f==null?"<no containing function>":f.getName()+" @ "+f.getEntryPoint()));
        DisassembleCommand dc=new DisassembleCommand(a,null,true);
        dc.applyTo(currentProgram,monitor);
        f=currentProgram.getFunctionManager().getFunctionAt(a);
        if(f==null) {
            CreateFunctionCmd fc=new CreateFunctionCmd(a);
            fc.applyTo(currentProgram,monitor);
            f=currentProgram.getFunctionManager().getFunctionAt(a);
        }
        println("After: "+(f==null?"<no function at start>":f.getName()+" @ "+f.getEntryPoint()));
        AddressSet set=new AddressSet(a,z);
        InstructionIterator it=currentProgram.getListing().getInstructions(set,true);
        int n=0;
        while(it.hasNext() && n++<700) {
            Instruction ins=it.next();
            Function owner=currentProgram.getFunctionManager().getFunctionContaining(ins.getAddress());
            println(ins.getAddress()+"  "+ins+"  ["+(owner==null?"no-func":owner.getName())+"]");
            for(Reference r:ins.getReferencesFrom()) {
                Function target=currentProgram.getFunctionManager().getFunctionAt(r.getToAddress());
                Symbol sym=currentProgram.getSymbolTable().getPrimarySymbol(r.getToAddress());
                if(target!=null) println("    -> "+target.getName()+" @ "+target.getEntryPoint()+" "+r.getReferenceType());
                else if(sym!=null) println("    -> "+sym.getName()+" @ "+r.getToAddress()+" "+r.getReferenceType());
                else println("    -> "+r.getToAddress()+" "+r.getReferenceType());
            }
        }
        println("Instructions dumped="+(n-1));
        println("-- REFERENCES TO WINDOW START --");
        ReferenceIterator ri=currentProgram.getReferenceManager().getReferencesTo(a);
        int k=0;
        while(ri.hasNext() && k++<200) {
            Reference r=ri.next();
            Function caller=currentProgram.getFunctionManager().getFunctionContaining(r.getFromAddress());
            println("FROM "+r.getFromAddress()+" caller="+(caller==null?"<none>":caller.getName()+" @ "+caller.getEntryPoint()));
        }
    }

    @Override public void run() throws Exception {
        println("Program: "+currentProgram.getName());
        if(!currentProgram.getName().toLowerCase().contains("mskinect"))
            println("WARNING: open fs-1_MSKinectSensorPlugin.dll");
        dumpWindow(0x180510990L,0x180510c20L,"SYNC_ACQUISITION");
        dumpWindow(0x180510d40L,0x180511140L,"RGBD_CONVERSION");
        dumpWindow(0x18051a3a0L,0x18051a700L,"DOWNSTREAM_PROCESSING");
        println("\n===== V17 COMPLETE =====");
    }
}