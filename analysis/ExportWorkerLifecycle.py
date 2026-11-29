#@category FaceShift
#@runtime PyGhidra
# Export focused worker/thread lifecycle evidence from the loaded FaceShift PE.
# This is evidence collection only: it does not assign semantic names or
# decide which loop is the active SensorDriverThread entry point.

TARGETS = [
    ("SensorDriverThread callback thunk A", 0x18051d9f0),
    ("SensorDriverThread callback thunk B", 0x18051da00),
    ("Thread destructor thunk/call target", 0x18051c820),
    ("Thread deleting-destructor wrapper", 0x18051c960),
    ("Worker loop candidate A", 0x18051d7e0),
    ("Worker loop candidate B", 0x18051d990),
    ("Periodic sensor dispatch", 0x18051d500),
    ("Queue enqueue", 0x18051d6c0),
    ("SensorDriver state constructor and signal layout", 0x18051c1d0),
    ("SensorDriver constructor / owner", 0x18051c4c0),
    ("SensorDriverThread constructor", 0x18051bf60),
    ("Boost.Bind closure construction helper", 0x18051da20),
    ("First signal subscription helper", 0x18051cdb0),
    ("Second signal subscription helper", 0x18051ce20),
    ("Thread object cleanup", 0x18051c600),
    ("SensorDriver destructor", 0x18051c7b0),
    ("MSKinectSensorDriver shared-pointer factory", 0x1804fee90),
    ("MSKinectSensorDriver derived constructor", 0x180503a10),
    ("MSKinectSensorDriver device discovery / registry update", 0x180506250),
    ("MSKinectSensorDriver SDK interface release candidate", 0x180506be0),
    ("MSKinectSensorDriver deleting destructor", 0x180504d60),
    ("Boost.Signals2 void() dispatch helper", 0x1805049e0),
    ("Boost.Signals2 string-signal dispatch helper", 0x180504760),
]

def describe_function(a):
    f = getFunctionAt(a)
    if f is None:
        f = getFunctionContaining(a)
    if f is None:
        return "<no containing function>"
    return "%s [%s - %s]" % (f.getName(), f.getEntryPoint(), f.getBody().getMaxAddress())

def dump_instructions(start, count):
    ins = getInstructionAt(start)
    if ins is None:
        println("    <no instruction at address>")
        return
    for i in range(count):
        if ins is None:
            break
        raw = ins.getBytes()
        hexbytes = "".join(["%02x" % (b & 0xff) for b in raw])
        println("    %s  %-24s  %s" % (ins.getAddress(), hexbytes, ins))
        for ref in getReferencesFrom(ins.getAddress()):
            println("        -> %s  %s" % (ref.getToAddress(), ref.getReferenceType()))
        ins = ins.getNext()

for label, value in TARGETS:
    a = toAddr(value)
    println("")
    println("===== %s @ %s =====" % (label, a))
    println("    function: %s" % describe_function(a))
    println("    disassembly:")
    dump_instructions(a, 24)
    println("    incoming references:")
    refs = getReferencesTo(a)
    seen = set()
    for ref in refs:
        src = ref.getFromAddress()
        owner = getFunctionContaining(src)
        owner_name = owner.getName() if owner is not None else "<no function>"
        key = (str(src), owner_name, str(ref.getReferenceType()))
        if key not in seen:
            seen.add(key)
            println("      %s  %s  from %s" % (src, ref.getReferenceType(), owner_name))

println("")
println("Worker lifecycle export complete. Verify call paths and actual thread semantics before implementation.")
