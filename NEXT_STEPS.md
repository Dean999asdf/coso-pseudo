> **CURRENT SESSION ANCHOR (~55%):** Continue the native Kinect v2 → libfreenect2 → FaceShift plugin path. OpenNI2 and Unity are excluded. Older OpenNI2 tasks below are historical and must not be executed. No native bridge implementation/build/integration test has been completed yet. The active task is acquisition-worker lifecycle and depth/color stream identification.

# Next Steps — FaceShift Kinect v2

## Immediate priority: restore exact reverse-engineering position
1. Open the Ghidra project for the original MSKinectSensorPlugin.dll.
2. Export/copy the complete decompilation of FUN_18050b770.
3. Export/copy the complete decompilation of FUN_18050b880.
4. Include callers, callees, XREFs, and relevant structure/member offsets for both functions.
5. Determine whether either function starts/stops a listener, registers callbacks, creates a sensor object, or manages frame delivery. Do not assume based only on names/addresses.
6. Map the 18050b896 instruction to its containing function and inspect the surrounding basic block and all writes/reads to object offset +0x28.

## Runtime / OpenNI2 checks
1. Keep Protonect closed before testing the OpenNI2 driver (avoid competing device handles).
2. Run NiViewer and record whether the Kinect is enumerated, and whether RGB and depth streams both start.
3. Record actual stream modes/resolutions, timestamps, frame rates, and errors.
4. Then test FaceShift and capture its exact log / crash stack.
5. If debugging, get the current module base with lm m fs_1_OpenNI2SensorPlugin; set breakpoints using base + RVA to account for ASLR.

## Depth crash investigation
- Inspect the caller path around the depth-data getter in FUN_18051a3a0.
- Identify which frame capability/stream flag enables the depth path.
- Verify whether the depth pointer is null, invalid, stale, or a format/stride mismatch at runtime.
- Compare FaceShift's requested depth mode with the OpenNI2 driver-supported modes.
- Do not patch the assertion until the producer/consumer contract is understood.

## Completion criteria
- FaceShift enumerates the Kinect v2.
- RGB stream initializes and remains stable.
- Depth stream initializes and remains stable in the mode FaceShift requests.
- Frames reach FaceShift without null/invalid depth assertions or dumps.
- Facial tracking runs continuously through a sustained test.
- Record a reproducible build/configuration and regression test.

## New immediate tasks from 2026-11-28 pseudocode inspection
1. In Ghidra, inspect the complete caller at/near `18050c...` that allocates `0x2a8` bytes and calls `FUN_18050b770`. Capture its name, full prototype, callers, and XREFs.
2. Inspect all reads/writes of the helper object's offsets `+0x28`, `+0x2C`, `+0x30), and `+0x38`. Identify which buffer is depth/color by following consumers and copy/convert routines.
3. Inspect all call sites of `FUN_18050b880` and confirm the true calling convention/argument count; Ghidra's current prototype appears incomplete relative to the call site.
4. Find the vtable entries for `fs::MSKinectSensor` and identify start/stop/listen/frame callbacks. This is the route to the original listening question.
5. Compare the actual OpenNI2 modes advertised by the freenect2 driver against the modes requested by FaceShift; do not assume that the 640x480 internal allocation is necessarily the requested sensor mode.

## Follow-up tasks from Sensor base constructor
1. Resolve `fs::MSKinectSensor::vftable` and list each slot with function address/prototype. Prioritize slot `+0x10` (called by settings callbacks), plus start/stop and frame callback methods.
2. Inspect `FUN_180521340` and `FUN_1805213a0` to determine what setting data is changed and why callbacks differ.
3. Inspect the functions that connect Boost.Signals2 objects created in `FUN_180516c20`; identify event names/consumers and whether any signal starts/stops frame acquisition.
4. Trace the `Stream RGB`, `Stream Depth`, `Stream IR` settings into the MS Kinect helper object and compare the selected stream modes with OpenNI2 advertised modes.
5. Locate the native plugin's frame-arrival entry point and confirm whether it is a callback, polling loop, or worker thread.

6. **Required Ghidra data-view task:** locate the global symbol `fs::MSKinectSensor::vftable` in the Listing/Symbol Tree (not just decompiler text), export the pointer array and all target addresses. The current chunk contains constructor/destructor references but not the table entries.
7. Once slot targets are available, map slot `+0x10` first, then identify start/stop/listen/frame delivery methods.
8. Keep the destructor finding: helper buffers at `+0x30` and `+0x38` are freed by `FUN_18050c4b0`, confirming helper ownership.


## New evidence-driven tasks — 2026-11-28
1. Trace the concrete frame object passed to FUN_18051a3a0. Recover its vtable and map slots +0x10 (width), +0x18 (height), +0x40 (depth pointer), +0xA8 (timestamp), +0xC8 (frame index/sequence), and +0xD8 (frame operation). These offsets are confirmed call sites in FUN_18051a3a0; semantic details beyond width/height/depth need verification.
2. Find all callers / signal connections that invoke FUN_18051a3a0, to identify the concrete frame producer and callback entry point.
3. Resolve the MSKinectSensor virtual slot +0x10 used by FUN_180515b30/FUN_180515bc0 after setting changes. This is an apply/reconfigure callback, not yet identified as stream startup.
4. For the OpenNI2 bridge, verify depth stream is actually enabled and each acquired frame returns a non-null depth pointer with valid dimensions and lifetime. Record exact OpenNI pixel format, stride, dimensions, and timestamp.
5. Compare OpenNI depth dimensions with the FaceShift frame contract; never assume 640x480 allocation means Kinect depth is 640x480. Kinect v2 native depth is typically 512x424, and any resize/conversion must be explicit and stride-aware.
6. Do not bypass Sensor.cpp's invalid-depth assertion with a dummy pointer or disabled check. Fix the producer contract.

### Concrete assertion contract
- In FUN_18051a3a0, when depth processing is active and cutoff > 0, frame virtual getter +0x40 must return a valid depth pointer.
- Width and height are read through frame virtual slots +0x10 and +0x18; depth processing consumes width*height samples.
- A valid pointer must remain alive through the entire synchronous processing call.

## New immediate tasks — original RGBDFrame producer (2026-11-28)
1. Inspect all branches in FUN_180510d40 that guard frame creation and depth/color buffer population. Determine when helper buffers +0x30 and +0x38 are allocated, resized, and populated, and what happens when their source stream is absent.
2. Inspect FUN_180509460 and FUN_180509370 to identify the dimensions and validation behavior used for depth and color image construction.
3. Resolve fs::RGBDFrame::vftable in Ghidra Listing/Data view. Map virtual slots used by FUN_18051a3a0, especially +0x10, +0x18, +0x40, +0xA8, +0xC8, +0xD8, and verify which getter returns the depth storage set by FUN_180524190.
4. Inspect FUN_18052ad00 and FUN_18052ab60 to identify exact copy/ownership behavior for the depth and color image setters. Confirm whether they retain a shared buffer, copy it, or can leave the corresponding plane empty.
5. Check whether FUN_180510d40 is called only for the original MS Kinect implementation or is part of a reusable sensor path; do not assume it is the OpenNI2 bridge.
6. Keep the integration milestone checks: verify freenect2 OpenNI2 device enumeration in NiViewer, then FaceShift enumeration, then both streams and sustained tracking. Do not count reverse-engineering evidence as a runtime pass.


## Follow-up tasks — typed image plane semantics
1. Inspect FUN_180528bf0 to determine the behavior when a null depth/color image is supplied to an accessor setter.
2. Inspect FUN_1805283f0 and FUN_180528310, plus the virtual update method at accessor slot +0x20, to establish whether image data is copied, shared, or referenced.
3. Inspect the three dimension/stride arguments passed into FUN_180509460 and FUN_180509370 and map them to Image<float,1> and Image<unsigned_char,3> constructors.
4. Trace the frame virtual getter +0x40 to the Image<float,1> accessor created by the depth setter. This is the direct route to proving whether the invalid-depth assertion can arise from absent depth image state.


## Authoritative architecture / implementation plan — 2026-11-28
- Selected: native FaceShift plugin consuming libfreenect2 directly.
- Excluded: OpenNI2 bridge, freenect2-openni2.dll, NiViewer validation path, Unity.
- Preserve original FaceShift downstream frame processing where possible; replace/reimplement device-specific MSKinect acquisition and synchronization.
- Target current planning estimate: ~55% overall (MSKinect architecture 85%, buffers/synchronization 80%, bridge design 70%, bridge implementation 0%, integration tests 0%).

### Next native-plugin tasks
1. Resolve which of FUN_18050f3e0 and FUN_18050f2e0 corresponds to depth vs color by tracing device vtable slot +0x48 setup, stream handles, and callers. Confirm exact helper buffer/flag/metadata offsets in Listing.
2. Map FUN_180510990 synchronization semantics, timestamp units, tolerance global DAT_1805cbb70, and reset/clear lifecycle for flags +0x40/+0x41.
3. Trace creation/destruction and worker-thread ownership for the acquisition state object at param_1 + 0x2a0; identify where the two acquisition routines are launched and stopped.
4. Identify the exact legacy buffer dimensions, stride, pixel formats, and calibration expected by FUN_180510d40 / FUN_18050fb20.
5. Design the libfreenect2 acquisition worker and frame handoff to populate the legacy-compatible buffers safely; keep frame references alive until copy completion and synchronize paired timestamps.
6. Verify libfreenect2 depth units/representation and color format, then implement explicit conversions to the verified legacy format. Do not assume the observed ushort >> 3 operation can be reversed without calibration evidence.
7. Preserve FUN_180510d40 and FUN_18051a3a0 as downstream processing candidates unless further analysis proves they depend on MSKinect-specific state.
8. Implement in a separate native plugin source tree; do not modify original binaries or Release V1.0.
9. Compile x64 against the exact FaceShift plugin ABI/runtime dependencies, then test device discovery, RGB, depth, synchronization, and sustained tracking.

Do not resume OpenNI2 tasks. Historical OpenNI2 entries elsewhere in this file are obsolete for the selected architecture.

 
## Session continuity / percentage guardrail — 2026-11-28

- Carry forward **~55% overall** as the current planning estimate. This supersedes older 35% and 60% estimates in historical notes; do not silently change it.
- Breakdown: MSKinect architecture ~85%; buffers/synchronization ~80%; native bridge design ~70%; implementation 0%; integration/runtime tests 0%.
- Do not count reverse-engineering alone as implementation or integration progress. Increase the estimate only when a concrete milestone has supporting evidence (source, successful build, runtime log, or reproducible test as appropriate).
- First active task: trace construction, launch, shutdown, and ownership of the two acquisition workers around param_1 + 0x2a0; identify depth vs color for FUN_18050f3e0 / FUN_18050f2e0 through callers and stream setup.
- After each substantial work batch, append findings to TECHNICAL_LOG.md, revise this task list, and update PROGRESS.md if warranted. Record whether code was changed, compiled, or tested. Git commits—not chat continuity—are the durable record.

## Lifecycle follow-up — 2026-11-28
1. Export the complete `fs::MSKinectSensor::vftable` pointer array from Ghidra Listing/Data. Map the entries to `FUN_18050f000` (start/setup candidate), `FUN_18050fac0` (stop candidate), and other lifecycle methods. Do not assume their virtual slots yet.
2. Resolve the concrete device interface behind helper `*param_1`: identify the implementations of device vtable slots +0x18, +0x20, +0x30, +0x38, +0x48, and +0x50. In particular, map stream selectors 4 and 1 to their actual stream types before naming either depth or color.
3. Find the owner/dispatcher for `FUN_18050f3e0` and `FUN_18050f2e0`. The inspected chunk contains event creation and waits but no explicit thread creation or event signaling. Search callback registration, scheduler/task vtables, and all callers of `FUN_180510d40`.
4. Resolve whether the generic `fs::Sensor` task lifecycle (`FUN_1805195c0`, `FUN_180519960`, `FUN_180519cc0`) invokes the frame-update callback or merely manages unrelated background work.
5. Inspect callers of `FUN_180513240`; it locks the sensor mutex and invokes both waiters with zero timeout, suggesting a manual/nonblocking poll path but not yet proving its purpose.
6. Confirm shutdown ordering: device stop at slot +0x20, event handle closure, waiter termination/join (if any), and helper buffer release in `FUN_18050c4b0`.
7. Keep the global estimate at ~55% until a concrete implementation/build/integration milestone changes. No code/build/runtime test has been completed yet.


