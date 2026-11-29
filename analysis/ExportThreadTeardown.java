//@category FaceShift
// Focused export for unresolved SensorDriverThread teardown.
// Run in the original FaceShift PE CodeBrowser as a Java GhidraScript.

import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.Function;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.listing.Data;
import ghidra.program.model.symbol.Reference;
import ghidra.program.model.symbol.Symbol;
import ghidra.program.model.symbol.SymbolIterator;
import java.util.HashSet;
import java.util.Set;

public class ExportThreadTeardown extends GhidraScript {
    private static final Object[][] TARGETS = {
        {"SensorDriverThread vtable slot +0x08", 0x18051d7d0L, 32},
        {"Thread destructor thunk", 0x18051c820L, 16},
        {"Thread deleting-destructor wrapper", 0x18051c960L, 40},
        {"Worker cleanup", 0x18051c600L, 60},
        {"SensorDriver destructor", 0x18051c7b0L, 50},
        {"Thread import/IAT slot", 0x1805c9608L, 0}
    };

    @Override
    public void run() throws Exception {
        println("=== Focused FaceShift thread teardown export ===");
        println("Program: " + currentProgram.getName());
        for (Object[] target : TARGETS) {
            String label = (String) target[0];
            long value = ((Long) target[1]).longValue();
            int count = ((Integer) target[2]).intValue();
            Address address = toAddr(value);
            println("\\n===== " + label + " @ " + address + " =====");
            Function f = getFunctionAt(address);
            if (f == null) f = getFunctionContaining(address);
            println("Function: " + (f == null ? "<none>" :
                f.getName() + " [" + f.getEntryPoint() + " - " + f.getBody().getMaxAddress() + "]"));
            Data data = getDataAt(address);
            if (data != null) println("Data: " + data);
            SymbolIterator symbols = currentProgram.getSymbolTable().getSymbols(address);
            while (symbols.hasNext()) {
                Symbol s = symbols.next();
                println("Symbol: " + s.getName() + " [" + s.getSymbolType() + "]");
            }
            if (count > 0) dump(address, count);
            println("Incoming references:");
            Set<String> seen = new HashSet<String>();
            for (Reference ref : getReferencesTo(address)) {
                Address from = ref.getFromAddress();
                Function owner = getFunctionContaining(from);
                String ownerName = owner == null ? "<no function>" : owner.getName();
                String key = from.toString() + "|" + ownerName + "|" + ref.getReferenceType();
                if (seen.add(key)) println("  " + from + " " + ref.getReferenceType() + " from " + ownerName);
            }
        }
        println("\\n=== Export complete. Do not infer stop/join semantics from names alone. ===");
    }

    private void dump(Address start, int count) throws Exception {
        Instruction ins = getInstructionAt(start);
        if (ins == null) {
            println("  <no instruction at exact address>");
            return;
        }
        for (int i = 0; i < count && ins != null; i++) {
            byte[] bytes = ins.getBytes();
            StringBuilder hex = new StringBuilder();
            for (byte b : bytes) hex.append(String.format("%02x", b & 0xff));
            println("  " + ins.getAddress() + " " + String.format("%-24s", hex.toString()) + " " + ins);
            for (Reference ref : getReferencesFrom(ins.getAddress()))
                println("      -> " + ref.getToAddress() + " " + ref.getReferenceType());
            ins = ins.getNext();
        }
    }
}
