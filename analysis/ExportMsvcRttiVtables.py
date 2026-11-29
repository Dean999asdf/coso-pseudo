#@category FaceShift
#@runtime PyGhidra
# Export candidate x64 MSVC vftables and RTTI records from the currently
# loaded FaceShift PE. Run inside Ghidra's Script Manager.
#
# IMPORTANT: addresses below are candidates from the repository inventory,
# not pre-assigned class identities. The script reports evidence; it does not
# decide class ownership or virtual-method semantics.

from ghidra.program.model.address import Address
from java.lang import Long

IMAGE_BASE = currentProgram.getImageBase()

CANDIDATES = [
    (0x1805cbcf0, 5), (0x1805cbd20, 5),
    (0x1805cccf0, 7), (0x1805ccd30, 4), (0x1805ccd58, 4),
    (0x1805ccd80, 4), (0x1805ccda8, 7), (0x1805ccde8, 7),
    (0x1805cce28, 4), (0x1805cce50, 4), (0x1805cce78, 5),
    (0x1805ccea8, 5), (0x1805cced8, 5), (0x1805ccf08, 5),
    (0x1805ccf38, 7), (0x1805ccf78, 7), (0x1805ccfb8, 7),
    (0x1805cd3d8, 3), (0x1805cd3f8, 3), (0x1805cd418, 6),
    (0x1805cd450, 6), (0x1805cd488, 4), (0x1805cd510, 6)
]

def addr(value):
    return toAddr(value)

def u32(a):
    return getInt(a) & 0xffffffff

def u64(a):
    return getLong(a) & 0xffffffffffffffff

def rel(rva):
    return IMAGE_BASE.add(rva)

def cstr(a, limit=512):
    out = []
    for i in range(limit):
        b = getByte(a.add(i)) & 0xff
        if b == 0:
            break
        out.append(chr(b))
    return ''.join(out)

def td_name(td):
    # x64 TypeDescriptor: vftable ptr, spare ptr, then decorated name.
    return cstr(td.add(16))

def function_label(target):
    f = getFunctionAt(target)
    if f is None:
        f = getFunctionContaining(target)
    if f is not None:
        return f.getName()
    s = getSymbolAt(target)
    if s is not None:
        return s.getName()
    return "<no function/symbol>"

def report_col(col):
    println("  COL @ %s" % col)
    sig = u32(col)
    off = u32(col.add(4))
    cd = u32(col.add(8))
    td_rva = u32(col.add(12))
    chd_rva = u32(col.add(16))
    self_rva = u32(col.add(20))
    td = rel(td_rva)
    chd = rel(chd_rva)
    println("    signature=%08x offset=%08x cdOffset=%08x" % (sig, off, cd))
    println("    TypeDescriptor RVA=%08x -> %s : %s" % (td_rva, td, td_name(td)))
    println("    CHD RVA=%08x -> %s; self RVA=%08x -> %s" %
            (chd_rva, chd, self_rva, rel(self_rva)))

    chd_sig = u32(chd)
    attrs = u32(chd.add(4))
    count = u32(chd.add(8))
    bca_rva = u32(chd.add(12))
    bca = rel(bca_rva)
    println("    CHD signature=%08x attributes=%08x baseCount=%d BCA=%s" %
            (chd_sig, attrs, count, bca))
    if count > 128:
        println("    [!] unreasonable base count; BCA decode skipped")
        return
    for i in range(count):
        bcd = rel(u32(bca.add(i * 4)))
        btd = rel(u32(bcd))
        contained = u32(bcd.add(4))
        mdisp = getInt(bcd.add(8))
        pdisp = getInt(bcd.add(12))
        vdisp = getInt(bcd.add(16))
        battrs = u32(bcd.add(20))
        base_chd_rva = u32(bcd.add(24))
        println("      BCD[%d] %s type=%s contained=%d PMD=(%d,%d,%d) attrs=%08x nestedCHD=%s" %
                (i, bcd, td_name(btd), contained, mdisp, pdisp, vdisp,
                 battrs, rel(base_chd_rva)))

for table_value, slots in CANDIDATES:
    table = addr(table_value)
    println("")
    println("VFTABLE candidate %s slots=%d" % (table, slots))
    col_ptr = u64(table.subtract(8))
    println("  preceding COL pointer = %016x" % col_ptr)
    if col_ptr != 0:
        report_col(addr(col_ptr))
    for i in range(slots):
        target_value = u64(table.add(i * 8))
        target = addr(target_value)
        println("  [%02d] %016x %s" % (i, target_value, function_label(target)))
    refs = getReferencesTo(table)
    for ref in refs:
        println("  XREF %s type=%s" % (ref.getFromAddress(), ref.getReferenceType()))

println("")
println("Export complete. Correlate TypeDescriptor + constructor XREFs before assigning classes/slots.")