## Stream identity and update-path findings — 2026-11-28
1. Treat `FUN_18050f3e0` as the depth waiter and `FUN_18050f2e0` as the color waiter. This is supported by their distinct destination buffers (+0x30 / +0x38), buffer allocation sizes (2 / 4 bytes per pixel), and the typed downstream consumers in `FUN_180510d40`.
2. Treat stream selector 4 as the depth-associated stream and selector 1 as the color-associated stream only within the FaceShift wrapper's setup order; do not assume these are Kinect SDK enum values.
3. Trace the outer caller/scheduler that invokes `FUN_180510d40`; this is the remaining key to understanding whether the generic `fs::Sensor` task object owns the update loop.
4. Obtain the actual `fs::MSKinectSensor::vftable` pointer array from Ghidra Listing/Data (the pseudocode text export shows references to the vtable symbol but not the read-only pointer array). Map start/setup, stop, update, and explicit poll methods to slots.
5. Resolve event signaling and the concrete device-interface implementations behind vtable slots +0x18/+0x20/+0x30/+0x38/+0x48/+0x50.
6. Inspect `FUN_180513240` callers to establish the role of its nonblocking color/depth poll path.
7. Keep ~55% global estimate unchanged; this is reverse-engineering progress, not native implementation or integration. No source implementation/build/runtime test has been completed.


## Generic SensorDriver worker found in part-048 — 2026-11-28
1. Map `fs::SensorDriverThread::vftable` entries from Ghidra Listing/Data to `FUN_18051d7e0`, `FUN_18051d990`, and the Thread base methods.
2. Trace the +0x08 virtual call in `FUN_18051d500`: identify the concrete registered object type and determine whether its dispatch reaches `FUN_180510d40` or a different sensor update method.
3. Trace how MSKinect sensor instances are registered in the collection traversed by `FUN_18051d500`; inspect callers of the registry insert/remove helpers.
4. Trace queue producer calls into `FUN_18051d6c0` and identify the callback payloads that get executed by the worker loop.
5. Relate the two callbacks/signals initialized by `FUN_18051bf60` (`FUN_18051cdb0`, `FUN_18051ce20`) to sensor start/stop/update lifecycle.
6. Keep vtable slot assumptions provisional until the actual read-only pointer arrays or xrefs are available.
7. Preserve ~55% estimate: this is framework reverse-engineering progress, not native bridge implementation or testing.


## SensorDriver dispatch narrowed to MSKinect update — 2026-11-28
1. Confirm from Ghidra's read-only data that `fs::MSKinectSensor::vftable[1]` (byte offset +0x08 after the first entry) points to `FUN_180510d40` or an adjustor/thunk that reaches it.
2. Find registry insert/remove helpers for the collection walked by `FUN_18051d500`; establish who registers the MSKinectSensor and how shared ownership protects it during dispatch.
3. Trace calls that schedule/trigger `FUN_18051d500` and the SensorDriverThread start/stop methods. Keep the periodic pass distinct from queued callback execution until proven linked.
4. Confirm destructor/shutdown ordering: stop device streams (`FUN_18050fac0`), stop/join generic driver thread, unregister sensor, then release helper buffers; verify actual order in call paths before implementing.
5. Design libfreenect2 producer/consumer integration around the update contract: valid synchronized RGB+depth pair, stable buffer lifetime through conversion/ingest, correct timestamps, and no lock inversion.
6. Keep ~55% global estimate unchanged until code implementation/build/testing occurs.


## Worker-loop and teardown findings — 2026-11-28
1. Inspect the actual `fs::SensorDriverThread::vftable` data to decide between `FUN_18051d7e0` and `FUN_18051d990` as the worker entry, and map stop/start slots.
2. Resolve `LAB_18051d9f0` and `LAB_18051da00` (Boost.Bind thunks) to identify the exact SensorDriver member callbacks connected in `FUN_18051bf60`.
3. Inspect `fs::Thread::~Thread` and its start/stop/join implementation before asserting thread termination guarantees.
4. Find registry insertion/removal routines for the tree traversed by `FUN_18051d500`; establish whether entries own shared_ptrs and when unregister happens.
5. Trace `FUN_18050fac0` callers and the sensor destructor path to establish actual device-stop vs worker-stop ordering.
6. Only then specify libfreenect2 listener shutdown, queue drain, frame ownership, and sensor unregister order. No implementation/build/test yet; keep estimate ~55%.


## Worker/registry cross-check — 2026-11-28
1. Obtain the read-only `fs::SensorDriverThread::vftable` data and map the concrete entry to `FUN_18051d7e0` or `FUN_18051d990`; do not infer from similar bodies.
2. Find insertion/removal for the tree at driver-state offsets +0x20/+0x40 traversed by `FUN_18051d500`. Keep this distinct from the SensorSetting vector at driver/owner +0x38 populated by `FUN_18051b2c0` → `FUN_18051a230`.
3. Find callers/xrefs for `FUN_18051d6c0` (the actual BlockingQueue insertion routine). The textual part-048 export has no direct call site; inspect other chunks, indirect dispatches, and Ghidra Xrefs.
4. Resolve `LAB_18051d9f0` / `LAB_18051da00` by inspecting their thunk bytes/Listing and identify the bound SensorDriver member methods.
5. Inspect `fs::Thread` vtable and destructor implementation to establish start, stop, wake, and join guarantees; object destruction order alone is insufficient.
6. Confirm the concrete registered sensor type and vtable slot +0x08 target; current match to `FUN_180510d40` remains high-confidence but not formally proven.
7. Only after lifecycle/ownership is clear, specify the libfreenect2 listener shutdown, pending-frame drain, callback exclusion, unregister, and buffer release sequence. Keep estimate ~55%; no implementation/build/runtime test.


## SensorDriver callback wiring — 2026-11-28
1. Recover the machine-code/Listing body for `LAB_18051d9f0` and `LAB_18051da00` (including embedded member-function pointer constants); RTTI confirms the first wraps a `void()` member of `fs::SensorDriver`.
2. Find emit/call sites for Boost.Signals2 members at driver-state +0x50 and +0xd0. This should identify what the two callbacks actually do and whether either controls worker start/stop.
3. Map `fs::SensorDriverThread::vftable` from read-only data to choose the actual run-loop candidate and lifecycle overrides.
4. Inspect the base `fs::Thread` implementation and its vtable/destructor for actual start, stop, wake, and join behavior.
5. Continue to keep the SensorSetting vector at +0x38 separate from the sensor registry tree used by `FUN_18051d500` and the BlockingQueue object; find independent producers/removers for each.


## Worker timing and teardown follow-up — 2026-11-28
1. Inspect `fs::Thread::~Thread` and its vtable/overrides; `FUN_18051c600` delegates to it, so do not assume join semantics.
2. Trace object at driver-state +0xa0 and `FUN_1805049e0` to determine whether it is a condition/event notification or another lifecycle primitive.
3. Resolve `LAB_18051d9f0` and `LAB_18051da00` from raw Listing/machine code and identify exact bound member pointers.
4. Search signal emission sites for state signals +0x50 and +0xd0; identify callback semantics.
5. Obtain `fs::SensorDriverThread::vftable` to select between `FUN_18051d7e0` and `FUN_18051d990`.
6. Find producer/removal paths for the BlockingQueue and sensor tree independently; do not conflate with SensorSetting vector.
7. Use the confirmed wait interval as a scheduling clue only; do not encode 1000ms polling into the libfreenect2 plugin until API semantics and intended timing are verified.

7. Reexaminar `FUN_1805049e0` como mantenimiento de contenedor/tree protegido por critical section; identificar el tipo concreto de los elementos y del objeto en driver-state +0xa0. No tratarlo como wake primitive.
8. Para `fs::Thread::~Thread`, conseguir la vtable/Listing/bytes de Ghidra: el pseudocódigo disponible solo muestra un thunk con jumptable no recuperada. Confirmar start/stop/join antes de diseñar teardown.
9. Inspeccionar read-only data/vtables del worker; part-049 a part-052 no contienen un cuerpo legible de `fs::Thread::~Thread` (solo aparece una referencia unwind en part-052).

## Worker signals — corrección y siguiente análisis (2026-11-28)
1. **Corregido:** `FUN_1805049e0` es, con alta confianza, el invocador/emisor interno de Boost.Signals2. Confirmación: `FUN_18051c1d0` inicializa signal<void()> en state +0x90 y su shared implementation pointer en +0xa0; worker loops pasan +0xa0 a `FUN_1805049e0`. No es un registry tree ni un Win32 event.
2. Rastrear todos los subscribers de la señal +0x90 (la que emite el worker cuando timed dequeue no devuelve item); identificar dónde se conecta y qué hace el callback.
3. Resolver callbacks `LAB_18051d9f0` y `LAB_18051da00` conectados a señales +0x50 y +0xd0; RTTI del primero ya confirma un bind a método void() de SensorDriver, pero falta dirección del método.
4. Seguir emisiones de señales +0x50 y +0xd0 y mapear significado de las otras señales +0x70/+0xb0/+0xf0.
5. Mantener pendiente `fs::Thread::~Thread`: jumptable no recuperada, sin evidencia de stop/join/detach.


## Próxima tanda — callbacks y subscribers Boost.Signals2 (2026-11-28)

1. Resolver el destino miembro codificado en el callable `LAB_18051d9f0` (RTTI confirma `boost::bind_t<void, boost::_mfi::mf0<void, fs::SensorDriver>, ...>`) y el callable `LAB_18051da00`.
2. Buscar en todos los chunks disponibles más conexiones a las señales del driver state, especialmente `+0x90` (emitida en el worker cuando timed dequeue no obtiene item), además de `+0x70`, `+0xB0`, `+0xF0` y string signal `+0x110`.
3. No interpretar ausencia de conexión en `part-047`–`part-052` como prueba de ausencia de subscribers; puede haber código omitido o una ruta de conexión indirecta.
4. Recuperar la vtable real de `fs::SensorDriverThread` y mapear su slot `+0x08`; confirmar o descartar que lleve a `FUN_180510d40`.
5. Continuar con la destrucción/stop de `fs::Thread`; el destructor base sigue sin resolución suficiente para afirmar join/detach.
6. Con esas relaciones claras, cerrar el contrato de lifecycle/threading del adaptador y pasar al esqueleto C++ nativo de libfreenect2. No introducir OpenNI2.


## Seguimiento worker loop (2026-11-28)

- Recuperar la vtable/arranque de `fs::SensorDriverThread` para saber si `FUN_18051d7e0` o `FUN_18051d990` es el entry point efectivo; no inferirlo por similitud.
- Identificar la tabla/manager en `0x1805cd4a9` o recuperar el cuerpo de `LAB_18051d9f0`/`LAB_18051da00`; el primer callable es Boost.Bind de un método miembro `fs::SensorDriver::void()`, pero el método exacto no está demostrado.
- Localizar posibles conexiones externas a signal `+0x90`; su emisión en el idle path sí está confirmada.
- Mapear vtable slot `+0x08` de los objetos del árbol recorrido por `FUN_18051d500`; posible update `FUN_180510d40`, todavía no probado.
- Mantener pendiente la unidad del timeout `1000` y el destructor/stop real de `fs::Thread`.


## Sensor derivado y polling — actualización 2026-11-28

1. Nuevo ancla confirmada: FUN_18050b770 construye fs::MSKinectSensor, llama a la base fs::Sensor (FUN_180516ee0), instala fs::MSKinectSensor::vftable y crea el helper de streams en offset +0x2A0.
2. FUN_180506250 descubre el dispositivo Microsoft Kinect, construye/obtiene el sensor compartido vía FUN_18050f680 → FUN_18050b770, registra/actualiza el objeto en el árbol del driver y emite signal +0x50.
3. FUN_18051d500 recorre ese árbol y llama al vtable slot +0x08 del objeto sensor activo. Resolver la entrada real de fs::MSKinectSensor::vftable en Ghidra .rdata/RTTI/Listing. Comparar el destino con FUN_180510d40.
4. FUN_18050c4b0 destruye el helper del derivado y luego la base fs::Sensor; mapear teardown/start/stop de ese objeto contra FUN_18050f000 y FUN_18050fac0.
5. Inspeccionar las referencias a fs::MSKinectSensor::vftable y obtener al menos las entradas +0x00, +0x08, +0x10, +0x18, +0x20. No inferir slot por orden de funciones en pseudocódigo.
6. Después de confirmar update/lifecycle, cerrar contrato C++ del adapter libfreenect2: objeto sensor persistente, update thread/serialización, recepción depth+color, conversión calibrada y entrega RGBD. No implementar todavía resize o depth scaling por analogía con el SDK original.
7. Mantener el objetivo fijo: plugin nativo FaceShift + libfreenect2; OpenNI2 y Unity descartados.

