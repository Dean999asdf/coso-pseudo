# Ghidra export review — 2026-11-29

Source exports produced by the Java GhidraScript tools against `fs-1_MSKinectSensorPlugin.dll`:
- `ExportMsvcRttiVtables.txt`
- `ExportWorkerLifecycle.txt`

Both scripts completed successfully (their output ends with `Finished!`). The raw outputs are retained alongside this review.

## Confirmed RTTI / vtable results

### SensorDriverThread

The candidate vftable at `0x1805cd3d8` is now positively identified by its COL TypeDescriptor as `fs::SensorDriverThread`. Its CHD reports one base class, `fs::Thread`.

| Slot | Target | What is established |
|---|---:|---|
| +0x00 | `FUN_18051c960` | deleting-destructor wrapper |
| +0x08 | `FUN_18051d7d0` | virtual entry; target body/thunk relationship still needs disassembly |
| +0x10 | `FUN_18051d990` | virtual entry; body at this address checks `[this+0x10]` and branches to `FUN_18051d7e0` when non-null |

The loop body `FUN_18051d7e0` is confirmed as the substantial worker routine from disassembly: it checks the stop-like byte at captured context +0x21, waits on the queue, dispatches queued work, and invokes periodic sensor dispatch. The exact relationship between vtable slot +0x08 and this body must be resolved by exporting the short entry at `0x18051d7d0` and inspecting its instructions. Do not label the slots as start/stop/run yet.

### SensorDriver

The candidate at `0x1805cd3f8` has TypeDescriptor `fs::SensorDriver`; its three slots are `_purecall` placeholders. Constructor `FUN_18051c4c0` writes this table into the object. It is not the worker's run vtable.

### Callback thunks

The constructor references to `LAB_18051d9f0` and `LAB_18051da00` now have raw instructions:

- `0x18051d9f0`: reads a 32-bit value from owner/state +0x4c and writes it to worker +0x40.
- `0x18051da00`: if owner/state +0x28 is null, reads a 32-bit value from owner/state +0x48 and writes it to worker +0x40; otherwise it leaves worker +0x40 unchanged.

This proves the thunks update the worker's +0x40 field conditionally/from state. It does not yet prove the semantic unit of the value. The worker loop loads +0x40 into a register before its queue wait; inspect the complete call sequence to verify exactly how it is passed as the wait timeout. These thunks are not evidence of thread start/stop themselves.

### Thread destructor remains unresolved

`FUN_18051c820` is a six-byte jump through IAT slot `0x1805c9608` (external ordinal 0x0e). The export also shows `FUN_18051c960` calling that same IAT slot. The actual imported target and its semantics are not decoded, so stop/wakeup/join guarantees remain unproven.

## Implementation implications

- The raw vtable/RTTI export closes the previous blocker of not knowing which candidate table belongs to SensorDriverThread.
- It does **not** yet establish the full Thread base vtable, thread startup, shutdown, or safe join sequence.
- Keep native libfreenect2 adapter implementation and teardown blocked on those unresolved lifecycle guarantees.
- Overall project estimate remains ~55%; these are static reverse-engineering results, not implementation/build/runtime validation.

## Next Ghidra export

1. Disassemble `0x18051d7d0` (the exact vtable slot +0x08 entry) and `0x18051d7e0` together.
2. Export the full `FUN_18051d7e0` body or at least its queue wait call setup, including the use of worker +0x40.
3. Resolve IAT slot `0x1805c9608` to the imported symbol/DLL and identify the relevant Thread base destructor implementation.
4. Export the `fs::Thread` base subobject vftable/RTTI and all constructor writes to worker +0x28.
5. Trace writes to state +0x28, +0x48 and +0x4c and signal emissions at +0x50/+0xd0 to determine why timeout changes occur.
