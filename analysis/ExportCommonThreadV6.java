//@category FaceShift
// V6: inspect FS-1_COMMON.DLL Thread implementation, references, and RTTI/vftable labels.

import ghidra.app.script.GhidraScript;
import ghidra.program.model.listing.Function;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.listing.Listing;
import ghidra.program.model.symbol.Symbol;
import ghidra.program.model.symbol.SymbolIterator;
import ghidra.program.model.address.Address;
import ghidra.program.model.address.AddressIterator;
import ghidra.program.model.symbol.Reference;
import ghidra.program.model.symbol.ReferenceIterator;

public class ExportCommonThreadV6 extends GhidraScript {
    @Override
    public void run() throws Exception {
        println("=== FS-1_COMMON Thread implementation export V6 ===");
        println("Program: " + currentProgram.getName());
        println("Image base: " + currentProgram.getImageBase());

        println("\n===== FUNCTIONS WITH THREAD IN NAME =====");
        int functionCount = 0;
        for (Function f : currentProgram.getFunctionManager().getFunctions(true)) {
            String n = f.getName();
            if (n.toLowerCase().contains("thread")) {
                functionCount++;
                dumpFunction(f, 180);
            }
        }
        println("Thread-named functions: " + functionCount);

        println("\n===== SYMBOLS WITH THREAD IN NAME =====");
        int symbolCount = 0;
        SymbolIterator syms = currentProgram.getSymbolTable().getAllSymbols(true);
        while (syms.hasNext()) {
            Symbol s = syms.next();
            String n = s.getName();
            if (n.toLowerCase().contains("thread") ||
                n.toLowerCase().contains("tls") ||
                n.toLowerCase().contains("critical_section")) {
                symbolCount++;
                println(s.getAddress() + " | " + s.getSymbolType() +
                    " | " + s.getName() + " | namespace=" +
                    s.getParentNamespace().getName(true));
            }
        }
        println("Matching symbols: " + symbolCount);

        println("\n===== RTTI / VFTABLE STRING SEARCH HINTS =====");
        println("In Ghidra Listing, also inspect symbols containing:");
        println("  ??0Thread@fs@@QEAA@XZ");
        println("  ??1Thread@fs@@UEAA@XZ");
        println("  ??_7Thread@fs@@6B@ (if present)");
        println("  .?AVThread@fs@@");
        println("If names are undecorated or absent, inspect RTTI TypeDescriptors for fs::Thread.");

        println("\n===== IMPORTED THREAD-RELATED FUNCTIONS =====");
        for (Function f : currentProgram.getFunctionManager().getFunctions(true)) {
            if (f.isExternal()) {
                String n = f.getName().toLowerCase();
                if (n.contains("thread") || n.contains("condition") ||
                    n.contains("mutex") || n.contains("event") ||
                    n.contains("wait") || n.contains("sleep")) {
                    println(f.getEntryPoint() + " | " + f.getName());
                }
            }
        }

        println("\n=== V6 export complete ===");
    }

    private void dumpFunction(Function f, int maxInstructions) {
        println("\n--- FUNCTION " + f.getName() + " @ " + f.getEntryPoint() +
            " body=" + f.getBody() + " ---");
        Listing listing = currentProgram.getListing();
        Instruction ins = listing.getInstructionAt(f.getEntryPoint());
        int count = 0;
        while (ins != null && f.getBody().contains(ins.getAddress()) &&
               count < maxInstructions) {
            println(ins.getAddress() + "  " + ins);
            ins = ins.getNext();
            count++;
        }
        if (count >= maxInstructions) println("... instruction limit reached");

        println("  XREFS TO ENTRY:");
        ReferenceIterator refs = currentProgram.getReferenceManager()
            .getReferencesTo(f.getEntryPoint());
        int rc = 0;
        while (refs.hasNext() && rc < 80) {
            Reference ref = refs.next();
            println("    " + ref.getFromAddress() + " | " +
                ref.getReferenceType());
            rc++;
        }
        if (rc == 0) println("    <none>");
    }
}
