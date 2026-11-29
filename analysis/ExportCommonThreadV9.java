//@category FaceShift
// V9: resolve fs::Thread::start backend call at 0x18000aa40 and CRT import slots.

import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.Function;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.listing.Listing;
import ghidra.program.model.symbol.Reference;
import ghidra.program.model.symbol.ReferenceIterator;
import ghidra.program.model.symbol.Symbol;
import ghidra.program.model.symbol.SymbolIterator;
import ghidra.program.model.listing.Data;

public class ExportCommonThreadV9 extends GhidraScript {
    private static final String[] TARGETS = {
        "18000aa40", "180012840", "180012930", "180012d30",
        "180012d80", "180012e20", "180012e80", "180012ef0",
        "180013000"
    };

    @Override
    public void run() throws Exception {
        println("=== FS-1_COMMON Thread backend resolution V9 ===");
        println("Program: " + currentProgram.getName());
        println("Image base: " + currentProgram.getImageBase());

        for (String s : TARGETS) {
            Address a = toAddr(s);
            println("\n===== TARGET " + a + " =====");
            Function f = getFunctionAt(a);
            if (f == null && getInstructionAt(a) == null) {
                println("Disassemble returned: " + disassemble(a));
            }
            if (f == null) {
                try { f = createFunction(a, null); }
                catch (Exception e) { println("createFunction error: " + e.getMessage()); }
            }
            if (f == null) f = getFunctionContaining(a);
            if (f != null) {
                println("FUNCTION " + f.getName() + " entry=" + f.getEntryPoint() +
                    " body=" + f.getBody());
                dumpInstructions(f.getEntryPoint(), 320);
                println("REFERENCES TO ENTRY:");
                dumpRefs(f.getEntryPoint(), 100);
            } else {
                println("No function recognized; raw listing:");
                dumpInstructions(a, 100);
            }
        }

        println("\n===== SYMBOLS WITH THREAD / THRD / CND / MTX / CREATE =====");
        SymbolIterator symbols = currentProgram.getSymbolTable().getAllSymbols(true);
        int n = 0;
        while (symbols.hasNext() && n < 500) {
            Symbol sym = symbols.next();
            String name = sym.getName();
            String low = name.toLowerCase();
            if (low.contains("thread") || low.contains("thrd") ||
                low.contains("cnd") || low.contains("mtx") ||
                low.contains("create") || low.contains("beginthread")) {
                println(sym.getAddress() + " | " + name +
                    " | type=" + sym.getSymbolType() +
                    " | source=" + sym.getSource());
                n++;
            }
        }
        println("Matching symbols printed: " + n);

        println("\n===== IAT SLOT DETAILS =====");
        String[] slots = {
            "1800190f8","180019100","180019208","180019210",
            "180019218","180019220","180019290","180019298",
            "1800192a0","1800193f8","180019410","180019598"
        };
        for (String s : slots) {
            Address a = toAddr(s);
            println("\nSLOT " + a);
            Symbol sym = getSymbolAt(a);
            println("  symbol=" + (sym == null ? "<none>" : sym.getName()));
            Data d = getDataAt(a);
            println("  data=" + (d == null ? "<none>" : d.toString()));
            dumpRefs(a, 80);
        }

        println("\n===== ALL XREFS TO BACKEND 0x18000aa40 =====");
        dumpRefs(toAddr("18000aa40"), 200);
        println("\n=== V9 complete ===");
    }

    private void dumpRefs(Address a, int limit) {
        ReferenceIterator it = currentProgram.getReferenceManager().getReferencesTo(a);
        int count = 0;
        while (it.hasNext() && count < limit) {
            Reference r = it.next();
            println("  " + r.getFromAddress() + " | " + r.getReferenceType());
            count++;
        }
        if (count == 0) println("  <none>");
    }

    private void dumpInstructions(Address start, int limit) {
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
