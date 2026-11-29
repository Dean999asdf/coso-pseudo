//@category FaceShift
// V8: inspect thread creation backend, callable wrappers, and synchronization helpers.

import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.Function;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.listing.Listing;
import ghidra.program.model.symbol.Reference;
import ghidra.program.model.symbol.ReferenceIterator;
import ghidra.program.model.symbol.Symbol;
import ghidra.program.model.listing.Data;

public class ExportCommonThreadV8 extends GhidraScript {
    private static final String[] TARGETS = {
        "18000aa40", // called by fs::Thread::start
        "180012840", // callable construction/copy helper
        "180012930", // timed wait helper
        "180012d80", // condition-variable-like helper
        "180012d30", // synchronization cleanup/helper
        "180012d00", // nearby synchronization routine
        "1800135f4", // allocation/deallocation helper
        "180013910", // allocation helper
        "18001371a"  // allocation helper
    };

    private static final String[] SLOTS = {
        "1800192a0", "180019298", "180019290", "180019220",
        "1800192a8", "1800191f0", "180019240", "180019210",
        "1800190f8", "180019218", "180019100", "180019208"
    };

    @Override
    public void run() throws Exception {
        println("=== FS-1_COMMON Thread backend export V8 ===");
        println("Program: " + currentProgram.getName());

        println("\n===== TARGET FUNCTIONS =====");
        for (String s : TARGETS) {
            Address a = toAddr(s);
            println("\n--- TARGET " + a + " ---");
            if (getInstructionAt(a) == null) {
                println("Disassemble: " + disassemble(a));
            }
            Function f = getFunctionAt(a);
            if (f == null) {
                try { f = createFunction(a, null); }
                catch (Exception e) { println("createFunction: " + e.getMessage()); }
            }
            if (f == null) f = getFunctionContaining(a);
            if (f != null) dumpFunction(f, 260);
            else dumpRaw(a, 100);
        }

        println("\n===== IAT / GLOBAL SLOTS =====");
        for (String s : SLOTS) {
            Address a = toAddr(s);
            println("\nSLOT " + a);
            Symbol sym = getSymbolAt(a);
            println("  symbol=" + (sym == null ? "<none>" : sym.getName()));
            Data d = getDataAt(a);
            println("  data=" + (d == null ? "<none>" : d.toString()));
            ReferenceIterator refs = currentProgram.getReferenceManager().getReferencesTo(a);
            int count = 0;
            while (refs.hasNext() && count < 40) {
                Reference r = refs.next();
                println("  XREF " + r.getFromAddress() + " | " + r.getReferenceType());
                count++;
            }
            if (count == 0) println("  XREF <none>");
        }

        println("\n=== V8 export complete ===");
    }

    private void dumpFunction(Function f, int limit) {
        println("FUNCTION " + f.getName() + " @ " + f.getEntryPoint() +
            " body=" + f.getBody());
        dumpRaw(f.getEntryPoint(), limit);
        ReferenceIterator refs = currentProgram.getReferenceManager()
            .getReferencesTo(f.getEntryPoint());
        int count = 0;
        println("XREFS:");
        while (refs.hasNext() && count < 60) {
            Reference r = refs.next();
            println("  " + r.getFromAddress() + " | " + r.getReferenceType());
            count++;
        }
        if (count == 0) println("  <none>");
    }

    private void dumpRaw(Address start, int limit) {
        Listing listing = currentProgram.getListing();
        Instruction ins = listing.getInstructionAt(start);
        if (ins == null) {
            println("  <no instruction at target>");
            return;
        }
        int count = 0;
        while (ins != null && count < limit) {
            println(ins.getAddress() + "  " + ins);
            ins = ins.getNext();
            count++;
        }
        if (count >= limit) println("  ... instruction limit reached");
    }
}
