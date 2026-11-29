//@category FaceShift
// Focused follow-up: complete Thread-related functions and IAT references.

import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.Function;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.listing.Data;
import ghidra.program.model.symbol.Reference;
import ghidra.program.model.symbol.Symbol;

public class ExportThreadBaseV3 extends GhidraScript {
    private static final long[] TARGETS = {
        0x18051c820L, // imported Thread destructor thunk
        0x18051c830L, // adjacent import thunk
        0x18051c840L, // adjacent Thread-related function
        0x18051bf60L, // SensorDriverThread constructor
        0x18051c4c0L  // SensorDriver constructor
    };
    private static final long IAT = 0x1805c9608L;

    @Override
    public void run() throws Exception {
        println("=== FaceShift Thread base follow-up export V3 ===");
        println("Program: " + currentProgram.getName());

        for (long value : TARGETS) {
            Address address = toAddr(value);
            println("\n===== TARGET " + address + " =====");
            Function f = getFunctionAt(address);
            if (f == null) f = getFunctionContaining(address);
            if (f == null) {
                println("Function: <none>");
                dumpSingle(address);
            } else {
                println("Function: " + f.getName() + " [" + f.getEntryPoint() +
                    " - " + f.getBody().getMaxAddress() + "]");
                println("Full function listing:");
                Instruction ins = getInstructionAt(f.getEntryPoint());
                int guard = 0;
                while (ins != null && f.getBody().contains(ins.getAddress()) && guard++ < 1000) {
                    printInstruction(ins);
                    ins = ins.getNext();
                }
            }
            println("References to target:");
            for (Reference ref : getReferencesTo(address)) {
                println("  FROM " + ref.getFromAddress() + " TYPE " + ref.getReferenceType());
            }
        }

        Address iat = toAddr(IAT);
        println("\n===== IAT " + iat + " =====");
        Data data = getDataAt(iat);
        println("Data: " + (data == null ? "<none>" : data.toString()));
        println("Bytes:");
        for (int i = 0; i < 16; i++) {
            Address a = iat.add(i);
            println("  " + a + " = " + Integer.toHexString(getByte(a) & 0xff));
        }
        println("References to IAT:");
        for (Reference ref : getReferencesTo(iat)) {
            Address from = ref.getFromAddress();
            Function owner = getFunctionContaining(from);
            println("  FROM " + from + " TYPE " + ref.getReferenceType() +
                " OWNER " + (owner == null ? "<none>" : owner.getName()));
        }
        println("\n=== V3 export complete ===");
    }

    private void dumpSingle(Address address) throws Exception {
        Instruction ins = getInstructionAt(address);
        if (ins != null) printInstruction(ins);
    }

    private void printInstruction(Instruction ins) throws Exception {
        byte[] bytes = ins.getBytes();
        StringBuilder hex = new StringBuilder();
        for (byte b : bytes) hex.append(String.format("%02x", b & 0xff));
        println("  " + ins.getAddress() + " " + String.format("%-24s", hex.toString()) + " " + ins);
        for (Reference ref : getReferencesFrom(ins.getAddress())) {
            Address to = ref.getToAddress();
            println("      -> " + to + " " + ref.getReferenceType());
            Symbol symbol = getSymbolAt(to);
            if (symbol != null) println("         symbol: " + symbol.getName() + " [" + symbol.getSymbolType() + "]");
        }
    }
}
