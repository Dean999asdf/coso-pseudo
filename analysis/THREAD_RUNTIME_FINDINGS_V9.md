# FS-1_COMMON.DLL — Thread lifecycle findings (V9)

Date: 2026-11-29  
Source: `analysis/v9.txt`, generated from Ghidra on the user's copy of `fs-1_common.dll`.

## Confirmed import mapping

The V9 symbol inventory and IAT labels establish these exact mappings:

| IAT slot | Imported symbol |
|---|---|
| `0x1800190F8` | `_Thrd_equal` |
| `0x180019100` | `_Thrd_current` |
| `0x180019210` | `_Thrd_detach` |
| `0x180019218` | `_Thrd_join` |
| `0x180019220` | `_Cnd_broadcast` |
| `0x180019298` | `_Mtx_unlock` |
| `0x1800192A0` | `_Mtx_lock` |
| `0x180019208` | `_Throw_Cpp_error` |
| `0x180019290` | `_Throw_C_error` |

The imported-symbol inventory does **not** show an imported `_Thrd_create`. Therefore the thread-creation backend must not be described as a direct call to that import.

## Confirmed lifecycle functions

### `run_wrapper` — `0x180012E80`

1. Calls the object's virtual function at vtable offset `+0x10`.
2. Locks the thread-state mutex at `state+0x20`.
3. Sets `state+0x10 = 1` after the virtual function returns.
4. Unlocks the mutex.
5. Calls `_Cnd_broadcast(state+0x18)`.

This is strong evidence that `state+0x10` is a completion flag and that the condition variable wakes waiters when the worker body returns. The flag's exact type is byte-sized in this code.

### `wait` — `0x180013000`

1. Locks the same state mutex.
2. Checks for a thread object/handle at `*state` and a state field at `handle+8`.
3. If the supplied timeout argument is negative, unlocks the mutex and calls helper `0x180012D80`.
4. For nonnegative timeout, calls helper `0x180012930` with the condition-variable address (`state+0x18`), mutex, timeout, and owning Thread object.
5. Checks `state+0x10`. If still zero after the wait path, constructs and throws the message `The thread does not terminate`.
6. On the completed path, calls helper `0x180012D30`.
7. Cleans up the temporary thread-state object through `0x180012E20`.

The exact timeout units and all helper contracts still need to be confirmed from their complete callees. Do not assume milliseconds until verified.

### `0x180012D80` — join helper

The function calls the IAT slot `0x180019218`, which V9 labels `_Thrd_join`, at `0x180012DF4`. It passes a local copy of the thread-handle structure and a zero second argument. It then clears the helper object's state field.

This directly confirms that this helper performs the CRT join operation.

### `0x180012D30` — detach helper

The function calls IAT slot `0x180019210`, labelled `_Thrd_detach`, at `0x180012D57`, then clears its state field.

This is a separate detach path. It must not be confused with the join path.

### `start` — `0x180012EF0`

1. Locks `state+0x20`.
2. If an existing thread handle is present, unlocks and calls `wait(this, 0)`.
3. Resets `state+0x10 = 0`.
4. Builds a callable containing `run_wrapper` and the Thread object pointer.
5. Calls `0x18000AA40(state, callable)`.
6. Releases the temporary callable and unlocks the mutex.

The call to `0x18000AA40` is the unresolved creation backend. V9 lists a call reference from `0x18000B7C9` as well as the call from `start` at `0x180012FA5`. Its exact implementation has not yet been safely established.

## Implications for the Kinect worker reconstruction

The Kinect DLL's derived worker constructs the common `fs::Thread` base at worker offset `+0x28`, and its destructor calls the common base destructor through the import thunk. This means the Kinect worker delegates actual thread management to `FS-1_COMMON.DLL`.

The implementation should therefore preserve the base-thread lifecycle contract rather than inventing a separate thread mechanism:
- worker body is invoked through the virtual slot at `+0x10`;
- completion is published under the common-state mutex;
- waiters are notified by condition-variable broadcast;
- joining and detaching are distinct operations;
- the derived worker's owner pointer and callback/shared-pointer fields remain separate from the common Thread state.

## Still unresolved

- Full body and contract of `0x18000AA40` (creation backend).
- Meaning and units of the timeout passed to `wait`.
- Whether `start(this)` calling `wait(this, 0)` is a zero-time poll or a special timeout convention; inspect `0x180012930` and exception path before interpreting.
- Exact ownership semantics of the thread-handle wrapper and its cleanup helpers.
- Whether the local `fs-1_common.dll` exactly matches the Faceshift build represented by the Kinect plugin DLL.

No plugin implementation or ABI change should be made solely from these findings.
