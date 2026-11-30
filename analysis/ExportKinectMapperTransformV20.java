// ExportKinectMapperTransformV20.java
// Focused Ghidra export for the Kinect v1 depth-to-color success path,
// downstream coordinate transforms, and FaceShift camera-remap consumers.
// Run against fs-1_MSKinectSensorPlugin.dll in Ghidra Script Manager.

import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.*;
import ghidra.program.model.listing.*;
import ghidra.program.model.symbol.*;
import java.util.*;

public class ExportKinectMapperTransformV20 extends GhidraScript {
    private final Set<String> dumped = new HashSet<String>();

    private void dumpFunction(long ea, int limit) throws Exception {
        Address address = toAddr(ea);
        Function function = currentProgram.getFunctionManager().getFunctionAt(address);
        if (function == null) {
            function = currentProgram.getFunctionManager().getFunctionContaining(address);
        }

        println("\n===== FUNCTION REQUEST @ " + address + " =====");
        if (function == null) {
            println("<no function defined at or containing address>");
            return;
        }

        String key = function.getEntryPoint().toString();
        println(function.getName() + " " + function.getSignature()
            + " body=" + function.getBody());
        if (dumped.contains(key)) {
            println("<already dumped>");
            return;
        }
        dumped.add(key);

        InstructionIterator instructions =
            currentProgram.getListing().getInstructions(function.getBody(), true);
        int count = 0;
        while (instructions.hasNext() && count < limit) {
            Instruction instruction = instructions.next();
            count++;
            println(instruction.getAddress() + "  " + instruction);
            for (Reference reference : instruction.getReferencesFrom()) {
                Function targetFunction =
                    currentProgram.getFunctionManager().getFunctionAt(reference.getToAddress());
                Symbol targetSymbol =
                    currentProgram.getSymbolTable().getPrimarySymbol(reference.getToAddress());
                if (targetFunction != null) {
                    println("    -> " + targetFunction.getName() + " @ "
                        + targetFunction.getEntryPoint() + " " + reference.getReferenceType());
                } else if (targetSymbol != null) {
                    println("    -> " + targetSymbol.getName() + " @ "
                        + reference.getToAddress() + " " + reference.getReferenceType());
                }
            }
        }
        println("instructions dumped=" + count + (instructions.hasNext() ? " (TRUNCATED)" : ""));

        ReferenceIterator references =
            currentProgram.getReferenceManager().getReferencesTo(function.getEntryPoint());
        int xrefCount = 0;
        while (references.hasNext() && xrefCount < 120) {
            Reference reference = references.next();
            Function caller =
                currentProgram.getFunctionManager().getFunctionContaining(reference.getFromAddress());
            println("    XREF " + reference.getFromAddress() + " caller="
                + (caller == null ? "<none>" : caller.getName() + " @ " + caller.getEntryPoint()));
            xrefCount++;
        }
    }

    private void dumpData(long ea, int length) throws Exception {
        Address address = toAddr(ea);
        println("\n===== DATA @ " + address + " length=" + length + " =====");
        Data data = currentProgram.getListing().getDataAt(address);
        if (data != null) {
            println("datatype=" + data.getDataType().getName()
                + " value=" + String.valueOf(data.getValue()));
        } else {
            println("<no defined Data unit at address; raw memory follows>");
        }

        byte[] bytes = new byte[length];
        currentProgram.getMemory().getBytes(address, bytes);
        StringBuilder hex = new StringBuilder();
        for (int i = 0; i < bytes.length; i++) {
            if (i != 0) hex.append(' ');
            hex.append(String.format("%02X", bytes[i] & 0xff));
        }
        println("bytes=" + hex.toString());
    }

