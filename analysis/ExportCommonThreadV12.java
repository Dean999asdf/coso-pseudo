//@category FaceShift
// Broad but focused inventory of fs::Thread, synchronization, and worker lifecycle.

import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.Function;
import ghidra.program.model.listing.FunctionIterator;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.listing.InstructionIterator;
import ghidra.program.model.symbol.Reference;
import ghidra.program.model.symbol.ReferenceIterator;
import ghidra.program.model.symbol.Symbol;
import ghidra.program.model.symbol.SymbolIterator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class ExportCommonThreadV12 extends GhidraScript {
    private final Set<Address> relevantImports = new HashSet<Address>();
    private final Map<Address, String> importNames = new HashMap<Address, String>();
    private final Set<Address> selectedEntries = new HashSet<Address>();

    private boolean relevantName(String n) {
        if (n == null) return false;
        String s = n.toLowerCase();
        String[] keys = {
            "thread", "_thrd", "_cnd", "_mtx", "mutex", "condition",
            "criticalsection", "semaphore", "event", "waitforsingleobject",
            "waitformultipleobjects", "createthread", "beginthread",
            "endthread", "sleep", "yield", "terminate", "join", "detach"
        };
        for (String k : keys) if (s.contains(k)) return true;
        return false;
    }

    @Override
    public void run() throws Exception {
        println("=== FaceShift COMMON broad thread/lifecycle export V12 ===");
        println("Program: " + currentProgram.getName());
        println("Image base: " + currentProgram.getImageBase());

        dumpRelevantSymbols();

        FunctionIterator fit = currentProgram.getFunctionManager().getFunctions(true);
        int total = 0;
        int directUsers = 0;
        while (fit.hasNext()) {
            Function f = fit.next();
            total++;
            boolean named = relevantName(f.getName());
            boolean usesImport = false;
            InstructionIterator ii = currentProgram.getListing().getInstructions(f.getBody(), true);
            while (ii.hasNext()) {
                Instruction ins = ii.next();
                Reference[] refs = currentProgram.getReferenceManager().getReferencesFrom(ins.getAddress());
                for (Reference ref : refs) {
                    if (relevantImports.contains(ref.getToAddress())) usesImport = true;
                }
            }
            if (named || usesImport) {
                selectedEntries.add(f.getEntryPoint());
                if (usesImport) directUsers++;
            }
        }

        println("\n===== SUMMARY =====");
        println("Total defined functions: " + total);
        println("Selected functions (name match or relevant imported API use): " + selectedEntries.size());
        println("Functions directly referencing relevant imports: " + directUsers);

        println("\n===== ALL SELECTED FUNCTION DETAILS =====");
        fit = currentProgram.getFunctionManager().getFunctions(true);
        while (fit.hasNext()) {
            Function f = fit.next();
            if (!selectedEntries.contains(f.getEntryPoint())) continue;
            dumpFunction(f, 260);
        }

        println("\n===== CALLERS OF SELECTED FUNCTIONS (one level) =====");
        for (Address entry : selectedEntries) {
            Function target = currentProgram.getFunctionManager().getFunctionAt(entry);
            if (target == null) continue;
            println("\nTARGET " + target.getName() + " @ " + entry);
            ReferenceIterator refs = currentProgram.getReferenceManager().getReferencesTo(entry);
            int count = 0;
            while (refs.hasNext() && count < 80) {
                Reference ref = refs.next();
                Function caller = getFunctionContaining(ref.getFromAddress());
                println("  " + ref.getFromAddress() + " " + ref.getReferenceType() +
                    " caller=" + (caller == null ? "<none>" :
                    caller.getName() + "@" + caller.getEntryPoint()));
                count++;
            }
            if (count == 0) println("  <no incoming references>");
        }

        println("\n===== V12 COMPLETE =====");
    }

    private void dumpRelevantSymbols() {
        println("\n===== RELEVANT SYMBOLS / IMPORTS =====");
        SymbolIterator it = currentProgram.getSymbolTable().getAllSymbols(true);
        int count = 0;
        while (it.hasNext()) {
            Symbol s = it.next();
            if (!relevantName(s.getName())) continue;
            Address a = s.getAddress();
            println(a + " | " + s.getName() + " | " + s.getSymbolType() +
                " | source=" + s.getSource());
            if (a != null && a.isExternalAddress()) {
                relevantImports.add(a);
                importNames.put(a, s.getName());
            }
            count++;
        }
        println("Relevant symbols found: " + count);
        println("Relevant external addresses: " + relevantImports.size());
    }

    private void dumpFunction(Function f, int maxInstructions) {
        println("\n----- FUNCTION " + f.getName() + " entry=" + f.getEntryPoint() +
            " body=" + f.getBody() + " -----");
        println("Signature: " + f.getSignature());
        println("Calling convention: " + f.getCallingConventionName());
        println("Thunk: " + f.isThunk());
        if (f.isThunk()) println("Thunk target: " + f.getThunkedFunction(false));

        InstructionIterator ii = currentProgram.getListing().getInstructions(f.getBody(), true);
        int n = 0;
        while (ii.hasNext() && n < maxInstructions) {
            Instruction ins = ii.next();
            println(ins.getAddress() + "  " + ins);
            Reference[] refs = currentProgram.getReferenceManager().getReferencesFrom(ins.getAddress());
            for (Reference ref : refs) {
                Address to = ref.getToAddress();
                String label = importNames.get(to);
                Function callee = currentProgram.getFunctionManager().getFunctionAt(to);
                if (label != null) println("      -> IMPORT " + label + " @ " + to);
                else if (callee != null) println("      -> FUNCTION " + callee.getName() + " @ " + to);
            }
            n++;
        }
        if (ii.hasNext()) println("  ... instruction cap reached (" + maxInstructions + ")");
    }
}
