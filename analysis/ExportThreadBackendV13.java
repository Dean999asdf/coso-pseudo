// ExportThreadBackendV13.java
// Focused dump of fs::Thread creation backend and its callers/helpers.
import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.*;
import ghidra.program.model.symbol.*;
import ghidra.program.model.mem.MemoryAccessException;
import java.util.*;

public class ExportThreadBackendV13 extends GhidraScript {
    private void dumpFunction(long ea) {
        Address a = toAddr(ea);
        Function f = currentProgram.getFunctionManager().getFunctionAt(a);
        if (f == null) f = currentProgram.getFunctionManager().getFunctionContaining(a);
        println("\n===== REQUESTED " + a + " =====");
        if (f == null) {
            println("NO FUNCTION at/containing address");
            Instruction ins = currentProgram.getListing().getInstructionAt(a);
            if (ins != null) println(ins.toString());
            return;
        }
        println("Function: " + f.getName() + " entry=" + f.getEntryPoint());
        println("Signature: " + f.getSignature());
        println("Body: " + f.getBody());
        println("Thunk: " + f.isThunk());
        if (f.isThunk()) {
            Function t = f.getThunkedFunction(false);
            println("Thunk target: " + (t == null ? "<null>" : t.getName()+" @ "+t.getEntryPoint()));
        }
        InstructionIterator it = currentProgram.getListing().getInstructions(f.getBody(), true);
        int count = 0;
        while (it.hasNext() && count++ < 600) {
            Instruction ins = it.next();
            println(ins.getAddress() + "  " + ins);
            Reference[] refs = ins.getReferencesFrom();
            for (Reference r : refs) {
                println("    REF " + r.getReferenceType() + " -> " + r.getToAddress());
                Function tf = currentProgram.getFunctionManager().getFunctionAt(r.getToAddress());
                if (tf != null) println("      TARGET_FUNCTION " + tf.getName() + " @ " + tf.getEntryPoint());
                Symbol s = currentProgram.getSymbolTable().getPrimarySymbol(r.getToAddress());
                if (s != null) println("      TARGET_SYMBOL " + s.getName() + " [" + s.getSymbolType() + "]");
            }
        }
        if (count >= 600) println("TRUNCATED at 600 instructions");
        println("-- INCOMING REFERENCES --");
        ReferenceIterator ri = currentProgram.getReferenceManager().getReferencesTo(f.getEntryPoint());
        int n = 0;
        while (ri.hasNext() && n++ < 200) {
            Reference r = ri.next();
            Function caller = currentProgram.getFunctionManager().getFunctionContaining(r.getFromAddress());
            println("FROM " + r.getFromAddress() + " type=" + r.getReferenceType()
                + " caller=" + (caller == null ? "<none>" : caller.getName()+" @ "+caller.getEntryPoint()));
        }
    }

    @Override
    public void run() throws Exception {
        println("Program: " + currentProgram.getName());
        long[] targets = {
            0x18000aa40L, // backend called by fs::Thread::start
            0x18000a5c0L, // caller of Thread::start
            0x18000a626L, // callsite into start
            0x18000ac00L, // caller of Thread::wait
            0x18000ac28L, // wait callsite
            0x18000ac30L, // nearby helper
            0x18000a750L, // pooled allocator
            0x18000a790L, // pooled allocator worker
            0x18000ab30L, // possible thread helper
            0x18000b900L  // cancel-sleep caller
        };
        for (long ea : targets) {
            if (monitor.isCancelled()) break;
            dumpFunction(ea);
        }
        println("\n===== V13 COMPLETE =====");
    }
}