Corrección de histórico: una nota anterior de este archivo proponía reexaminar FUN_1805049e0 como mantenimiento de un árbol. Esa hipótesis fue refutada: FUN_1805049e0 es el dispatch/emisor interno de Boost.Signals2. El árbol de sensores real es el recorrido de FUN_18051d500. No volver a usar la interpretación antigua.


## Refinamiento de registro/estado del sensor — 2026-11-28

- FUN_18051b540 no es un chequeo genérico de shared_ptr: toma el mutex del estado base del sensor y lee el byte +0x6D. Tratarlo como gate enabled/active.
- FUN_18051d500 solo llama al slot virtual +0x08 cuando ese byte está activo. Comparar con el check equivalente de FUN_180510d40.
- FUN_18051b490 es asociación/configuración del objeto sensor con un contexto del driver; no etiquetarlo como inserción en el árbol.
- La modificación del árbol por clave "Microsoft Kinect" está inline en FUN_180506250, que busca/crea nodo y almacena el shared sensor antes de emitir signal +0x50.
- Próximo: resolver la estructura del estado base sensor+0x298, el significado de +0x6D y +0xA0; recuperar vtable MSKinectSensor para mapear +0x08.


## Start/configuración diferida del sensor — 2026-11-28

1. FUN_18050f000 marca helper +0x64 tras crear eventos/configurar streams; FUN_180510d40 detecta esa marca y llama a FUN_18050fb20 antes de sincronizar frames.
2. FUN_18050fb20 consume las opciones RGB/Depth en sensor+0x2A8 offsets +0x28/+0x2C; admite 80×60, 320×240, 640×480 y 1280×960. Actualiza parámetros de cámara y genera datos geométricos/calibración; consulta dispositivo por vtable +0x60 y al final llama sensor vtable +0x10 con argumento 3, luego limpia +0x64.
3. Resolver semántica de las entradas SDK/device vtable +0x18, +0x20, +0x30, +0x38 y +0x60 usando interfaz/RTTI/Listing. No bautizarlas todavía.
4. Recuperar fs::MSKinectSensor::vftable desde .rdata y confirmar slot +0x08 contra FUN_180510d40.
5. Diseñar inicialización libfreenect2 sin copiar tamaños legacy: el adaptador debe usar geometría Kinect v2, calibración y formatos nativos, y exponer el formato/resolución que realmente requiere FaceShift.
6. Mantener separado el camino one-shot de configuración/calibración (FUN_18050fb20) del camino continuo de captura/sync/entrega RGB-D (FUN_180510d40/FUN_180510990).


## Driver concreto MS Kinect

- FUN_180503a10 construye fs::MSKinectSensorDriver: delega en FUN_18051c4c0 (base fs::SensorDriver y creación del worker), instala fs::MSKinectSensorDriver::vftable y crea su campo interno +0x18.
- FUN_1804fee90 crea el shared_ptr/control block y llama a ese constructor derivado.
- Siguiente: recuperar vtable de fs::MSKinectSensorDriver y fs::MSKinectSensor desde .rdata/RTTI. No confundir vtable del driver con la vtable del objeto sensor: el polling del árbol invoca el slot +0x08 del sensor, no del driver.
- Mapear campo derivado param_1[3] del driver y su destructor correspondiente antes de diseñar teardown del adapter.


## Auditoría de fragments 049–052 completada — 2026-11-28

La lectura directa de `coso.pseudo.part-049`–`part-052` no recuperó las vtables Kinect/worker ni el cuerpo de `fs::Thread::~Thread`. En part-052 solo se encontró una referencia de unwind en `Unwind_1805c1c2c` que invoca el destructor sobre el subobjeto en +0x28; no prueba semántica de join/stop.

### Siguiente lote, en orden
1. Desde Ghidra exportar el bloque de datos .rdata que contiene `fs::MSKinectSensor::vftable` y sus primeras entradas (incluyendo dirección de cada destino); confirmar el slot +0x08 contra `FUN_180510d40` o un thunk.
2. Exportar del mismo modo `fs::SensorDriverThread::vftable`; resolver entry point real entre `FUN_18051d7e0` y `FUN_18051d990` y slots de start/stop.
3. Exportar referencias cruzadas y Listing de los constructores `FUN_18050b770` y `FUN_180503a10` para fijar tipo/ajustes de objeto y lifecycle sin inferirlo de pseudocódigo.
4. Recuperar Listing/bytes y dispatch de `fs::Thread::~Thread` más los métodos start/stop/join invocados; no asumir garantías hasta verlas.
5. Identificar el contrato público de carga del plugin FaceShift (factory/export ABI, arquitectura x64, dependencias y convención de llamada). Mantener separado este trabajo del contrato de captura libfreenect2.
6. Una vez cerrados ABI y lifecycle, crear implementación nueva en un directorio separado para el adaptador libfreenect2. No tocar pseudocódigo original, DLL original ni Release V1.0.

No repetir búsquedas en los mismos cuatro chunks como sustituto del Listing faltante. La estimación global permanece ~55%; no hay implementación/build/runtime test.


## Qt plugin loader contract — new priority (2026-11-28)

Confirmed in coso.pseudo.part-047:
- Named loader entrypoint qt_plugin_instance at 0x1804FFBD0; it creates/caches the plugin QObject via FUN_1804fef70.
- qt_plugin_query_verification_data at 0x1804FFC50 reports Qt 4.8.6, release, Windows x64, MSVC.
- FUN_180513390 accepts the FaceShift interface IID com.faceshift.Plugin.SensorPluginInterface and returns the interface subobject at QObject +0x10 for both SensorPlugin and the IID.

Next tasks, ordered:
1. Recover the complete fs::SensorPlugin::vftable and fs::SensorPluginInterface::vftable target arrays from Ghidra .rdata/RTTI. Map each slot to its implementation and exact prototype; do not invent method names/signatures.
2. Inspect all plugin vtable methods and callers to identify how FaceShift requests sensor enumeration, driver creation, sensor settings and lifecycle. Recover the third metadata string at DAT_1805c9c2c.
3. Establish the actual Qt 4.8.6 x64 MSVC build environment and required Qt modules/import libraries. Verify loader compatibility against the FaceShift Qt build key; do not substitute Qt5/Qt6 or a guessed ABI.
4. Recover fs::MSKinectSensor::vftable and fs::MSKinectSensorDriver::vftable pointer arrays. Confirm sensor update slot +0x08 against FUN_180510d40 and map start/stop slots.
5. Recover fs::Thread::~Thread and the actual entrypoint/stop mechanism for fs::SensorDriverThread. Constructor evidence: FUN_18051bf60 creates the thread subobject at +0x28, driver reference +0x38, parameter +0x40 and callback objects +0x48/+0x58; loop candidates are FUN_18051d7e0 and FUN_18051d990.
6. Only after the interface and lifecycle contracts are established, create a new x64 native plugin project in a separate directory/branch. Keep original DLL, pseudocode exports and Release V1.0 untouched.

No code/build/runtime test is claimed by the ABI discovery. Overall planning estimate remains ~55%.


## Candidate SensorPlugin driver-provider method

- Inspect FUN_1804ff8e0 (0x1804FF8E0) as the likely driver-provider virtual implementation: it queries plugin state at +0x68, creates/caches fs::MSKinectSensorDriver through FUN_1804fee90 on a miss, and returns a shared pointer to the caller.
- Recover the fs::SensorPlugin vtable array and callers to establish the exact slot, method name, and C++ prototype before implementing it.
- Trace the two cache-key arguments (param_3/param_4) into FUN_180519c60 and identify their real types/meaning; do not assume they are device IDs or strings without evidence.


### Correction to FUN_1804ff8e0 interpretation

FUN_180519c60 only copies a shared_ptr-like pair; it does not inspect trailing arguments. Treat FUN_1804ff8e0 as lazy creation/caching of one driver in plugin members +0x68/+0x70, not a keyed lookup. The trailing arguments are not proven to be IDs or keys. Exact vtable slot/prototype remain pending.


## Immediate priority — close the native plugin interface ABI (2026-11-28)
1. In Ghidra Listing/Data view, export the full pointer arrays for `fs::SensorPlugin::vftable`, `fs::SensorPluginInterface::vftable`, and `fs::MSKinectSensorPlugin::vftable`. The pseudocode chunks only show vptr assignments, not the arrays.
2. Include the complete address-point labels, each 8-byte entry, resolved function target, RTTI/base-class descriptors, and cross-references to every array entry.
3. Trace candidate adjustment functions `FUN_180513600` (+0x48) and `FUN_180513610` (+0x28) from their vtable references before assigning interface meaning.
4. Trace `FUN_1804ff8e0` into the concrete plugin vtable and record its exact slot, arguments, return ABI, and caller behavior. Its lazy cached driver creation is known; its interface position is not.
5. Only after the table is mapped, write a header/interface shim matching the original MSVC x64 ABI. Keep the libfreenect2 capture adapter independent until then.

Do not treat metacast success or the IID string alone as a complete plugin contract. Preserve the current ~55% planning estimate; this interface-layout finding is useful reverse-engineering progress but does not complete implementation or integration milestones.


## Worker callback wiring — evidence update (2026-11-28)

1. Confirmed: `FUN_18051bf60` connects `LAB_18051d9f0` and `LAB_18051da00` through `FUN_18051cdb0` / `FUN_18051ce20` to driver-state signals +0x50 and +0xd0. Bound methods and signal semantics remain unresolved.
2. Inspect raw thunk Listing/bytes and embedded member-function pointer constants; locate emit sites for both signals.
3. `FUN_18051d6c0` is confirmed as the queue producer: it signals the condition variable and inserts a callable list node under mutexes.
4. Both `FUN_18051d7e0` and `FUN_18051d990` contain queue-consumer/dispatch loops and call `FUN_18051d500` while the stop flag is clear. Do not choose the real entrypoint until the read-only `fs::SensorDriverThread::vftable` is exported.
5. `FUN_18051d500` walks the active sensor registry under its mutex and invokes sensor virtual slot +0x08. The MS Kinect target still requires its vtable data.
6. Keep `fs::Thread::~Thread` stop/join semantics unresolved. No bridge source, build, or runtime test was completed; retain ~55% overall.


## SensorDriver worker ownership and entrypoint discrimination (2026-11-28)

1. `FUN_18051c4c0` is the `fs::SensorDriver` constructor path: installs the SensorDriver vtable, creates state via `FUN_18051c1d0`, then allocates/constructs the worker via `FUN_18051bf60`.
2. Audit the apparent five-argument call to `FUN_18051bf60` against raw Windows x64 disassembly; the exported prototype only displays four formal parameters.
3. Compare `FUN_18051d7e0` (direct state pointer at param+0x10) with `FUN_18051d990` (null guard and one extra +0x10 indirection). Do not assume either is the real thread entrypoint.
4. Export `fs::SensorDriverThread::vftable`, XREFs to both loop functions, and the thread-start/callable installation path to identify the actual entrypoint.
5. Resolve generated callback thunks `LAB_18051d9f0` and `LAB_18051da00` and emit sites for driver signals +0x50/+0xd0.
6. No code/build/runtime progress; keep global estimate ~55%.


## Worker ownership audit — 2026-11-28
1. Export `fs::SensorDriverThread::vftable` as raw QWORD entries and resolve each target; identify whether `FUN_18051d7e0` or `FUN_18051d990` is the worker entry and map stop/start slots.
2. Recover `fs::Thread` start/stop/join/destructor bodies and call sites. `FUN_18051c600` invokes the base destructor but does not show explicit stop/join in its wrapper.
3. Resolve `LAB_18051d9f0` and `LAB_18051da00` via Listing bytes and XREFs; identify the two driver signal callbacks.
4. Inspect the raw callsite into `FUN_18051bf60` to reconcile the apparent extra argument with the exported prototype.
5. Continue tracing sensor registry insertion/removal and the exact scheduling path to the sensor virtual +0x08 update.