    private void dumpRange(long start, long end, String label) throws Exception {
        println("\n===== RANGE " + label + " [" + toAddr(start) + ", " + toAddr(end) + "] =====");
        AddressSet set = new AddressSet(toAddr(start), toAddr(end));
        InstructionIterator instructions = currentProgram.getListing().getInstructions(set, true);
        int count = 0;
        while (instructions.hasNext() && count < 700) {
            Instruction instruction = instructions.next();
            count++;
            println(instruction.getAddress() + "  " + instruction);
            for (Reference reference : instruction.getReferencesFrom()) {
                Function targetFunction =
                    currentProgram.getFunctionManager().getFunctionAt(reference.getToAddress());
                Symbol targetSymbol =
                    currentProgram.getSymbolTable().getPrimarySymbol(reference.getToAddress());
                if (targetFunction != null) {
                    println("    -> " + targetFunction.getName() + " @ "
                        + targetFunction.getEntryPoint() + " " + reference.getReferenceType());
                } else if (targetSymbol != null) {
                    println("    -> " + targetSymbol.getName() + " @ "
                        + reference.getToAddress() + " " + reference.getReferenceType());
                }
            }
        }
        println("instructions dumped=" + count);
    }

    @Override
    public void run() throws Exception {
        println("Program: " + currentProgram.getName());
        if (!currentProgram.getName().toLowerCase().contains("mskinect")) {
            println("WARNING: open fs-1_MSKinectSensorPlugin.dll before running this exporter.");
        }

        long[][] functions = {
            {0x18050f000L, 500},   // startup initialization; sets one-shot calibration flag
            {0x18050fb20L, 900},   // depth-to-color calibration mapper and success path
            {0x1805128f0L, 180},   // inverse 3x3 camera matrix
            {0x18050b190L, 220},   // transform composition
            {0x180511fb0L, 160},   // vector transform
            {0x1805112a0L, 180},   // transformed point append
            {0x18050f1f0L, 500},   // SensorCalibration construction and solve
            {0x180509460L, 220},   // depth Image<float,1> creation
            {0x180509370L, 220},   // color Image<unsigned char,3> creation
            {0x180524190L, 180},   // depth plane installation
            {0x180525a80L, 180},   // color plane installation
            {0x1805071b0L, 260},   // calibration config extraction
            {0x18050c1b0L, 220},   // calibration config copy
            {0x18050b0a0L, 220},   // CameraParameters copy
            {0x180509b40L, 300},   // SensorCalibration parameter initialization
            {0x180523fd0L, 240},   // camera projection/residual transform
            {0x18050b9a0L, 300},   // output helper called by FUN_18050f1f0
            {0x180510a60L, 300},   // output helper called by FUN_18050f1f0
            {0x180510820L, 300},   // output helper called by FUN_18050f1f0
            {0x180507fd0L, 300},   // downstream image/geometry processing
            {0x180509910L, 300},   // downstream image/geometry processing
            {0x18050be30L, 220},   // downstream cleanup/commit
            {0x18051b5b0L, 900},   // three per-stream camera remap builders
            {0x180526a80L, 240},   // remap table construction
            {0x180526df0L, 260},   // float coordinate map generation
            {0x180523c70L, 260},   // camera projection composition
            {0x180523ce0L, 260},   // radial/tangential distortion
            {0x180525d90L, 180},   // pixel-to-normalized conversion
            {0x180525d50L, 180},   // normalized-to-pixel conversion
            {0x180526b40L, 260},   // bilinear coefficient quantization
            {0x18051a3a0L, 900},   // generic FaceShift frame consumer
            {0x180522f80L, 900},   // FrameCombiner stream merge path
            {0x180522e80L, 220},   // frame ordering/queue insertion
            {0x180510d40L, 700}    // RGBDFrame construction and dispatch
        };

        for (long[] item : functions) {
            dumpFunction(item[0], (int)item[1]);
        }

        dumpRange(0x180510470L, 0x180510690L, "MAPPER_CALL_AND_SUCCESS_TRANSFORM");

        long[] constants = {
            0x1805cbb10L, 0x1805cbb30L, 0x1805cbb34L, 0x1805cbb40L,
            0x1805cbb84L, 0x1805ce9c0L
        };
        for (long address : constants) {
            dumpData(address, 16);
        }

        println("\n===== V20 COMPLETE; unique functions=" + dumped.size() + " =====");
    }
}
