//@category FaceShift
// Exact-address focused export for the unresolved fs::Thread backend.

import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.Function;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.listing.Listing;
import ghidra.program.model.symbol.Reference;
import ghidra.program.model.symbol.ReferenceIterator;

public class ExportCommonThreadV11 extends GhidraScript {
    private static final String[] TARGETS = {
        "18000aa40", "18000b7c9", "180012fa5",
        "18000a626", "18000a750", "18000a790",
        "18000ab30", "18000ac00"
    };

    @Override
    public void run() throws Exception {
        println("=== FS-1_COMMON thread backend V11 ===");
        println("Program: " + currentProgram.getName());
        println("Image base: " + currentProgram.getImageBase());

        for (String value : TARGETS) {
            Address a = toAddr(value);
            println("\n===== EXACT TARGET " + a + " =====");
            Function exact = getFunctionAt(a);
            Function containing = getFunctionContaining(a);
            println("Function at exact address: " +
                (exact == null ? "<none>" : exact.getName() + " " + exact.getBody()));
            println("Function containing address: " +
                (containing == null ? "<none>" : containing.getName() +
                 " entry=" + containing.getEntryPoint() + " body=" + containing.getBody()));

            Instruction at = currentProgram.getListing().getInstructionAt(a);
            if (at == null) {
                println("No instruction at exact address; attempting disassembly.");
                disassemble(a);
                at = currentProgram.getListing().getInstructionAt(a);
            }
            if (at != null) dumpWindow(at, 140);
            else println("<still no instruction at exact address>");

            println("Incoming references:");
            ReferenceIterator refs = currentProgram.getReferenceManager().getReferencesTo(a);
            int n = 0;
            while (refs.hasNext() && n < 100) {
                Reference ref = refs.next();
                Function owner = getFunctionContaining(ref.getFromAddress());
                println("  " + ref.getFromAddress() + " " + ref.getReferenceType() +
                    " owner=" + (owner == null ? "<none>" : owner.getName() +
                    "@" + owner.getEntryPoint()));
                n++;
            }
            if (n == 0) println("  <none>");
        }
        println("\n=== V11 complete ===");
    }

    private void dumpWindow(Instruction first, int max) {
        Instruction i = first;
        int n = 0;
        while (i != null && n < max) {
            println(i.getAddress() + "  " + i);
            i = i.getNext();
            n++;
        }
        if (n == max) println("  ... instruction limit reached");
    }
}