## Queue and periodic update path confirmed — 2026-11-28
1. Resolve the concrete queue vtable at runtime/data level and map all slots; slot +0x10 is called by both worker candidates and reaches blocking dequeue behavior.
2. Extract `fs::MSKinectSensor::vftable` and confirm the target behind the sensor update call at virtual +0x08 in `FUN_18051d500`.
3. Find the actual `fs::Thread` start/stop/join implementation and prove whether worker construction starts execution or requires a later explicit start.
4. Resolve `LAB_18051d9f0` and `LAB_18051da00` to their signal callback targets and map the signal semantics at state offsets +0x50 and +0xd0.
5. Only after the ABI is confirmed, implement a minimal native adapter preserving the queue/update lifecycle and the original RGB-D pipeline; do not introduce OpenNI2 or Unity.


## MS Kinect SDK stream lifecycle — evidence-driven follow-up (2026-11-28)
1. In Ghidra, export the device-interface vtable used by `FUN_18050f000`; resolve slots +0x18, +0x20, +0x30, and +0x38, including prototypes and XREFs.
2. Trace the two `FUN_18050f000` configuration calls (selectors 4 and 1) into their device stream modes. Do not label them RGB/depth until correlated with consumers and buffer writes.
3. Trace helper fields +0x18, +0x20, +0x28, +0x2C, +0x30, and +0x38 from `FUN_18050b880`, startup `FUN_18050f000`, and frame producer `FUN_180510d40`; distinguish mode fields, event handles, and frame buffers by actual reads/writes.
4. Keep the separate thread question open: `FUN_18050fac0` stops the Kinect device interface, whereas `fs::Thread` start/stop/join remains unresolved.
5. Extract the actual `fs::MSKinectSensor::vftable` QWORD array and resolve the target behind the periodic sensor-update virtual +0x08 call in `FUN_18051d500`.
6. No implementation/build/runtime progress from this inspection; maintain ~55% overall.


## Stream selector mapping — now correlated end-to-end (2026-11-28)
1. Treat original SDK selector 4 as the depth stream: it uses mode +0x28 and the 2-byte-per-pixel buffer +0x30, consumed as ushort and converted to `Image<float,1>` in `FUN_180510d40`.
2. Treat original SDK selector 1 as the color stream: it uses mode +0x2C and the 4-byte-per-pixel buffer +0x38, consumed as four-byte pixels and converted to `Image<unsigned_char,3>`.
3. Keep exact SDK enum labels, color channel/FOURCC identity, depth units/calibration, and stream dimensions to be verified from device-interface documentation or runtime logs.
4. Use this source-to-plane mapping when designing the libfreenect2 adapter: depth must populate the frame's depth plane and color must populate its RGB plane, with explicit dimension/stride/lifetime handling.
5. Do not raise the overall estimate until native adapter code is written, compiled, loaded by FaceShift, and both streams are validated.


## Event-driven acquisition and per-stream frame ownership (2026-11-28)
1. Map depth acquisition helper fields: event +0x18, stream handle +0x08, destination buffer +0x30, ready flag +0x40, metadata/timestamp +0x44/+0x50.
2. Map color acquisition helper fields: event +0x20, stream handle +0x10, destination buffer +0x38, ready flag +0x41, metadata/timestamp +0x48/+0x58.
3. Verify actual byte counts, row strides, pixel formats, and depth units from the frame-interface methods called at vtable +0x28/+0x38 and from the metadata outputs. Do not assume tightly packed buffers.
4. For the libfreenect2 adapter, preserve independent depth/color readiness and timestamps, copy or retain frame data with explicit ownership, and synchronize into the FaceShift frame only when the original producer's readiness conditions are satisfied.
5. Obtain Ghidra `.rdata` pointer arrays and XREFs to resolve the device interface slots (+0x28, +0x38, +0x48, +0x50, +0x60), `fs::MSKinectSensor::vftable` slot +0x08, and sensor slot +0x10.
6. Do not increase the overall ~55% estimate before adapter implementation, compilation, FaceShift loading, and runtime validation.


## RGB-D staging scaffold — follow-up (2026-11-28)

1. Compile adapter/FramePairSynchronizer.hpp with the target compiler in C++17 mode; add unit tests for stride padding, truncated payloads, integer overflow, out-of-order arrivals, equal timestamps, stale depth/color replacement, and tolerance boundaries.
2. Confirm the timestamp clock/domain and units used by libfreenect2's depth and color frames before choosing max_delta; do not copy the original Kinect plugin's threshold without proving compatible units.
3. Add a thin libfreenect2 listener adapter that constructs PlaneView from actual frame metadata (width, height, bytes_per_pixel, timestamp and verified row layout) and publishes copied data. Keep depth and color dimensions independent.
4. Add explicit format-specific conversion only after verifying libfreenect2 0.2.0 frame layouts and the FaceShift consumer's expected plane semantics. Do not treat the legacy ushort >> 3 as a valid conversion for libfreenect2 float depth.
5. Keep FaceShift ABI work blocked on Ghidra .rdata exports: fs::SensorPlugin, fs::SensorPluginInterface, fs::MSKinectSensorPlugin, fs::MSKinectSensor, and fs::SensorDriverThread vtables plus RTTI/XREFs.
6. No percentage increase until the scaffold compiles/tests and a real FaceShift-loadable plugin is implemented and integrated.



## Synchronizer tests and compile gate — 2026-11-28

- Added adapter/tests/FramePairSynchronizerTests.cpp. Host-side g++ C++17 compile with warnings-as-errors and ASan/UBSan passed against a local working copy matching the current fetched header.
- Still required: run the committed source unchanged against the actual repository checkout; compile with the intended Windows x64 MSVC toolset; add concurrency and allocation-failure behavior tests if the class is retained for production.
- Before a libfreenect2 bridge is written, verify the exact 0.2.0 Frame API, timestamp field type/clock units, bytes_per_pixel, dimensions, row stride assumptions, and listener ownership/lifetime from headers/source. Do not cast timestamps or guess frame formats before this check.
- The synchronizer is a one-deep latest-frame staging primitive, not a full queue or a guaranteed closest-pair matcher. Confirm that this drop policy is suitable for the original FaceShift readiness/synchronization behavior before integration.



## libfreenect2 v0.2.0 listener bridge — next validation

1. Compile adapter/Libfreenect2FrameListener.hpp against the exact installed v0.2.0 headers and library; ensure Frame::Format and Frame::Type enum values match the SDK build.
2. Run with a device or Protonect-derived harness and log actual frame type, format, dimensions, bytes_per_pixel, status, timestamp and sequence. Confirm Color reports BGRX or RGBX and Depth reports Float.
3. Use one shared TimestampUnwrapper32 for both listener objects. Measure observed timestamp deltas and derive max_delta empirically; v0.2.0 documentation says roughly/exactly 0.1 ms, not 0.125 ms.
4. Confirm frame callback concurrency and shutdown order: stop device streams before destroying listeners, synchronizer, timestamp unwrapper, or any callback target.
5. Validate invalid depth pixels (non-positive/NaN/Inf) and choose an explicit policy only after inspecting the original FaceShift depth conversion and downstream expectations.
6. Do not connect these planes to FaceShift until original expected depth scale, color channel order, image dimensions, registration/calibration and vtable/ABI are resolved.



## Listener bridge test and backend caveat

- A host-side syntax/logic smoke test passed against an SDK-shaped stub; the committed test is ready to compile against the actual libfreenect2 v0.2.0 installation.
- Validate the selected packet pipeline's actual memory layout. Frame exposes no stride; the current listener assumes tightly packed rows. CPU depth and TurboJPEG color use width * BPP allocation/output; VAAPI/Tegra backends should be checked for their mapped row pitch on the target.
- Check both BGRX and RGBX paths. The unused fourth byte must not be treated as alpha unless a later consumer contract proves that.
- Always return false from onNewFrame because this adapter copies and does not take ownership. Stop device streams before destroying listener state.



## Build-toolchain compatibility gate

- The current standalone synchronizer uses C++17 (std::optional and nested namespace syntax). Before incorporating it into the FaceShift plugin project, identify the exact MSVC toolset/runtime expected by the FaceShift installation and the libfreenect2 build.
- If the required compiler cannot use C++17, port the helper to the supported standard (for example, replace optional return with bool plus output parameter and use traditional nested namespace blocks) rather than forcing a toolset change that could break plugin ABI compatibility.
- The Qt 4.8.6 verification key alone does not identify the exact MSVC compiler version.


## RGB-D pixel contract — newly confirmed (2026-11-28)
1. Keep the listener/staging layer format-preserving; do not feed `DepthF32` directly into the original FaceShift producer conversion.
2. Design a separate conversion from libfreenect2 float-mm depth to the uint16 encoded representation consumed by `FUN_180510d40` (`sample >> 3`). Validate invalid samples, non-finite values, range/clamping and calibration first. `mm << 3` is only a candidate, not a confirmed encoding.
3. Resolve FaceShift color channel order from downstream image consumers or a known-good original Kinect frame. The producer copies source bytes [2,1,0] into a 3-channel image; handle BGRX and RGBX explicitly and test both.
4. Preserve separate depth/color dimensions: `FUN_180510d40` reads them from distinct state fields (+0x98/+0x9c vs +0x10/+0x14).
5. Inspect `DAT_1805cbb70` and trace timestamp writes to helper +0x50/+0x58 to establish the original synchronization threshold and timestamp units.
6. Confirm constructor argument semantics of `FUN_18050f910` and `FUN_18050f760`, and map RGBDFrame depth/color accessors.
7. ABI blocker remains the real `fs::MSKinectSensor::vftable` array and concrete target of SensorDriver dispatch slot +0x08. No plugin-load/build milestone has been reached.


## Original stream selector mapping — confirmed from setup and waiters (2026-11-28)
1. Treat legacy selector 4 as the depth-associated stream and selector 1 as the color-associated stream only within this FaceShift wrapper. Do not reuse these integers as libfreenect2 enum values.
2. Depth waiter `FUN_18050f3e0`: event +0x18, copied destination +0x30, ready flag +0x40, timestamp +0x50.
3. Color waiter `FUN_18050f2e0`: event +0x20, copied destination +0x38, ready flag +0x41, timestamp +0x58.
4. Stop candidate `FUN_18050fac0` calls device vtable slot +0x20 then closes both event handles. Resolve concrete device vtable and thread/waiter shutdown ordering before implementing teardown.
5. Verify all helper mode/selector field offsets against raw Ghidra Listing; the decompiler's pointer indexing is easy to misread. Do not rely on the provisional extra field comments in TECHNICAL_LOG without that check.


## RGBDFrame accessor ownership — verified in part-048 (2026-11-28)
1. Preserve the lifetime of each converted image object through a shared owner: depth setter `FUN_18052ad00` installs `RAMAccessor<Image<float,1>>`; color setter `FUN_18052ab60` installs `RAMAccessor<Image<unsigned_char,3>>`.
2. The setters retain the image shared pointer/control block; they do not immediately deep-copy all pixel bytes. Keep backing storage alive for the entire accessor lifetime.
3. A null image passed to either setter clears that accessor. Do not call the depth setter with null while depth processing is enabled.
4. Continue mapping the RGBDFrame vtable slots and getter +0x40 to the depth accessor, then design a native producer that creates equivalent image/accessor objects only after ABI/toolchain compatibility is established.


### Depth conversion design correction
- Preferred: build FaceShift's `Image<float,1>` directly from libfreenect2's float-millimetre depth plane after verifying units/calibration/range. The `mm << 3` encoding is only needed if reusing the legacy intermediate uint16 helper buffer; it is not needed when constructing the downstream float image directly.
- Establish an explicit policy for per-pixel invalid depth values (non-positive/NaN/infinity). The fatal assertion is specifically about a null depth-plane pointer, not proof that every sample must be finite.


## Depth cutoff behavior — part-048 cross-check (2026-11-28)
- `FUN_180527c90` applies the FaceShift cutoff in-place: samples greater than the cutoff become 0.0f; samples at/below remain. Base Sensor's default cutoff is 3000. This supports float-mm compatibility with libfreenect2, but verify runtime calibration/range.
- Do not rely on FaceShift cutoff code to sanitize NaN/Inf/negative values: the visible comparison does not clear NaNs. Define explicit invalid-sample normalization in the native conversion layer and test it.


