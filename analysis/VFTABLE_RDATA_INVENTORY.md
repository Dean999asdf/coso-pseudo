# Ghidra .rdata / vftable inventory — 2026-11-29

Source: `faceshift_ghidra_dump.txt`, blob SHA `152e492fc407a8c86805a4bc15b6c923cc2a3ed2` (5,386,553 bytes). The full blob was read directly. Image base `0x180000000`; .rdata block `0x1805c9000–0x180641fff`.

## What this dump actually provides

- The SYMBOLS section labels many `vftable_meta_ptr` / `vftable` pairs.
- The RDATA section records the pointer immediately before each vftable (the COL pointer), and summarizes the vftable body as `pointer[N] | null`.
- The pointer-array length gives a slot count, but the individual function-pointer QWORD values are **not present in this export** (they are collapsed to null). Therefore this is not yet enough to name the virtual methods or implement an ABI-compatible table.
- RTTI TypeDescriptors are present, including `.?AVMSKinectSensor@fs@@` at `0x18064c8f0`, `.?AVSensorDriverThread@fs@@` at `0x18064df60`, and `.?AVThread@fs@@` at `0x18064df90`. Their corresponding COL/CHD/BCA records are declared, but the actual field values are not serialized in this dump; TypeDescriptor presence alone does not map a class to a specific vftable.

## Confirmed class-specific evidence

- `FUN_18050b770` in `coso.pseudo.part-047` explicitly writes `fs::MSKinectSensor::vftable` to the object primary vptr. Its exact .rdata address is not recoverable from the current text dump because the symbolic reference is not resolved to an address in the pseudocode.
- `FUN_18051bf60` in `coso.pseudo.part-048` constructs `fs::Thread` at worker subobject offset +0x28 and then writes `fs::SensorDriverThread::vftable` there. The class TypeDescriptors exist in the dump, but the exact vtable addresses and slot values are not serialized.
- `FUN_1804fef70` in `coso.pseudo.part-047` writes the symbol `fs::MSKinectSensorPlugin::vftable` at object offsets +0 and +0x10. Two nearby five-slot vftable candidates exist at `0x1805cbcf0` (COL pointer `0x18060b018`) and `0x1805cbd20` (COL pointer `0x18060a8b8`). This pair is a plausible match for the two plugin vptrs, but the current pseudocode uses the same symbolic label for both writes and the COL contents are omitted, so do not assign the two addresses to primary/secondary subobjects yet.

## Relevant candidate vftable records in .rdata

These are **candidate addresses**, not class assignments unless explicitly stated above. At each address the preceding QWORD is the exported COL pointer; the vftable body is summarized as a null pointer array of the given length.

| Candidate vftable | COL pointer | Exported slots |
|---|---:|---:|
| `0x1805cbcf0` | `0x18060b018` | 5 |
| `0x1805cbd20` | `0x18060a8b8` | 5 |
| `0x1805cccf0` | `0x18060b018` | 7 |
| `0x1805ccd30` | `0x18060af20` | 4 |
| `0x1805ccd58` | `0x18060b090` | 4 |
| `0x1805ccd80` | `0x18060b200` | 4 |
| `0x1805ccda8` | `0x18060b110` | 7 |
| `0x1805ccde8` | `0x18060b188` | 7 |
| `0x1805cce28` | `0x18060b280` | 4 |
| `0x1805cce50` | `0x18060b300` | 4 |
| `0x1805cce78` | `0x18060b400` | 5 |
| `0x1805ccea8` | `0x18060b480` | 5 |
| `0x1805cced8` | `0x18060b500` | 5 |
| `0x1805ccf08` | `0x18060b580` | 5 |
| `0x1805ccf38` | `0x18060b380` | 7 |
| `0x1805ccf78` | `0x18060b600` | 7 |
| `0x1805ccfb8` | `0x18060b680` | 7 |
| `0x1805cd3d8` | `0x18060b7f8` | 3 |
| `0x1805cd3f8` | `0x18060b7d0` | 3 |
| `0x1805cd418` | `0x18060b8c8` | 6 |
| `0x1805cd450` | `0x18060b700` | 6 |
| `0x1805cd488` | `0x18060b8f0` | 4 |
| `0x1805cd510` | `0x18060b970` | 6 |

Caution: the dump contains other vftables throughout .rdata. This list is a focused inventory around the Kinect/driver data region, not an exhaustive class map. Some candidate COL pointers repeat (e.g. `0x18060b018`); preserve that fact rather than deduplicating the tables.

## Required next Ghidra export

Run a Ghidra script against the original loaded PE and export for each vftable:
1. vftable address and each QWORD entry (raw absolute target after relocation, plus function/symbol name if available);
2. the full COL fields: signature, offset, cdOffset, TypeDescriptor RVA, CHD RVA, and decoded absolute targets;
3. CHD fields and every BaseClassDescriptor entry, including each TypeDescriptor and PMD (mdisp/pdisp/vdisp);
4. constructor xrefs to each vftable address.

Also export raw QWORDs for `0x1805cbcf0`, `0x1805cbd20`, the candidate cluster `0x1805cccf0–0x1805ccfb8`, and `0x1805cd3d8–0x1805cd510`. Do not implement virtual dispatch until the target arrays and class association are established.

## Status

This is a static dump-format and symbol inventory, not a new binary patch or runtime test. No source code, DLL, or Release V1.0 was modified. Overall project estimate remains ~55%.


## Additional worker-loop cross-reference — 2026-11-29
- Both `FUN_18051d7e0` and `FUN_18051d990` execute a stop-byte-controlled loop, wait/pop via queue vtable offset +0x10, execute returned callable via callable vtable offset +0x10, and perform periodic driver/sensor dispatch on timeout.
- `FUN_18051d500` traverses the sensor registry under mutex and invokes each sensor's virtual slot at vptr+0x08 only when `FUN_18051b540` returns true.
- `FUN_18051b540` reads nested+0x6D under nested mutex +0xA0. Treat as a gating state byte, not a proven semantic name.
- These offsets belong to the queue and callable objects, not necessarily the SensorDriverThread vtable. The worker thread's actual virtual run slot still needs raw vtable entries and thread-start xrefs.
- `fs::Thread::~Thread` at `0x18051c820` is an unresolved jump thunk; signal connections are released before it is called, but join/wakeup semantics remain unknown.
