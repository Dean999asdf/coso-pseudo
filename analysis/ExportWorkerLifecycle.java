//@category FaceShift
// Export focused worker/thread lifecycle evidence from the current FaceShift PE.
// Run as a Java GhidraScript in the original FaceShift CodeBrowser program.
//
// Evidence collector only. It does not assign semantic names to callback thunks,
// choose the active worker loop, or infer stop/join behavior.

import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.Function;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.symbol.Reference;
import java.util.HashSet;
import java.util.Set;

public class ExportWorkerLifecycle extends GhidraScript {

    private static final Object[][] TARGETS = {
        {"SensorDriverThread callback thunk A", 0x18051d9f0L},
        {"SensorDriverThread callback thunk B", 0x18051da00L},
        {"Thread destructor thunk/call target", 0x18051c820L},
        {"Thread deleting-destructor wrapper", 0x18051c960L},
        {"SensorDriverThread vtable slot +0x08 entry", 0x18051d7d0L},
        {"Worker loop candidate A", 0x18051d7e0L},
        {"Worker loop candidate B", 0x18051d990L},
        {"Periodic sensor dispatch", 0x18051d500L},
        {"Queue enqueue", 0x18051d6c0L},
        {"SensorDriver state constructor and signal layout", 0x18051c1d0L},
        {"SensorDriver constructor / owner", 0x18051c4c0L},
        {"SensorDriverThread constructor", 0x18051bf60L},
        {"Boost.Bind closure construction helper", 0x18051da20L},
        {"First signal subscription helper", 0x18051cdb0L},
        {"Second signal subscription helper", 0x18051ce20L},
        {"Thread object cleanup", 0x18051c600L},
        {"SensorDriver destructor", 0x18051c7b0L},
        {"MSKinectSensorDriver shared-pointer factory", 0x1804fee90L},
        {"MSKinectSensorDriver derived constructor", 0x180503a10L},
        {"MSKinectSensorDriver device discovery / registry update", 0x180506250L},
        {"MSKinectSensorDriver SDK interface release candidate", 0x180506be0L},
        {"MSKinectSensorDriver deleting destructor", 0x180504d60L},
        {"Boost.Signals2 void() dispatch helper", 0x1805049e0L},
        {"Boost.Signals2 string-signal dispatch helper", 0x180504760L}
    };

    @Override
    public void run() throws Exception {
        println("FaceShift worker/thread lifecycle export");
        println("Program: " + currentProgram.getName());
        for (Object[] target : TARGETS) {
            String label = (String) target[0];
            long value = ((Long) target[1]).longValue();
            Address address = toAddr(value);
            println("");
            println("===== " + label + " @ " + address + " =====");
            println("    function: " + describeFunction(address));
            println("    disassembly:");
            int instructionCount = label.equals("Worker loop candidate A") ? 100 :
                    (label.equals("SensorDriverThread vtable slot +0x08 entry") ? 12 : 24);
            dumpInstructions(address, instructionCount);
            println("    incoming references:");
            Set<String> seen = new HashSet<>();
            for (Reference ref : getReferencesTo(address)) {
                Address source = ref.getFromAddress();
                Function owner = getFunctionContaining(source);
                String ownerName = owner != null ? owner.getName() : "<no function>";
                String key = source.toString() + "|" + ownerName + "|" + ref.getReferenceType();
                if (seen.add(key)) {
                    println("      " + source + "  " + ref.getReferenceType() + "  from " + ownerName);
                }
            }
        }
        println("");
        println("Worker lifecycle export complete. Verify call paths and actual thread semantics before implementation.");
    }

    private String describeFunction(Address address) {
        Function function = getFunctionAt(address);
        if (function == null) function = getFunctionContaining(address);
        if (function == null) return "<no containing function>";
        return function.getName() + " [" + function.getEntryPoint() + " - "
                + function.getBody().getMaxAddress() + "]";
    }

    private void dumpInstructions(Address start, int count) throws Exception {
        Instruction instruction = getInstructionAt(start);
        if (instruction == null) {
            println("    <no instruction at address>");
            return;
        }
        for (int i = 0; i < count && instruction != null; i++) {
            byte[] raw = instruction.getBytes();
            StringBuilder hex = new StringBuilder();
            for (byte value : raw) hex.append(String.format("%02x", value & 0xff));
            println("    " + instruction.getAddress() + "  "
                    + String.format("%-24s", hex.toString()) + "  " + instruction);
            for (Reference ref : getReferencesFrom(instruction.getAddress())) {
                println("        -> " + ref.getToAddress() + "  " + ref.getReferenceType());
            }
            instruction = instruction.getNext();
        }
    }
}
