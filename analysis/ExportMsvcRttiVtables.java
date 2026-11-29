//@category FaceShift
// Export candidate x64 MSVC vftables and RTTI records from the current FaceShift PE.
// Run as a Java GhidraScript in the original FaceShift CodeBrowser program.
//
// Evidence collector only: candidate addresses and slot counts are not class
// assignments. Correlate TypeDescriptors, COL/CHD/BCA records and constructor XREFs.

import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.Function;
import ghidra.program.model.symbol.Reference;
import ghidra.program.model.symbol.Symbol;

public class ExportMsvcRttiVtables extends GhidraScript {

    private static final long[][] CANDIDATES = {
        {0x1805cbcf0L, 5}, {0x1805cbd20L, 5},
        {0x1805cccf0L, 7}, {0x1805ccd30L, 4}, {0x1805ccd58L, 4},
        {0x1805ccd80L, 4}, {0x1805ccda8L, 7}, {0x1805ccde8L, 7},
        {0x1805cce28L, 4}, {0x1805cce50L, 4}, {0x1805cce78L, 5},
        {0x1805ccea8L, 5}, {0x1805cced8L, 5}, {0x1805ccf08L, 5},
        {0x1805ccf38L, 7}, {0x1805ccf78L, 7}, {0x1805ccfb8L, 7},
        {0x1805cd3d8L, 3}, {0x1805cd3f8L, 3}, {0x1805cd418L, 6},
        {0x1805cd450L, 6}, {0x1805cd488L, 4}, {0x1805cd510L, 6}
    };

    private Address imageBase;

    @Override
    public void run() throws Exception {
        imageBase = currentProgram.getImageBase();
        println("FaceShift MSVC RTTI/vftable candidate export");
        println("Program: " + currentProgram.getName());
        for (long[] candidate : CANDIDATES) {
            Address table = toAddr(candidate[0]);
            int slots = (int) candidate[1];
            println("");
            println("VFTABLE candidate " + table + " slots=" + slots);
            long colPtr = getLong(table.subtract(8));
            println(String.format("  preceding COL pointer = %016x", colPtr));
            if (colPtr != 0) {
                reportCol(toAddr(colPtr));
            }
            for (int i = 0; i < slots; i++) {
                long targetValue = getLong(table.add((long) i * 8));
                Address target = toAddr(targetValue);
                println(String.format("  [%02d] %016x %s", i, targetValue, functionLabel(target)));
            }
            for (Reference ref : getReferencesTo(table)) {
                println("  XREF " + ref.getFromAddress() + " type=" + ref.getReferenceType());
            }
        }
        println("");
        println("Export complete. Correlate TypeDescriptor + constructor XREFs before assigning classes/slots.");
    }

    private long u32(Address address) throws Exception {
        return Integer.toUnsignedLong(getInt(address));
    }

    private Address rel(long rva) {
        return imageBase.add(rva);
    }

    private String cstr(Address address, int limit) throws Exception {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < limit; i++) {
            int b = getByte(address.add(i)) & 0xff;
            if (b == 0) break;
            out.append((char) b);
        }
        return out.toString();
    }

    private String tdName(Address typeDescriptor) throws Exception {
        // x64 TypeDescriptor: vftable pointer, spare pointer, decorated name.
        return cstr(typeDescriptor.add(16), 512);
    }

    private String functionLabel(Address target) {
        Function function = getFunctionAt(target);
        if (function == null) function = getFunctionContaining(target);
        if (function != null) return function.getName();
        Symbol symbol = getSymbolAt(target);
        return symbol != null ? symbol.getName() : "<no function/symbol>";
    }

    private void reportCol(Address col) throws Exception {
        println("  COL @ " + col);
        long signature = u32(col);
        long offset = u32(col.add(4));
        long cdOffset = u32(col.add(8));
        long tdRva = u32(col.add(12));
        long chdRva = u32(col.add(16));
        long selfRva = u32(col.add(20));
        Address td = rel(tdRva);
        Address chd = rel(chdRva);
        println(String.format("    signature=%08x offset=%08x cdOffset=%08x", signature, offset, cdOffset));
        println(String.format("    TypeDescriptor RVA=%08x -> %s : %s", tdRva, td, tdName(td)));
        println(String.format("    CHD RVA=%08x -> %s; self RVA=%08x -> %s", chdRva, chd, selfRva, rel(selfRva)));

        long chdSignature = u32(chd);
        long attributes = u32(chd.add(4));
        long count = u32(chd.add(8));
        long bcaRva = u32(chd.add(12));
        Address bca = rel(bcaRva);
        println(String.format("    CHD signature=%08x attributes=%08x baseCount=%d BCA=%s",
                chdSignature, attributes, count, bca));
        if (count > 128) {
            println("    [!] unreasonable base count; BCA decode skipped");
            return;
        }
        for (int i = 0; i < (int) count; i++) {
            Address bcd = rel(u32(bca.add((long) i * 4)));
            Address baseTd = rel(u32(bcd));
            long contained = u32(bcd.add(4));
            int mdisp = getInt(bcd.add(8));
            int pdisp = getInt(bcd.add(12));
            int vdisp = getInt(bcd.add(16));
            long baseAttributes = u32(bcd.add(20));
            long baseChdRva = u32(bcd.add(24));
            println(String.format(
                "      BCD[%d] %s type=%s contained=%d PMD=(%d,%d,%d) attrs=%08x nestedCHD=%s",
                i, bcd, tdName(baseTd), contained, mdisp, pdisp, vdisp,
                baseAttributes, rel(baseChdRva)));
        }
    }
}