## MSKinectSensor dispatch candidate — 2026-11-28
- `FUN_18051d500` confirms the periodic call is a no-explicit-argument virtual call at sensor vtable byte offset +0x08.
- `FUN_180510d40(this)` is the strongest current candidate for that slot: it has the matching one-argument decompiled signature (this only) and implements the complete per-frame RGB-D acquisition/build/submit path. Keep it marked candidate until `.rdata` vtable QWORD +0x08 resolves to its address.
- Sensor object constructor `FUN_18050b770` installs `fs::MSKinectSensor::vftable` and stores the allocated 0x68-byte stream helper at `this+0x2a0`; deleting destructor `FUN_18050c4b0` releases helper buffers +0x30/+0x38 and calls base/member cleanup `FUN_1805182e0`.
- Do not confuse the nested device-interface virtual slots (+0x18 query, +0x30 configure, +0x38 start, +0x20 stop) with the outer MSKinectSensor vtable.
- Next: obtain the actual vtable address point and raw QWORD entries from Ghidra `.rdata`; if +0x08 is `FUN_180510d40`, this resolves the main sensor dispatch ABI blocker. Then extract signatures/slots for all remaining entries and RTTI.


## RGBDFrame accessor mapping — 2026-11-29
- The concrete frame allocates a 0x248-byte CameraData block with accessor blocks at +0x60, +0xe8 and +0x170.
- Confirmed Kinect producer mapping: depth `Image<float,1>` → +0x60 (setter wrapper `FUN_180524190`, getter `FUN_180524130`); color `Image<unsigned_char,3>` → +0xe8 (setter wrapper `FUN_180525a80`, getter `FUN_180524ea0`).
- The third block +0x170 is real but its semantic type is unresolved; do not call it IR or confidence without proof. The Kinect producer inspected here does not populate it.
- Mirror only the proven depth/color pair in the first native producer implementation; retain shared image lifetime. This does not remove the unresolved RGBDFrame construction/vtable ABI requirement.


## Sensor mode and calibration follow-up — 2026-11-29
- Original deferred setup maps independent configuration selectors +0x28 (depth) and +0x2c (color) to 80×60, 320×240, 640×480, or 1280×960.
- Depth dimensions are written to sensor state +0x98/+0x9c; color dimensions to +0x10/+0x14. The per-frame producer allocates each image from those fields.
- Setup also recomputes camera intrinsics/projective mapping, calls nested device vtable +0x60, then outer sensor vtable +0x10 with argument 3. These virtual targets/signatures remain unresolved.
- Kinect v2's native 512×424 depth and 1920×1080 color do not automatically match the legacy configurable output sizes. Before implementation, determine requested FaceShift modes and design consistent resampling/registration plus camera-parameter updates; do not resize image planes alone.


## Pair synchronizer follow-up — 2026-11-29
- Original pairing loop always waits first on the older-timestamp stream (depth +0x50 vs color +0x58), with 0x33 ms timeout, then falls back to the other stream with 0x11 ms timeout if needed.
- It accepts a pair only when both ready flags are set and absolute timestamp delta is strictly below global double `DAT_1805cbb70`. The numeric threshold and timestamp units remain unresolved; do not infer the pair tolerance from the Win32 wait timeouts.
- Each stream's acquisition path copies into FaceShift-owned memory and releases the mapped/device frame before downstream processing. This supports the adapter's copy-and-release ownership model.


## Default mode target recovered — 2026-11-29
- Original MS Kinect sensor helper constructor initializes both depth and color mode selectors to 2, which maps to **640×480** for both streams.
- The initial implementation target is therefore FaceShift-compatible 640×480 depth and 640×480 color, not libfreenect2 native dimensions. Resampling/registration must preserve depth units, invalid values, and camera intrinsics; independent image scaling is not sufficient proof of registration.
- Legacy staging buffers use 2 bytes/pixel for depth and 4 bytes/pixel for color at the selected mode. These are intermediate legacy formats, not necessarily the best internal representation for the new adapter.


## Calibration pipeline follow-up — 2026-11-29
- Deferred setup computes camera-parameter values from mode dimensions and global calibration constants, samples a 3D grid at Z=600/800/1000 mm, and calls nested device vtable +0x60 for each sample before packaging mapping data.
- Helper `FUN_1805128f0` is a 3×3 matrix inverse (cofactor/determinant form). The map path therefore contains actual geometric transform math, not merely width/height conversion.
- Exact slot +0x60 ABI, mapping direction/units, global constant values, and package semantics remain unresolved. Next: identify the device vtable target and compare its mapping with libfreenect2 registration.
- Kinect v2 integration must use calibrated registration then resample to legacy 640×480 modes; do not independently resize depth and color.


## Lens distortion follow-up — 2026-11-29
- Located `FUN_180523e50`: projects a 3D point (divide x/y by z), applies a nonlinear radial polynomial ratio plus tangential/cross terms, then focal/principal-point-like scaling/offset. This is consistent with a Brown-Conrady-style lens distortion model; exact coefficient layout and direction remain to be proven.
- `FUN_1805267d0` is a centered ROI/crop rectangle calculation with image-bound clamping, not the RGB-depth registration function.
- Use Kinect v2 calibration/registration rather than naive resizing or pinhole-only projection. Cross-reference CameraParameters constructors/setters to map coefficient offsets before implementing conversions.


## Camera parameter layout follow-up — 2026-11-29
- `FUN_180525b20` constructs `fs::CameraParameters<double>`: dimensions at +0x08/+0x0c, parameter groups from +0x10, identity-like matrix defaults and zeroed remaining coefficients. `FUN_180525bc0` compares grouped ranges +0x10, +0x34, +0x58.
- `FUN_180523fd0` applies a 3×4 affine transform (matrix + translation) to a 3D point, then calls the previously identified nonlinear projection/distortion function `FUN_180523e50` and a subsequent lookup routine.
- Important layout caveat: `FUN_180523e50` reads offsets +0xb8..+0xf0, beyond the visible CameraParameters<double> constructor block. Determine containing camera structure/call-site before assigning fields.
- Next: map the +0x58..+0xb0 transform fields to extrinsics; inspect CameraParameters float/double copy/conversion helpers and locate device vtable +0x60 implementation. Keep all units/directions unguessed.


## Camera parameter conversion / resize follow-up — 2026-11-29
1. Cross-reference callers of FUN_180523ab0 (double → float CameraParameters copy/conversion) and FUN_1805266c0 (camera resize/scale helper) to determine which precision/layout the MS Kinect producer uses.
2. Map the 13 float parameter slots copied from +0x10..+0x60 and the extended double distortion fields +0xb8..+0xf0 using setter/getter callsites. Do not assign semantic names to unverified slots.
3. Treat FUN_180523c10 as constructor for an extended double camera object: base CameraParameters<double> plus eight zero-initialized qwords for the distortion model. This resolves the prior apparent out-of-bounds reads in FUN_180523e50.
4. When adapting to FaceShift 640×480, scale calibration with the same camera-resize convention as FUN_1805266c0, including its half-pixel center adjustment and signed dimension rounding. Resolve DAT_1805cbb30 before reproducing exact arithmetic; do not guess its value.
5. Continue prioritizing raw .rdata extraction of fs::MSKinectSensor::vftable and the nested device vtable (+0x60 mapping target); these remain the primary native ABI blockers.


## Calibrated remap grid — follow-up 2026-11-29
1. Analyze FUN_1805270c0 and FUN_180523c70 together to recover the exact pixel-center and output-to-input coordinate convention used by FUN_180526df0.
2. Determine whether the MS Kinect producer consumes the remap generated by FUN_180526df0 or whether this path belongs to a separate camera pipeline; cross-reference FUN_18051b5b0's calibration records and FUN_180526a80 setter.
3. Compare the recovered remap direction and pixel-center convention with libfreenect2 Registration APIs before selecting the adapter implementation. A generic resize is not sufficient.
4. Keep the primary native ABI blockers unchanged: raw MSKinectSensor vtable and nested device vtable (+0x60) target.


## 2026-11-29 — Active continuation after remap-grid inspection

1. Recover the raw local stack-structure layout used by `FUN_1805270c0`; verify the medium-confidence pixel-center formula `(coord + 0.5) / scale - 0.5` from Ghidra Listing rather than relying on decompiler pointer arithmetic.
2. Trace callers of `FUN_18051b5b0` and determine whether its three per-camera remap maps are used by `MSKinectSensor`, the generic sensor pipeline, or another camera path. Do not assume the remap is automatically the Kinect registration path.
3. Inspect `FUN_180526b40`'s consumer and the image-remap application function to confirm interpolation order, source/destination dimensions, out-of-bounds policy, and whether depth and color maps are built independently.
4. Compare the recovered FaceShift remap convention with libfreenect2 v0.2.0 `Registration` APIs and calibrated depth-to-color mapping. Preserve Kinect v2's native calibration; do not substitute independent resize.
5. The experimental `FramePairSynchronizer` now rejects timestamp delta equal to its threshold, matching the strict predicate in `FUN_180510990`. Re-run the committed tests from a fresh checkout, then add tests for repeated mismatch/reacquisition and concurrent listener publication. Its one-deep replacement policy remains provisional.
6. Continue the highest-priority ABI blocker: obtain Ghidra .rdata/RTTI pointer arrays for `fs::SensorPlugin`, `fs::SensorPluginInterface`, `fs::MSKinectSensorPlugin`, `fs::MSKinectSensor`, and `fs::SensorDriverThread`. Do not write guessed virtual prototypes.
7. Keep the global estimate at ~55% until native plugin implementation, exact target-toolchain compilation, FaceShift loading, device enumeration, RGB/depth delivery and sustained tracking are evidenced.


## 2026-11-29 — Follow-up after map-entry recovery

1. Recover values and cross-references for `DAT_1805cbb40`, `DAT_1805ce9c0`, and `DAT_1805cbb30` from the binary's .rdata/data listing. Do not assume the fractional upper bound or quantization scale.
2. Find every consumer of the 8-byte map entry and establish whether weights are interpreted as 8-bit fixed-point values and what sum they target.
3. Trace the caller chain of `FUN_18051b5b0` and its three map slots (+0x1a0, +0x1c0, +0x1e0 within each 0x210-byte camera record) to identify stream/camera roles and determine whether this is on the MS Kinect path.
4. Only after those checks, implement an independently tested remap generator or adapt libfreenect2 registration; do not replace Kinect's factory calibration with FaceShift's generic camera map.
5. Continue ABI reconstruction in parallel: obtain exact .rdata RTTI/vftable pointer arrays for the plugin and sensor classes. No virtual method signatures are to be guessed.


## 2026-11-29 — Camera-record map-slot follow-up

1. Identify the owner/class of `FUN_18051b5b0` using constructor/destructor references and RTTI; map its state offsets (+0x90/+0xd0/+0x110 and +0x150/+0x170/+0x190) to named members only when corroborated.
2. Locate call sites of `FUN_18051b5b0` and decode the flag values to determine when each of the three map pipelines is rebuilt.
3. Trace the three camera-parameter records and map consumers to identify stream roles; do not label them RGB/depth/IR based only on their count.
4. Recover the remap quantization globals and exact map consumer before implementing byte-identical interpolation.


## 2026-11-29 — Caller/global trace refinement

1. Use the camera-state setup in `FUN_18050fb20` (resolution choices 80×60 through 1280×960) as a lead for recovering camera geometry globals, but do not assume it calls or owns `FUN_18051b5b0`.
2. Continue with raw binary data: locate initialization/xrefs for `DAT_1805cbb30`, `DAT_1805cbb34`, `DAT_1805cbb40`, and `DAT_1805ce9c0`; the adjacent camera setup proves multiple geometric uses, not numeric values.
3. Find the owner of `FUN_18051b5b0` by tracing constructor/destructor and RTTI references; then locate actual call sites and inspect the three map consumers.
4. Do not write a production remap quantizer until exact global values, rounding/weight-sum behavior, and consumer semantics are established.


## 2026-11-29 — Direct caller search outcome

