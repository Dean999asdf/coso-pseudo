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


## 2026-11-29 — Focused teardown export (V2)

Source: `analysis/ExportThreadTeardown.txt`, produced by `ExportThreadTeardownV2.java`. The V2 run completed successfully. The same log also contains a stale compile error from the older `ExportThreadTeardown.java`; that error did not prevent V2 from running.

### Confirmed destructor chain

- `FUN_18051c7b0` (`SensorDriver` destructor) first restores the driver vftable at `this+0`, then reads worker pointer `this+0x10`. If non-null, it calls `FUN_18051c600(worker)` and frees the worker allocation. It then reads state pointer `this+0x08`; if non-null, it calls `FUN_18051c6b0(state)` and frees that allocation.
- `FUN_18051c600` releases shared/connection holders at worker offsets `+0x60` and `+0x50` using atomic reference-count decrements and virtual disposal calls. It then calls the external Thread destructor thunk at `0x18051c820` with `RCX = worker+0x28`, i.e. the embedded `fs::Thread` base subobject. Finally it cleans up the worker's string-like member at `+0x10/+0x18` and clears the first byte.
- This confirms destruction order at the object level: worker cleanup (including its Thread base destructor call) precedes state destruction. It does **not** prove that the worker has been stopped, awakened, or joined before its storage is released.

### Thread destructor import still unresolved

- `0x18051c820` is a six-byte tail jump through IAT slot `0x1805c9608`, represented by Ghidra as `EXTERNAL:0000000e`.
- The same IAT slot is called by `FUN_18051c960` (deleting-destructor wrapper) and by `FUN_18051c600` (worker cleanup).
- The export does not reveal the imported DLL/name or implementation semantics. Do not call this a join, detach, stop, or wait operation until the PE import entry is decoded.
- `0x18051d7d0`, the derived vtable +0x08 entry, is only `RET 0`. The substantial loop begins at `0x18051d7e0`; the short entry is not itself the loop body. The other derived vtable entry at +0x10 remains `FUN_18051d990`, previously observed to test `[this+0x10]` and branch to `FUN_18051d7e0` when non-null.

### Important caution

The teardown code releases callback connection holders before calling the Thread base destructor. That is an observed ordering, not proof of synchronization. The queue/state destructor later drains queued tasks and releases sensor shared_ptrs, but no wake/join guarantee is established by this output.

### Next evidence required

1. Export the full function containing `0x18051c840` (the code immediately after the two short import thunks) and any related Thread base methods; the current dump only spills into it for a few instructions.
2. Decode PE import descriptor/thunk entry corresponding to IAT `0x1805c9608` / external ordinal 0x0e, including DLL and imported name/ordinal.
3. Export constructor writes and the actual base-subobject vftable/RTTI for `fs::Thread` at worker `+0x28`.
4. Trace the actual thread creation/start call and any stop flag/event writer before implementing teardown.


## 2026-11-29 — Thread base/import follow-up V3

Source: `analysis/ExportThreadBaseV3.txt`; script completed with `V3 export complete`. The log also reports an unrelated stale compile failure for the old `ExportThreadTeardown.java`; V3 itself ran successfully.

### Imported Thread base constructor/destructor

- In `FUN_18051bf60`, the base subobject address `worker+0x28` is passed to IAT slot `0x1805c9600`, whose external symbol is `Thread`. Immediately afterward, the derived `fs::SensorDriverThread` vftable pointer `0x1805cd3d8` is written to `worker+0x28`.
- The matching base destructor thunk `FUN_18051c820` jumps through IAT `0x1805c9608`, whose external symbol is `~Thread`.
- This proves that both base constructor and destructor are imported external functions. The V3 output does not identify their supplying DLL or implementation semantics. In particular, the destructor's name alone does not prove join/wait/stop behavior.
- Constructor then writes owner pointer at `worker+0x38`, argument at `worker+0x40`, and registers the two signal callbacks. No explicit thread-start call appears in the derived constructor body. The imported base constructor could still perform internal work; its implementation must be resolved before concluding no thread is started.

### Adjacent function and ownership helper

- `FUN_18051c840` is not a thread teardown routine. It manipulates a shared-pointer-like member at object offset `+0x18`, compares source/destination pointers, and invokes virtual reference-count disposal/copy operations. Treat it as an ownership assignment helper, not a stop/join implementation.
- `FUN_18051c830` is the imported `_Mtx_destroy` thunk; its multiple references are mutex cleanup paths and do not identify the Thread destructor behavior.

### Updated next gate

Resolve the external-library association and imported symbol metadata for `Thread` at `0x1805c9600` and `~Thread` at `0x1805c9608`. Then inspect the supplying library or corresponding exported code for constructor/destructor behavior and identify any start/stop/wait methods. Until then, safe thread lifecycle remains unproven.


## 2026-11-29 — Thread import provider resolved (V4/V5)

Sources: `ExportThreadImportsV4.txt` and `ExportThreadImportOwnersV5.txt`.

V4 successfully enumerated the external library names and identified `FS-1_COMMON.DLL` as one of the seven imported libraries. Its generic iterator reported -1 for that library, so V4 did not itself enumerate the Thread locations reliably.

V5 queried the two known external addresses directly and returned one FunctionSymbol at each:

| External address | Symbol | Provider | Original decorated name |
|---|---|---|---|
| `EXTERNAL:0000000d` | `Thread` | `FS-1_COMMON.DLL` | `??0Thread@fs@@QEAA@XZ` |
| `EXTERNAL:0000000e` | `~Thread` | `FS-1_COMMON.DLL` | `??1Thread@fs@@UEAA@XZ` |

Both symbols are in Ghidra namespace `FS-1_COMMON.DLL::fs::Thread`. This definitively identifies the import provider and decorated names. It does not provide the method bodies. The V5 `getAddress` values are Ghidra external-location addresses and must not be treated as implementation addresses within the provider DLL.

### Updated next evidence gate

1. Obtain the exact `FS-1_COMMON.DLL` matching the analyzed `fs-1_MSKinectSensorPlugin.dll` build.
2. Import it into Ghidra and locate/decompile the decorated Thread constructor and destructor.
3. Export the `fs::Thread` base vftable/RTTI and all relevant start/stop/wait/join methods and their callers.
4. Establish whether the base constructor starts the OS thread and whether destruction waits for termination or requires an explicit stop/wakeup.
5. Keep worker teardown implementation blocked until those semantics are demonstrated.

No native adapter, build, plugin load, or Kinect runtime test occurred. Overall estimate remains ~55%.
