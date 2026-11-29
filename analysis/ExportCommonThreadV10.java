//@category FaceShift
// V10 fixed: focused disassembly of fs::Thread creation backend and callers.

import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.Function;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.listing.Listing;
import ghidra.program.model.symbol.Reference;
import ghidra.program.model.symbol.ReferenceIterator;
import ghidra.program.model.symbol.Symbol;
import ghidra.program.model.symbol.SymbolIterator;

public class ExportCommonThreadV10 extends GhidraScript {
    private static final String[] TARGETS = {
        "18000aa40", "18000b7c9", "180012fa5",
        "18000a626", "18000ac28",
        "180012930", "180012d30", "180012d80",
        "180012e20", "180012ef0", "180013000"
    };

    @Override
    public void run() throws Exception {
        println("=== FS-1_COMMON thread backend V10 (fixed) ===");
        println("Program: " + currentProgram.getName());
        println("Image base: " + currentProgram.getImageBase());

        for (String s : TARGETS) {
            Address a = toAddr(s);
            println("\n===== ADDRESS " + a + " =====");
            Function f = getFunctionAt(a);
            if (f == null) f = getFunctionContaining(a);
            if (f == null) {
                println("No function; attempting disassembly at exact address.");
                disassemble(a);
                try { f = createFunction(a, null); }
                catch (Exception e) { println("createFunction: " + e.getMessage()); }
            }
            if (f != null) {
                println("FUNCTION " + f.getName() + " entry=" + f.getEntryPoint() +
                    " body=" + f.getBody());
                dumpFrom(f.getEntryPoint(), 180);
            } else {
                dumpFrom(a, 80);
            }
            println("XREFS TO ADDRESS:");
            refs(a, 80);
        }

        println("\n===== IMPORT SYMBOLS RELEVANT TO THREAD CREATION =====");
        String[] names = {"_Thrd_create", "_Thrd_start", "_Thrd_join",
            "_Thrd_detach", "CreateThread", "_beginthreadex",
            "_Thrd_sleep", "_Cnd_init", "_Cnd_timedwait"};
        SymbolIterator symbols = currentProgram.getSymbolTable().getAllSymbols(true);
        while (symbols.hasNext()) {
            Symbol sym = symbols.next();
            for (String n : names) {
                if (sym.getName().equalsIgnoreCase(n)) {
                    println(n + " => " + sym.getAddress() + " / " +
                        sym.getName() + " / " + sym.getSymbolType());
                }
            }
        }
        println("\n=== V10 complete ===");
    }

    private void dumpFrom(Address start, int max) {
        Listing listing = currentProgram.getListing();
        Instruction i = listing.getInstructionAt(start);
        if (i == null) {
            println("  <no instruction at " + start + ">");
            return;
        }
        int count = 0;
        while (i != null && count < max) {
            println(i.getAddress() + "  " + i);
            i = i.getNext();
            count++;
        }
        if (count == max) println("  ... instruction limit reached");
    }

    private void refs(Address a, int max) {
        ReferenceIterator it = currentProgram.getReferenceManager().getReferencesTo(a);
        int count = 0;
        while (it.hasNext() && count < max) {
            Reference r = it.next();
            println("  " + r.getFromAddress() + " | " + r.getReferenceType());
            count++;
        }
        if (count == 0) println("  <none>");
    }
}