1. Direct text search across available pseudocode chunks 001–052 found no callsite for `FUN_18051b5b0` outside its definition. Treat this as an incomplete-corpus/indirect-dispatch possibility, not proof of dead code.
2. Export Ghidra XREFs/call graph for address 0x18051b5b0 (and 0x18051bab0), including data references and thunk/function-pointer targets; do not rely solely on decompiler text search.
3. Trace constructor/destructor and RTTI for the state object accessed by `FUN_18051b5b0`, especially the vector at its camera-record container and state offsets +0x90/+0xd0/+0x110 and flags +0x150/+0x170/+0x190.
4. Resolve the actual repository path/ref for `fs-1_MSKinectSensorPlugin.dll.c`; the root path on the current work branch returned 404. Do not assume the source is absent from all branches or rename it without listing evidence.


## 2026-11-29 — Worker dispatch findings and remaining proof

1. Treat `FUN_18051d6c0` as the queue insertion/signal path, separate from the registered-sensor update traversal.
2. `FUN_18051d500` is the periodic traversal: under the registry mutex it gates each sensor with `FUN_18051b540` and invokes sensor vtable slot +0x08. `FUN_180510d40` remains a strong match for the Kinect update body, but do not finalize the slot mapping without the `.rdata` vtable array.
3. `FUN_18051d7e0` and `FUN_18051d990` are similar worker-loop candidates. Obtain their containing class/vtable references before assigning either to a Thread override.
4. Export the raw `fs::SensorDriverThread::vftable` and `fs::MSKinectSensor::vftable` arrays, including pointer targets/thunks. Also export the `fs::Thread` vtable and the bodies for start/stop/join.
5. Trace the two callback connections initialized at worker offsets +0x48/+0x58 and find the callsites that start and stop the worker. Establish actual shutdown order before designing listener stop, callback exclusion, queue drain, and buffer release.
6. Concurrency design warning: the original sensor traversal invokes virtual +0x08 while holding the registry mutex. The new adapter should not hold its registry/container lock across libfreenect2 calls or downstream frame processing unless a proven lock-order analysis permits it.
7. No code/build/runtime milestone was completed; keep the overall planning estimate at ~55%.


## 2026-11-29 — Teardown path findings

1. `FUN_18051c7b0` destroys the SensorDriver-owned worker and registry/queue state objects.
2. `FUN_18051c600` reaches `fs::Thread::~Thread` on the worker's Thread subobject (+0x28); the actual stop/join semantics remain unresolved because the destructor target is not decoded in the pseudo export.
3. `FUN_18051c6b0` disconnects/releases several Boost.Signals2 connection objects and tears down worker-owned state. Do not assume this alone stops a running thread.
4. `FUN_18051c8b0` calls `FUN_18051cce0` to clear the BlockingQueue and release queued callback/shared ownership before destroying queue synchronization primitives.
5. `FUN_18051cb90` is another queue-removal/cleanup loop, but its caller and lifecycle role are not established.
6. For the libfreenect2 adapter, enforce a safe explicit shutdown sequence: request stop, wake waits, join worker, disconnect callbacks, drain queued frames/callbacks, then stop/close device and free buffers. Validate against actual FaceShift lifecycle once vtable and callsite evidence is available.
7. Obtain the raw Thread vtable/destructor target and references to `FUN_18051cb90`; do not claim join-before-destroy based on current pseudo evidence.


## 2026-11-29 — Synchronizer mismatch/reacquisition regression coverage

- Re-read `adapter/FramePairSynchronizer.hpp` and its existing test file on branch `work/2026-11-29-remap-sync` before editing.
- Added focused regression cases to `adapter/tests/FramePairSynchronizerTests.cpp` for both timestamp-order mismatch directions: discard the older pending plane, retain the newer one, then successfully pair it with a newly published counterpart.
- Added a stale-publication case proving an older timestamp cannot overwrite a newer pending plane, followed by a valid pair check.
- Commit: `dbdc92c8a0619da312908ab9e11961cb22200669`.
- This is test-source progress only. The tests have **not** been executed in this session; no compiler result is claimed. The one-pending-plane replacement policy remains a provisional adapter policy, not a proven byte-for-byte reproduction of the original event waiters.
- No original pseudocode, decompiler export, DLL, or Release V1.0 file was modified. Overall planning estimate remains approximately 55%.


## 2026-11-29 — MSKinectSensor constructor and legacy buffer-mode model

Source: `coso.pseudo.part-047`, direct inspection of `FUN_18050b770` (0x18050b770), `FUN_18050b880` (0x18050b880), and related producer/acquisition routines.

### Constructor facts directly visible in pseudocode
- `FUN_18050b770` writes `fs::MSKinectSensor::vftable` to the sensor object's first pointer-sized field, allocates a 0x68-byte helper, and stores its returned pointer at `param_1[0x54]` = sensor offset +0x2A0.
- The helper initialization in `FUN_18050b880` sets two independent selectors at +0x28 and +0x2c to value 2. The corresponding allocation branches map selector 0/1/2/3 to 80×60 / 320×240 / 640×480 / 1280×960.
- The first staging allocation is `width*height*2` and is stored at helper +0x30. The second is `width*height*4` and is stored at helper +0x38. Combined with the prior `FUN_18050fb20` state mapping, these are the depth and color mode/buffer paths respectively; preserve the distinction between legacy staging format and Kinect v2 native frame format.
- Default selector 2 therefore allocates a 640×480 2-byte-per-pixel plane and a separate 640×480 4-byte-per-pixel plane.
- `FUN_180510d40` accesses the helper through sensor +0x2A0 before the synchronization/update work. This ties the constructor's helper allocation to the known sensor update path.

### Adapter code added
- Added `adapter/LegacySensorMode.hpp`: ABI-independent selector-to-dimensions mapping and overflow-checked depth/color staging byte-size calculation. It deliberately does not model the FaceShift C++ object layout, Kinect native dimensions, registration, or calibration.
- Added `adapter/tests/LegacySensorModeTests.cpp`: checks all four selector mappings, both byte counts, and invalid selector handling.
- Local C++17 compile/run passed with `-Wall -Wextra -Wpedantic -Werror -fsanitize=address,undefined` using the exact committed header/test contents. This is a standalone host compiler test, not MSVC, libfreenect2, FaceShift, or hardware integration.
- Commits: header `7d2735d00f95218d0cf98c4b7848f89f7e5395fa`; test `fd5fe6c5d914524a404f5e401bce10d4944cf2c4`.

### ABI cautions and next work
- The decompiler currently renders `FUN_18050b880` as a two-parameter function even though its callsite in `FUN_18050b770` passes additional arguments. Treat this as a prototype/callsite typing discrepancy; do not assign semantics to the extra arguments without raw disassembly/calling-convention verification.
- The constructor proves the MSKinectSensor vftable pointer is installed, but does not expose its raw slot array. It does not yet prove the plugin-interface ABI or registration entry point.
- Next inspect the full sensor constructor/destructor pair and helper teardown, then map exact helper offsets consumed by `FUN_18050f2e0`, `FUN_18050f3e0`, and `FUN_180510d40`. In parallel, obtain raw Ghidra .rdata/RTTI/vftable pointer arrays and xrefs; do not infer virtual signatures from the update behavior alone.
- Original pseudocode exports, original DLL, and Release V1.0 remain unmodified. Global project planning estimate remains ~55%; no native plugin, FaceShift load, or Kinect delivery milestone is claimed.


## 2026-11-29 — Legacy staging-helper release routine located

Additional inspection of `coso.pseudo.part-047` identified `FUN_18050bd20` (0x18050bd20): it receives a pointer to a helper object, calls `operator_delete__` on the pointers stored at helper offsets +0x30 and +0x38, then deletes the helper object itself. These offsets match the two allocations observed in `FUN_18050b880` (depth and color staging buffers). This is a strong structural match for the helper/buffer release routine, but its caller and exact C++ ownership wrapper are not yet established from this pseudo chunk; do not assign it as the sensor destructor without xref evidence.

Next: export raw xrefs/callers for `FUN_18050bd20` and the sensor destructor candidate(s), confirm the helper pointer at sensor +0x2A0 is passed to this deleter, and establish shutdown ordering before coding production ownership. Keep the helper's native object layout opaque in the adapter; only the verified dimensions/byte-count model is implemented.


## 2026-11-29 — MSKinectSensor deleting-destructor path confirmed

Source: `coso.pseudo.part-047`, direct inspection of `FUN_18050c4b0` (0x18050c4b0), `FUN_18050bd20`, `FUN_18050f2e0`, `FUN_18050f3e0`, and `FUN_180510d40`.

### Sensor teardown evidence
- `FUN_18050c4b0(undefined8 *param_1,uint param_2)` reads the helper pointer from `param_1[0x54]` (sensor +0x2A0), writes `fs::MSKinectSensor::vftable` to the sensor's first pointer, frees helper allocations at +0x30 and +0x38, then frees the helper.
- It then calls `FUN_1805182e0(param_1)` to clean up additional sensor state. If bit 0 of `param_2` is set, it also calls `operator_delete(param_1)`. This is strong direct evidence of a deleting-destructor-style routine; do not assume more about its virtual slot until the vtable array/callsite is exported.
- `FUN_18050bd20` independently frees the same two helper buffers and helper allocation, but it is not needed as the sensor destructor identification now that `FUN_18050c4b0` explicitly performs this sequence.
- No xref to `FUN_18050bd20` was found in the adjacent pseudocode chunks 046 and 048 or elsewhere in chunk 047 beyond its own definition. Its actual caller remains unresolved.

### Capture-buffer roles clarified
- `FUN_18050f2e0` waits on helper handle at +0x20 and copies acquired data into helper +0x38 (the 4-byte-per-pixel staging buffer); `FUN_18050f3e0` waits on helper handle at +0x18 and copies into helper +0x30 (the 2-byte-per-pixel staging buffer).
- `FUN_180510d40` subsequently reads helper +0x30 as 16-bit depth samples, converts each sample using `sample >> 3` to float, and reads helper +0x38 as 4-byte pixels while writing three color bytes per output pixel in reversed channel order. This independently supports depth at +0x30 and color at +0x38.
- The capture routines also call through the underlying device object's vtable at offsets +0x48 and +0x50, and through a secondary interface at +0x28 and +0x38. These are observed call offsets only; exact virtual method signatures and interface types still require vtable/RTTI evidence.

### Consequence for implementation
- The sensor-owned helper has a clear lifecycle boundary: constructor allocates it, capture/update paths consume its buffers, and `FUN_18050c4b0` releases both buffers and helper before completing sensor cleanup.
- Adapter implementation should mirror safe ownership and shutdown ordering, but must not reproduce FaceShift's private object layout or call these private routines. Keep native Kinect v2 capture buffers separate from the legacy 640×480 staging buffers.

### Remaining work
- Export raw vtable pointer arrays and xrefs to `FUN_18050c4b0` to establish its virtual slot and exact deleting-destructor dispatch.
- Inspect `FUN_1805182e0` and adjacent sensor cleanup routines to enumerate handles, events, device interfaces, and synchronization objects; establish whether capture is stopped before helper memory is released.
- Keep global project planning estimate at **~55%**. This is a reverse-engineering milestone, not a native plugin/build/integration milestone.


## 2026-11-29 — Base Sensor cleanup order inspected; shutdown hazard flagged

Source: `coso.pseudo.part-047`, `FUN_1805182e0`, `FUN_1805195c0`, `FUN_180519960`, `FUN_180518190`, and `FUN_1805180b0`.

- `FUN_1805182e0`, called by the MSKinectSensor deleting-destructor `FUN_18050c4b0`, first changes the vtable to `fs::Sensor::vftable`, queries state through `FUN_1805195c0(param_1[1] + 0xa0)`, and if that returns true calls `FUN_180519960` on the same state object.
- `FUN_180519960` obtains an interface through `FUN_180519cc0`, calls virtual offsets +0x10, writes a byte-sized false value at interface offset +8, then calls virtual +0x18. The exact interface contract is not yet identified; describe this only as a conditional state/shutdown sequence, not as proven stream-stop semantics.
- After that conditional sequence, `FUN_1805182e0` releases the sensor's device/helper state at `param_1[0x53]` through `FUN_180518190`, destroys several embedded synchronization/container members, and releases the object at `param_1[1]` through `FUN_1805180b0`.
- Important ordering observation: `FUN_18050c4b0` frees the RGB/depth staging helper at sensor +0x2A0 **before** calling `FUN_1805182e0`. Therefore the destructor alone does not prove that capture threads have already stopped before staging memory is released. The real shutdown caller and thread-quiescence guarantee remain critical unknowns.
- `FUN_18050fac0` is a separate stop/close-looking routine: it invokes a device vtable method at +0x20, then closes helper event handles at +0x18 and +0x20. Do not yet conflate it with the conditional state sequence in `FUN_1805182e0`; establish call order/callers first.
- Implementation consequence: stop and join all libfreenect2 capture/processing workers and prevent callbacks/publication before releasing any staging buffers or sensor-owned state. This is a conservative adapter safety rule, not a claim that FaceShift's original implementation uses the same thread model.

