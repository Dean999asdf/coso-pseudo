//@category FaceShift
// V7: force disassembly/function creation for fs::Thread lifecycle methods.

import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.Function;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.listing.Listing;
import ghidra.program.model.symbol.Reference;
import ghidra.program.model.symbol.ReferenceIterator;

public class ExportCommonThreadV7 extends GhidraScript {
    private static final String[] TARGETS = {
        "180012a30", // helper called by Thread constructor
        "180012ae0", // helper reached by Thread destructor
        "180012e80", // run_wrapper
        "180012ef0", // start
        "180013000"  // wait
    };

    @Override
    public void run() throws Exception {
        println("=== FS-1_COMMON Thread lifecycle export V7 ===");
        println("Program: " + currentProgram.getName());
        println("Image base: " + currentProgram.getImageBase());

        for (String textAddress : TARGETS) {
            Address address = toAddr(textAddress);
            println("\n===== TARGET " + address + " =====");

            if (getInstructionAt(address) == null) {
                boolean ok = disassemble(address);
                println("Disassemble requested: " + ok);
            }

            Function f = getFunctionAt(address);
            if (f == null) {
                try {
                    f = createFunction(address, null);
                    println("Created function: " + (f != null));
                } catch (Exception e) {
                    println("createFunction exception: " + e.getMessage());
                }
            }

            if (f == null) {
                f = getFunctionContaining(address);
            }

            if (f != null) {
                dumpFunction(f, 350);
            } else {
                println("NO FUNCTION CREATED/FOUND. Raw instructions from target:");
                dumpRaw(address, 120);
            }
        }

        println("\n=== V7 export complete ===");
    }

    private void dumpFunction(Function f, int limit) {
        println("--- FUNCTION " + f.getName() + " @ " + f.getEntryPoint() +
            " body=" + f.getBody() + " ---");
        dumpRaw(f.getEntryPoint(), limit);

        println("XREFS TO ENTRY:");
        ReferenceIterator refs = currentProgram.getReferenceManager()
            .getReferencesTo(f.getEntryPoint());
        int count = 0;
        while (refs.hasNext() && count < 100) {
            Reference ref = refs.next();
            println("  " + ref.getFromAddress() + " | " + ref.getReferenceType());
            count++;
        }
        if (count == 0) println("  <none>");
    }

    private void dumpRaw(Address start, int limit) {
        Listing listing = currentProgram.getListing();
        Instruction ins = listing.getInstructionAt(start);
        if (ins == null) {
            println("  <no instruction at " + start + ">");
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