Next: inspect `FUN_18050fac0` callers and raw xrefs to `FUN_18050c4b0`; identify the interface/vtable returned by `FUN_180519cc0`, then recover the device and sensor vtable arrays. Keep project estimate at **~55%**.


## 2026-11-29 — Native device initialization sequence mapped (partial)

Source: `coso.pseudo.part-047`, direct inspection of `FUN_18050f000`, `FUN_18050fac0`, `FUN_18050f2e0`, and `FUN_18050f3e0`.

- `FUN_18050f000` serializes initialization with the mutex at sensor +0x298 +0xA0. It first calls the device object's vtable offset +0x18 with argument `0x22`; on success it creates an event at helper +0x18.
- It then calls device vtable offset +0x30 with stream-kind argument `4` and selector at helper +0x28; after success it creates a second event at helper +0x20 and calls the same vtable offset +0x30 with stream-kind argument `1` and selector at helper +0x2C.
- After both configuration calls succeed, it calls device vtable offset +0x38 with helper +0x08 and flag `0x20000`, clears helper timestamp/state fields +0x50/+0x58, initializes downstream state, and sets helper byte +0x64 to 1.
- The consumer routines corroborate the helper layout: `FUN_18050f3e0` waits on +0x18 and writes the 2-byte staging buffer at +0x30; `FUN_18050f2e0` waits on +0x20 and writes the 4-byte staging buffer at +0x38. The stream-kind values 4 and 1 are observed constants; their exact symbolic meanings are not yet proven.
- `FUN_18050fac0` invokes device vtable offset +0x20, then closes the two event handles at helper +0x18 and +0x20. It is a strong stop/handle-cleanup candidate, but the pseudocode chunk does not expose its caller or establish whether it is always called before the deleting destructor.
- Failure handling in `FUN_18050f000` returns false when any setup call fails. The pseudocode shown does not visibly unwind every partially-created event/stream at each failure point; inspect surrounding callers/exception cleanup before designing rollback semantics.

### Adapter implications
- Model the two independent stream configurations and their separate event/ready paths, but map Kinect v2 stream kinds to libfreenect2 frames explicitly rather than copying the legacy numeric constants as if they were libfreenect2 identifiers.
- Treat `+0x18` and `+0x20` as two independent synchronization handles. Shutdown must stop device activity and quiesce consumers before closing handles or freeing staging buffers, regardless of whether the original code's caller guarantees that ordering.
- Device virtual offsets +0x18, +0x20, +0x30, +0x38, and +0x48 are now observed in initialization, stop, and acquisition paths; signatures and interface identity remain unverified until raw vtable/RTTI evidence is available.

Next: trace the external caller of `FUN_18050f000` and `FUN_18050fac0`, recover the underlying device vtable, and inspect the error/partial-initialization paths. Keep global project planning estimate at **~55%**.


## 2026-11-29 — Driver discovery and sensor registration path identified

Sources: `coso.pseudo.part-047` functions `FUN_180506250`, `FUN_180506be0`, `FUN_18050f680`, `FUN_18050b770`, `FUN_180506d10`; `coso.pseudo.part-048` function `FUN_18051b490`.

### Discovery path
- `FUN_180506250(param_1)` locks the driver mutex at `*(param_1+8)+0x40`, invokes `Ordinal_5` to obtain a count, then iterates candidates through `Ordinal_6(index, *(param_1+0x18))`.
- For each successful candidate retrieval it calls the candidate interface at vtable offset +0xD0; on the selected candidate it invokes vtable offset +0x10. The exact COM/SDK method names are not present in the pseudocode, so keep the ordinals and vtable offsets as raw observations.
- If no candidate is accepted, it reports that no Microsoft Kinect SDK-compatible 3D sensor is available. When a candidate is selected, it logs “MS Kinect device connected.”
- It then calls `FUN_18050f680`, which allocates a 0x2A8-byte `fs::MSKinectSensor` object and calls its constructor `FUN_18050b770`. It registers the resulting shared pointer under the name “Microsoft Kinect” via `FUN_18051b490`, passing the manager subobject at `*(param_1+8)+0x30`.
- `FUN_18051b490` takes the manager mutex at `sensor-manager + 0x298 + 0xA0`, replaces the stored shared pointer at manager +0x20, and releases the previous shared pointer. This confirms the sensor is published through a manager-owned shared pointer, not simply retained as a raw allocation.
- `FUN_180506360` and `FUN_18050636e` contain near-duplicate fragments of the same discovery/registration sequence, likely compiler/decompiler exception or continuation artifacts. Do not treat them as independent discovery implementations until their raw control-flow boundaries are recovered.

### Driver-side release path
- `FUN_180506be0(param_1)` locks the same driver mutex, checks the device interface stored at `param_1+0x18`, calls its vtable offset +0x10, and clears the stored pointer. This is a strong device-interface release/close candidate, but the exact method name and its call order relative to sensor teardown remain unresolved.

### Architectural consequence
- Separate three layers in the adapter design: (1) backend device discovery/open, (2) FaceShift-facing sensor object creation/registration, and (3) stream initialization/acquisition. The original code itself separates the driver discovery callback from sensor construction and the later stream setup routine `FUN_18050f000`.
- For the libfreenect2 implementation, discovery/open will be owned by the backend adapter; the FaceShift-facing sensor wrapper should be registered only after backend initialization succeeds. If registration fails, release the backend and all partially created resources.
- The original driver checks for an SDK-compatible Microsoft Kinect device. The exact SDK API is not reconstructed; do not attempt to reproduce these proprietary ordinals. The new plugin must use libfreenect2 exclusively as already agreed.

### Remaining questions
- Recover the caller/registration mechanism that schedules `FUN_180506250` and the shutdown caller of `FUN_180506be0`.
- Determine whether the driver release routine runs before the FaceShift sensor deleting destructor, and establish the exact ownership relationship between the driver-held SDK interface and the sensor's helper/device pointer.
- Recover the manager/plugin vtables and exact registration interface before writing ABI-facing code.

Project estimate remains **~55%**; this is meaningful discovery/ownership progress, but the new native backend and FaceShift ABI bridge are not implemented or compiled.


## 2026-11-29 — Generic container callbacks separated from sensor lifecycle

Additional inspection of `coso.pseudo.part-047`:
- `FUN_180505ba0` traverses an ordered tree and erases nodes through `FUN_1805057c0`; `FUN_180505c80` and `FUN_180505d90` perform ordered-tree lookup/relink/erase operations using a two-component integer key. These are container implementation routines, not Kinect stream capture functions.
- `FUN_180506020` and `FUN_180506130` run under a `CRITICAL_SECTION`, walk entries in that container, call per-entry virtual methods at +0x10 and +0x18, and conditionally remove entries. Their role is generic entry/observer maintenance; no direct link to `FUN_18050f000`, `FUN_18050fac0`, or frame acquisition has been established.
- `FUN_180504150` and `FUN_180504170` are small callback wrappers that gate calls to those two maintenance routines using counters at offsets +0x114..+0x11C of a surrounding object. This is evidence of a callback/notification layer, but not enough to identify it as the MS Kinect driver scheduler.
- A textual scan of `coso.pseudo.part-045` through `part-052` still finds no caller references for `FUN_180506250`, `FUN_180506be0`, `FUN_18050f000`, or `FUN_18050fac0` outside their own definitions in part-047. This does not rule out indirect vtable dispatch or references in unscanned data/raw disassembly.

Do not label these container/callback routines as the sensor scheduler without vtable, RTTI, or raw control-flow evidence. Next investigation should pivot to constructor/vtable data and registration of the driver callback object. Progress remains **~55%**; no production plugin code or FaceShift ABI integration was added in this pass.


## 2026-11-29 — MSKinectSensorDriver construction and owned interface slot

New evidence from `coso.pseudo.part-047`:
- `FUN_180503a10` is the `fs::MSKinectSensorDriver` constructor: it first calls base initialization `FUN_18051c4c0`, installs `fs::MSKinectSensorDriver::vftable`, allocates an 8-byte holder, initializes the holder to null, and stores it at object offset `+0x18` (`param_1[3]`).
- `FUN_1804fee90` allocates a shared-control/object block (`0x30` bytes), marks its control block as `std::_Ref_count_obj<fs::MSKinectSensorDriver>`, constructs the driver at `puVar1 + 2` via `FUN_180503a10`, and packages it through `FUN_180524bf0`. This confirms the driver is created as a shared-owned object in this path, rather than being a bare stack object.
- `FUN_180504d60` is the driver deleting-destructor-style routine: it restores the driver vtable, deletes the holder stored at `+0x18`, calls base cleanup `FUN_18051c7b0`, and conditionally deletes the driver allocation when bit 0 of its flags is set.
- This explains the storage shape used by `FUN_180506250`/`FUN_180506be0`: offset `+0x18` is a separately allocated pointer holder whose contained pointer is populated/cleared by the discovery/release routines. The holder's allocation and null initialization are now directly evidenced. The exact device-interface type and method at vtable `+0x10` remain unknown.
- The constructor alone does not reveal where `FUN_180506250` is registered or invoked. `FUN_1804fee90` is a shared-object construction helper; its own presence is not proof of scheduler registration. Textual xref scans across parts 045–052 still show no external callsite for `FUN_180506250` or `FUN_180506be0`.

Next: inspect the `fs::MSKinectSensorPlugin` virtual methods and plugin initialization/destruction path to find where the driver shared pointer is stored and how its callbacks are connected. Preserve the raw function names and offsets until the vtable contents/call targets are recovered. Project estimate remains **~55%**; no native backend or ABI bridge has been implemented.
## 2026-11-29 — Current implementation tasks (supersedes the older Ghidra-first task lists below)

1. Configure and run the new pure C++ tests from `adapter/` with CMake/CTest. Fix compile/test failures before adding more code.
2. Compile the optional capture-header probe against the user's installed libfreenect2 v0.2.0 headers. This is compile validation only; no Kinect is required for that step.
3. On the existing working Kinect setup, run the capture session and record the actual Color/Depth formats, dimensions, status, timestamp deltas, and frame rate. Choose the strict pairing threshold only after measuring/confirming the original threshold and timestamp units.
4. Implement calibrated depth/color registration/remapping as a separate stage. Do not resize 512x424 depth or 1920x1080 color with an arbitrary nearest-neighbor resize; libfreenect2 v0.2.0 exposes factory camera parameters and a Registration API, but compatibility with FaceShift's internal calibration contract must be validated.
5. Only after acquisition and geometry are validated, resume the FaceShift plugin ABI work (Qt 4.8.6 loader, SensorPlugin/SensorPluginInterface vtables, sensor enumeration and lifecycle). The acquisition header is not itself a loadable FaceShift plugin.

No additional Ghidra export is currently requested. Investigate a specific binary detail only if one of the implementation tests or runtime observations blocks the next step.

---



### Validation update — 2026-11-29

- Completed: SDK-independent CMake/CTest suite passed on Windows and Ubuntu in GitHub Actions run `46328729785`.
- Next: compile the optional capture probe against the actual installed libfreenect2 v0.2.0 headers, then perform a real Kinect acquisition test. No new Ghidra output is requested.


### Reverse-engineering closure note — 2026-11-29

- Resolved by dataflow: `FUN_18050f2e0` is the color callback and `FUN_18050f3e0` is the depth callback. Do not request another Ghidra export just to answer this.
- The remaining unknowns are now implementation-validation issues: original timestamp threshold conversion, calibration/registration behavior, and FaceShift ABI. Continue from the adapter code and tests rather than generating more numbered exporters.

## Immediate next step — compile against installed libfreenect2 headers

Run this in PowerShell from the repository root, replacing the path with the directory that contains `libfreenect2\libfreenect2.hpp`:

```powershell
.\adapter\validate-libfreenect2.ps1 -IncludeDir "C:\libfreenect2\include"
```

This is a compile-only check and does not require the Kinect connected. If it fails, capture the complete compiler output; no new Ghidra export is needed. If it passes, proceed to a small linked/live capture diagnostic to record actual frame formats, dimensions, statuses, timestamp deltas and frame rate before choosing a pairing threshold. Do not proceed to arbitrary resizing or assume the original `uint16 >> 3` depth conversion equals libfreenect2 float millimeters.

## Next — repeat automated SDK-header probe, then inspect link/runtime prerequisites

1. Re-run `adapter/validate-libfreenect2.ps1` with only `-IncludeDir "..\libfreenect2\include"`; it should auto-detect the generated config header under the sibling `build` tree.
2. If it passes, inventory the actual libfreenect2 build outputs and dependencies (library file, USB backend, TurboJPEG/OpenCL choices, and runtime DLLs) before adding a linked diagnostic. Do not guess library names or dependencies.
3. Build a small capture diagnostic that opens the Kinect and reports actual color/depth formats, dimensions, status, timestamp-delta distribution, and frame rate. Run it only after link configuration is grounded in the actual build outputs.
4. Keep the pairing threshold explicit until measurements and the original DLL threshold units are reconciled.
5. Registration/remapping and FaceShift Qt 4.8.6 ABI remain later milestones; do not claim the adapter is a FaceShift-loadable plugin.

## Immediate next step — linked Kinect device probe

1. Pull the latest `work/2026-11-29-remap-sync` commit.
2. Configure the optional `libfreenect2_device_probe` with the actual paths to `include`, generated `build` headers, `build\lib\Release\freenect2.lib`, and `build\bin\Release` DLLs; exact PowerShell commands are in `adapter/README.md`.
3. Build only `libfreenect2_device_probe`, then run it with the Kinect connected. Save the complete output.
4. Use the observed dimensions/formats/status/timestamp deltas and frame rate to determine whether live acquisition is healthy. Do not infer the original FaceShift threshold from the probe alone.
5. Only after live capture works, investigate registration/calibration compatibility and then FaceShift Qt/plugin ABI. No plugin load is claimed yet.


## 2026-11-29 — Sustained acquisition passed; next registration milestone

- Physical Kinect v2 serial `007406443747` passed a 600-pair live test: 600 complete Color+Depth maps, status 0, no incomplete maps, no listener timeouts; 40.616 s total. Depth 512x424 Float; Color 1920x1080 BGRX. Color/depth timestamp delta stayed 179–180 ticks (~17.9–18.0 ms).
- Startup still logged an RGB packet-size/sequence warning and two depth packet-loss notices. Do not claim packet-perfect transport.
- Investigate cadence separately: sampled consecutive pair timestamps advance ~533–534 ticks (~53 ms), while wall-clock consumed rate is 14.77 pairs/s. Extend probe to report consecutive Color and Depth timestamp gaps and gap histograms, independently from within-pair delta and wall-clock rate.
- Next implementation milestone: add a separate diagnostic using `libfreenect2::Registration` constructed from `device->getIrCameraParams()` and `device->getColorCameraParams()`; process the live RGB+Depth pair into 512x424 undistorted depth and registered color outputs. Keep raw frames intact and report output dimensions/formats/status.
- Important limitation: libfreenect2 documents Registration as mapping color onto the depth-image grid using factory parameters and a reverse-engineered formula; its own documentation says the extrinsic parameters are not fully understood. This is a useful baseline diagnostic, not proof of FaceShift calibration compatibility.
- Compare registration geometry against the recovered FaceShift camera transform/mode contract before using it in the plugin. Do not resize planes arbitrarily.
- Detailed runtime record: `reports/2026-11-29-kinect-v2-sustained-capture.md`.


### Next user validation — libfreenect2 Registration probe (source added, not yet tested)

1. Pull the latest `work/2026-11-29-remap-sync` branch.
2. Re-run the same CMake configure command from `adapter/README.md` to regenerate the project with the new `libfreenect2_registration_probe` target.
3. Build `libfreenect2_registration_probe` and run it for 120 pairs with serial `007406443747`; commands are documented in `adapter/README.md`.
4. Inspect complete output for compile/link/runtime errors, valid and invalid undistorted depth counts, depth range, registered-color nonzero pixels, and output dimensions/formats.
5. This only validates execution of libfreenect2's factory-parameter Registration path. Its documentation calls the transform reverse-engineered and its extrinsics not fully understood; compare against FaceShift's recovered calibration/coordinate contract before integrating.
6. Separately improve acquisition cadence telemetry: track consecutive depth and color timestamp gaps and compare them with wall-clock consumption. Do not infer dropped frames from the current per-pair delta statistic.


## 2026-11-29 — Registration probe passed; calibration comparison is next

The user's Windows build and 120-pair Kinect runtime test of `libfreenect2_registration_probe` passed. This supersedes the immediately preceding section that described the probe as “source added, not yet tested.”

1. **Do not request another Ghidra dump yet.** Reuse the existing pseudocode and reverse-engineering notes, especially `FUN_18050fb20` (original camera geometry/mode setup), `FUN_180510d40` (depth/color plane construction), and the FaceShift frame dimensions/transform path.
2. Compare the original FaceShift geometry contract with libfreenect2 `Registration`: input/output dimensions, camera intrinsics/extrinsics, projection and coordinate conventions, mirroring/rotation, depth units, and whether color is expected on the depth grid. Keep each confirmed fact separate from assumptions.
3. Before changing the adapter's raw planes, design a reproducible geometric validation using a checkerboard/planar target at a measured distance. Validate color-to-depth alignment and depth scale; nonzero counts/checksum alone are insufficient.
4. Keep the Registration stage optional and separate from acquisition. Do not feed its outputs into FaceShift until the calibration and pixel-format contract is reconciled.
5. In parallel, extend `libfreenect2_device_probe` to report consecutive Color and Depth timestamp gaps (min/mean/max and a histogram or frequency counts) plus wall-clock capture duration. The current registration run has no timing/gap telemetry, and earlier 600-pair output showed a cadence discrepancy that remains unexplained.
6. After geometry is grounded, resume the Qt 4.8.6 FaceShift plugin ABI implementation and lifecycle work. No FaceShift-loadable plugin, device enumeration inside FaceShift, or facial tracking is verified yet.

**Current verified milestones:** SDK-independent tests 4/4 passed; installed SDK header compile passed; physical Kinect live capture 600/600 pairs completed with parser warnings; factory-parameter Registration probe compiled and processed 120/120 pairs with populated outputs. None of these milestones constitutes a FaceShift plugin load/tracking test.


## Immediate user validation — per-stream timestamp gaps

The capture diagnostic now records Color and Depth timestamp gaps independently, in addition to within-pair delta and wall-clock rate. This source revision is **not yet compiled or runtime-tested**.

From C:\KinectDev\coso-pseudo after pulling the latest branch:

~~~powershell
cmake --build .\adapter\build-libfreenect2-sdk --config Release --target libfreenect2_device_probe

& ".\adapter\build-libfreenect2-sdk\Release\libfreenect2_device_probe.exe" "007406443747" 600
~~~

Send the complete output. Compare Color and Depth gap histograms separately with the 600-pair run's wall-clock rate (14.77 pairs/s) and the earlier sampled ~533–534 tick timestamp advances. Do not infer exact sensor cadence or packet loss from a single gap value; look for stable modes/multiples and retain the parser warnings in the record.

After this hardware check, the main engineering task remains calibration/coordinate comparison between the original FaceShift geometry path (FUN_18050fb20) and libfreenect2 factory registration. No further numbered Ghidra export is currently needed.


## 2026-11-29 — Timestamp-gap test passed; next isolate host delivery timing

The user successfully compiled and ran the updated device probe for 600 pairs. Results are recorded in PROGRESS.md, TECHNICAL_LOG.md, and reports/2026-11-29-kinect-v2-timestamp-gaps.md.

### Immediate engineering task
1. Extend the probe to record steady-clock host arrival time immediately after each successful waitForNewFrame, separately from device timestamps.
2. Report host inter-arrival min/mean/max and total host span for the same 600 pairs. Compare with device timestamp span (~32.0 s) and wall-clock capture duration (40.706 s).
3. Preserve the independent Color/Depth device timestamp-gap histograms and within-pair skew.
4. If useful, perform a controlled consumer-speed test later; do not add arbitrary sleeps to the primary measurement until a baseline host-arrival measurement is captured.
5. Do not infer native Kinect sensor cadence, exact dropped-frame count, or queue latency from the current data alone. One 1067-tick interval is roughly double the common 533/534-tick interval; location/cause unknown.
6. After timing behavior is better characterized, resume the FaceShift geometry/calibration comparison (especially FUN_18050fb20 vs libfreenect2 factory registration). No additional numbered Ghidra dump is currently requested.

### Current verified milestones
- SDK-independent tests: 4/4 passed.
- libfreenect2 SDK compile/link and physical Kinect open/start/stop/close: passed.
- 600-pair capture: 600 valid, zero bad-status, incomplete maps, or listener timeouts; parser RGB mismatch warning at startup.
- 120-pair factory Registration run: 120 processed, zero listener timeouts, populated 512x424 registered output; calibration compatibility remains unproven.
- Updated 600-pair timing probe: exact per-stream gap histograms recorded; host-arrival telemetry is the next instrumentation task.
- No FaceShift-loadable plugin, plugin ABI bridge, in-FaceShift device enumeration, or facial tracking is verified.


## Immediate next step — host-arrival timing probe

The capture probe now records host delivery timing using `std::chrono::steady_clock` immediately after a successful paired listener wait. This source update is **not yet compiled or runtime-tested on Windows**.

Run from `C:\\KinectDev\\coso-pseudo`:

~~~powershell
cmake --build .\\adapter\\build-libfreenect2-sdk --config Release --target libfreenect2_device_probe

& ".\\adapter\\build-libfreenect2-sdk\\Release\\libfreenect2_device_probe.exe" "007406443747" 600
~~~

If the build succeeds, capture the complete output. Compare:
- host pair-arrival span and min/mean/max inter-arrival;
- device Color and Depth timestamp gap distributions;
- within-pair Color/Depth skew;
- wall-clock elapsed time and observed pair rate.

Do not infer USB arrival time, sensor exposure cadence, queue depth, or exact dropped-frame count from these measurements alone. After this measurement, resume geometry/calibration comparison of `FUN_18050fb20` against libfreenect2 factory registration. No additional numbered Ghidra dump is currently requested.
\n\n## 2026-11-29 — Timing discrepancy resolved; resume geometry work\n\nThe latest 600-pair run recorded 40,000.20 ms between first and last host listener returns, mean host inter-arrival 66.78 ms, and mean device timestamp gap 534.22 ticks. Current upstream libfreenect2 documentation specifies 0.125 ms/tick (typical 533-tick increments at 15 Hz). That scale matches the measured host timing: 534.22 × 0.125 ms ≈ 66.78 ms. The v0.2.0 header's `roughly or exactly 0.1 millisecond` comment is not precise enough to use as an exact conversion. The earlier apparent 8.7-second discrepancy was a conversion mistake, not measured backlog. Keep thresholds in raw ticks.\n\n### Next: FaceShift geometry/calibration contract\n1. Resume from the existing Ghidra evidence for `FUN_18050fb20`; do not request new numbered exports unless a specific unresolved operand or call target blocks analysis.\n2. Recover the exact camera intrinsics/extrinsics, projection/remap operations, selected input dimensions/modes, and output coordinate conventions used by the original path. Separate confirmed facts from inferred behavior.\n3. Compare those facts with the device factory `getIrCameraParams()`, `getColorCameraParams()`, and `libfreenect2::Registration::apply()` contract.\n4. Verify depth units and conversion: original FaceShift consumer reads uint16 samples and shifts right by 3 before writing float; libfreenect2 supplies Float depth in millimeters. Do not equate these representations without proof.\n5. Verify color channel order, horizontal mirroring, orientation, and whether FaceShift expects raw, undistorted, or registered color/depth planes.\n6. Only after the contracts match, add a separately tested registration/conversion path to the adapter. Do not change the existing raw acquisition path or claim plugin compatibility yet.\n\nThe host-arrival timing probe is complete. No additional capture-timing run is currently needed.\n