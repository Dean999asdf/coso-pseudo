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


## 2026-11-29 — Immediate follow-up after strict-boundary audit

1. Run `adapter/tests/FramePairSynchronizerTests.cpp` unchanged with the project's supported compiler and sanitizers where available; confirm the new exact-equality case fails before the fix and passes after it. Do not mark this as tested until an actual compiler/test result is recorded.
2. Inspect the full Ghidra Listing for `FUN_1805270c0` and its stack/object layout at the call in `FUN_180526df0`; resolve the coordinate helper's fields and exact pixel-center convention instead of guessing from the decompiler's opaque pointer arithmetic.
3. Trace callers and consumers of the map created by `FUN_180526df0`, especially `FUN_18051b5b0` and `FUN_180526a80`, to determine whether this remap belongs to the MS Kinect depth/color registration path or a separate camera-calibration subsystem.
4. Continue the primary ABI blocker in parallel: export the raw `.rdata` QWORD arrays and RTTI for `fs::MSKinectSensor::vftable`, `fs::SensorPlugin`, `fs::SensorPluginInterface`, and the nested device vtable; verify whether outer sensor slot +0x08 targets `FUN_180510d40` and identify nested device slot +0x60.
5. Keep the adapter tolerance configurable until `DAT_1805cbb70` and the libfreenect2 v0.2.0 timestamp clock conversion are established. The strict comparator is now source-correct relative to the recovered FaceShift condition, but the numeric tolerance is still unknown.
6. No progress-percentage increase until the Windows x64/MSVC plugin builds, FaceShift loads/enumerates it, and sustained RGB/depth delivery is validated.


## 2026-11-29 — Acquisition lifecycle cross-check: next actions

1. In Ghidra Listing, resolve `fs::SensorDriverThread::vftable` and the base `fs::Thread::vftable`; map raw QWORD slots to `FUN_18051d7e0`, `FUN_18051d990`, and base start/stop/join methods. Do not choose a run-loop candidate from decompiler similarity alone.
2. Inspect the raw code and embedded member-function pointer constants for `LAB_18051d9f0` and `LAB_18051da00`; map both Boost.Signals2 callbacks initialized by `FUN_18051bf60`.
3. Inspect `FUN_18051b230` and its callees to prove which registry receives the shared MSKinectSensor created by `FUN_18050f680`; then trace the matching unregister path and shared_ptr lifetime.
4. Search all Ghidra XREFs/callers of `FUN_180513240` to determine whether the zero-timeout poll method is invoked by UI/manual update, a scheduler, or another dispatch path.
5. Resolve shutdown ordering from actual call paths: sensor stop (`FUN_18050fac0`), driver-thread stop/join, unregister, event closure, and helper buffer release. Do not implement teardown until callback exclusion and join guarantees are proven.
6. Obtain raw nested device vtable data to resolve slots +0x18/+0x20/+0x30/+0x38/+0x48/+0x50/+0x60 and exact signatures. Current setup confirms how these slots are used, not their target implementations.
7. Keep ~55% overall. This lifecycle work is reverse-engineering only; no native adapter/plugin build or FaceShift runtime validation has occurred.


## Updated findings — registry and queue ownership

1. Treat `FUN_18051b230` as shared_ptr assignment only; do not label it registration.
2. Use `FUN_180506250` as the primary sensor-connect/registration function. Verify its complete tree insert/update and identify the corresponding disconnect/erase path from its XREFs and related driver functions. `FUN_18051b490` only attaches the driver shared_ptr to sensor state under the sensor mutex.
3. Map `FUN_18051d6c0` as queue enqueue and `FUN_18051d5f0` as a queue/list removal helper; inspect XREFs before assigning the latter a public role. Queue elements own both a sensor shared_ptr and a callable.
4. Decode the signal callback thunks and inspect the raw `fs::SensorDriverThread::vftable` / base `fs::Thread::vftable` before selecting the worker entry point.
5. Trace disconnect/erase, sensor stop, worker stop/join, callback disconnection, event closure, and buffer release as one ordered teardown graph. Do not implement shutdown from inferred ordering.
6. Keep overall estimate at ~55% until compile, FaceShift load, and runtime/hardware milestones.


## Updated teardown investigation

1. FUN_18051c7b0 is the SensorDriver destructor: thread object first, driver state second. Do not treat this alone as proof of safe shutdown.
2. Inspect the actual implementation/call target of fs::Thread::~Thread and its stop/join behavior. The decompiler currently shows an unresolved indirect/external call.
3. Map the two Boost.Signals2 connections created by FUN_18051bf60 (FUN_18051cdb0, FUN_18051ce20) to their bound SensorDriver methods; RTTI in FUN_18051d3c0 identifies a zero-argument SensorDriver member bind, but not yet the method semantics.
4. Queue destructor FUN_18051c8b0 calls FUN_18051cce0 to destroy pending tasks and release their sensor shared_ptrs. Prove worker termination/join occurs before this drain in the real call graph.
5. Keep device enumeration stop FUN_180506be0 distinct from sensor stream stop FUN_18050fac0; establish their call order from callers/XREFs.
6. Do not implement teardown until base thread stop/join, callback disconnection, queue draining, registry erase, and device/stream stop ordering are all established. Overall estimate remains ~55%.


## Immediate next reverse-engineering tasks — 2026-11-29
1. Recover the bodies/call targets behind `LAB_18051d9f0` and `LAB_18051da00`; correlate them with emissions of driver-state signals +0x50 and +0xD0.
2. Recover the actual `fs::Thread` vtable/constructor/destructor dispatch and the `fs::SensorDriverThread::vftable` QWORD array. Do not infer join/stop semantics from destructor call order.
3. Locate signal emission call sites for the seven driver-state signals and map their lifecycle meaning.
4. Continue tracing sensor registry removal and device stop order; then close the plugin factory/interface ABI with Ghidra .rdata/RTTI/Listing exports.
5. Only after those contracts are sufficiently established, begin the separate x64 MSVC native plugin implementation around the existing libfreenect2 adapter scaffold.



## 2026-11-29 — Adapter boundary test completed; ABI evidence remains active

Completed in this session:
1. Corrected the extreme timestamp test in adapter/tests/FramePairSynchronizerTests.cpp. The strict FaceShift boundary rejects delta == tolerance, including UINT64_MAX; delta UINT64_MAX - 1 is accepted.
2. Ran the reconstructed adapter test with GCC C++17, AddressSanitizer, and UndefinedBehaviorSanitizer: PASS. This does not count as a Windows x64/MSVC plugin build or runtime integration milestone.

Next active tasks (do not restart earlier work):
1. Export raw .rdata QWORD arrays and RTTI for fs::SensorDriverThread::vftable, fs::Thread::vftable, fs::MSKinectSensor::vftable, and the nested device interface vtable.
2. Resolve LAB_18051d9f0 and LAB_18051da00 member-function pointers and correlate signal emissions/subscriptions at driver-state +0x50 and +0xD0.
3. Prove base fs::Thread stop/join behavior and the ordered shutdown graph before designing plugin teardown.
4. Continue the native bridge only after the FaceShift factory/interface ABI and lifecycle contracts are evidenced; keep implementation in a separate adapter/plugin source tree and preserve original DLL/Release V1.0.
5. Keep overall planning estimate at ~55% until a Windows x64/MSVC plugin build, FaceShift device enumeration, stable RGB/depth delivery, and sustained tracking have evidence.


## 2026-11-29 — libfreenect2 v0.2.0 clock-domain check

Completed: inspected the exact upstream v0.2.0 release source (commit 83f88b4). Both RGB and depth processors assign the same packet.timestamp field to their output Frames, supporting one shared 32-bit timestamp unwrapper for the two callbacks. The v0.2.0 header only documents the tick as roughly/exactly 0.1 ms; do not use the 0.125 ms unit found in newer master documentation. Keep synchronization tolerance in raw ticks until DAT_1805cbb70 and timestamp generation are resolved.

Next: inspect the v0.2.0 packet parser/processor path that populates RgbPacket::timestamp and DepthPacket::timestamp, establish restart/wrap behavior, and compare observed device timestamp deltas against the recovered FaceShift tolerance. This remains source-level analysis; no live capture timing test was performed.


## Ghidra RTTI follow-up — 2026-11-29
1. Use the recovered TypeDescriptor addresses in `.rdata` as anchors: MSKinectSensorPlugin 0x18064bf70, MSKinectSensorDriver 0x18064c258, MSKinectSensor 0x18064c8f0, SensorDriverThread 0x18064df60, Thread 0x18064df90, and their named base types.
2. Find the x64 MSVC Complete Object Locator records that reference those TypeDescriptors; follow Class Hierarchy Descriptor and Base Class Array pointers to establish actual inheritance and subobject offsets.
3. Correlate each resulting COL address with `vftable_meta_ptr` entries; dump QWORD slots for the exact SensorDriverThread and Thread vftables and any relevant plugin/driver/sensor vtables.
4. Resolve the worker vtable's run/entry slot, then inspect the real `fs::Thread` destructor/stop dispatch. Do not implement shutdown until join/wakeup ordering is demonstrated.
5. TypeDescriptor presence alone is not proof of vtable membership or slot semantics. Keep all current lifecycle conclusions qualified; no change to ~55% estimate until native build/load/hardware milestones.


## 2026-11-29 — Listener contract source check (completed)
- Confirmed against libfreenect2 v0.2.0 source that CPU/OpenCL depth processors deliver 512×424 float-mm frames (`Frame::Float`, 4 B/pixel), and TurboJPEG RGB delivers 1920×1080 BGRX frames (4 B/pixel). The adapter's accepted formats and synchronous copy-before-return ownership strategy match those inspected paths.
- This is source verification only; it does not identify the user's runtime packet pipeline or count as a live capture test.
- Next: (a) export raw Ghidra .rdata QWORD arrays and COL/CHD/BCA RTTI for the four ABI-critical vtables; (b) decode worker callback thunks and Thread stop/join behavior; (c) identify the exact libfreenect2 packet pipeline selected in the user's build and validate real callback metadata/timestamp/invalid-depth behavior.
- No code changed, compiled or runtime-tested in this batch. Keep ~55% overall.


## 2026-11-29 — Recheck MSKinect source exports and constructor evidence
- Corrected previous checkpoint: `fs-1_MSKinectSensorPlugin.dll.c` exists on main. It is a 25,498-byte Ghidra type/declaration export with generic MSVC RTTI struct layouts, not raw class vtables or decompiled functions.
- Inspected `coso.pseudo.part-047`: `FUN_18050b770` installs `fs::MSKinectSensor::vftable`, creates a 0x68 nested object, stores it at +0x2A0, and initializes embedded members. `FUN_18050b880` initializes two buffers with default selector 2 => 640×480; selector 3 => 1280×960, selector 1 => 320×240, selector 0 => 80×60. Meaning of selector/pixel format remains unconfirmed.
- Plugin constructor/destructor pseudocode: `FUN_1804fef70` writes plugin vptrs at +0 and +0x10; `FUN_1804ff200` releases shared ownership at +0x80 and destroys QObject subobject at +0x10.
- `coso.pseudo.part-048` `FUN_18051bf60` constructs Thread subobject at +0x28, overwrites vptr with SensorDriverThread vtable, stores args at +0x38/+0x40 and creates callback-related state at +0x48/+0x58. Stop/join semantics not yet proven.
- Next priority: obtain actual .rdata vtable arrays and class-specific RTTI COL/CHD/BCA for MSKinectSensor, SensorDriverThread, Thread, and nested device interface; map constructor/destructor virtual slots to implementations; inspect callback targets `LAB_18051d9f0` and `LAB_18051da00`.
- No code, binary or Release V1.0 changed; no build/runtime test. Overall remains ~55%.


## 2026-11-29 — .rdata inventory refined
- Read full Ghidra dump through the GitHub blob. It exposes vftable addresses, COL-pointer addresses, and slot counts, but **not** the vftable function QWORDs (shown as `pointer[N] | null`) or the actual COL/CHD/BCA fields.
- Added `analysis/VFTABLE_RDATA_INVENTORY.md` containing the focused vtable candidate list and exact export requirements.
- Next Ghidra export must include each candidate vftable's raw QWORD slots, complete COL/CHD/BCA fields and decoded TypeDescriptor references, plus constructor xrefs. Priority: plugin two-vptr pair, MSKinectSensor primary vptr, SensorDriverThread and Thread.
- Keep class assignments provisional: RTTI TypeDescriptors `MSKinectSensor`, `SensorDriverThread`, and `Thread` exist, but their class-specific COL values are omitted from the current text dump. No code/build/runtime milestone; ~55%.


## 2026-11-29 — Worker loop behavior traced
- Read both worker-loop bodies. They wait/pop from the task queue via queue vtable offset +0x10, invoke queued callables via callable vtable offset +0x10, and on timeout dispatch the driver's periodic signal then traverse registered sensors.
- Sensor registry dispatch in `FUN_18051d500`: under registry mutex, test a nested per-sensor byte via `FUN_18051b540`; if nonzero, call the sensor virtual slot at vptr+0x08. The exact target method remains unknown until vtable QWORDs are exported.
- `FUN_18051b540` reads nested+0x6D under nested mutex +0xA0; likely active/ready gating, but field writers still need cross-reference.
- Do not conflate queue/callable virtual slots (+0x10) with SensorDriverThread's own vtable. `fs::Thread::~Thread` remains an unresolved jump thunk; safe join/wakeup not proven.
- Next: identify writers of nested+0x6D, recover the actual target behind `0x18051c820`, and extract the worker vtable QWORD/COL/CHD data. No build/runtime milestone; keep ~55%.


## 2026-11-29 — Adapter audit follow-up
1. Preserve the existing listener/synchronizer as an ABI-independent acquisition layer; do not change its timestamp behavior until libfreenect2 device-restart and callback-quiescence semantics are established.
2. Add an explicit, tested stream-session reset API only after the native plugin lifecycle defines when both callbacks are stopped and no callback can still publish. A raw timestamp decrease alone is not sufficient evidence of a device restart.
3. Implement and test calibrated Kinect v2 registration/remapping before converting to FaceShift's legacy 640x480 planes. Current source-level inputs are 512x424 float-mm depth and 1920x1080 BGRX color; do not independently resize the planes.
4. Continue the ABI gate: export actual QWORD slots and COL/CHD/BCA for MSKinectSensor, SensorDriverThread, Thread, plugin interface and nested device interface; resolve worker callback thunks and base Thread stop/join before writing teardown or virtual dispatch.
5. No code changed, compiled, or runtime-tested in this audit. Keep overall planning estimate at ~55%.


## Ghidra export automation — 2026-11-29
- Run `analysis/ExportMsvcRttiVtables.py` in the original FaceShift Ghidra program and save the complete console output as a repository artifact (for example `analysis/ghidra_vftable_rtti_export.txt`).
- Verify the script runs in the installed Ghidra version; if it errors, preserve the error and adjust only the exporter, not the original binary/project.
- Use the TypeDescriptor names, COL offsets, CHD/BCA inheritance paths and constructor XREFs together to classify tables. Then map raw QWORD targets to functions and prove SensorDriverThread run/stop and MSKinectSensor update/start/stop slots.
- Do not claim the exporter ran or any table was identified until its output is committed and reviewed.


## 2026-11-29 — Worker callback type and lifecycle export
- New evidence: `FUN_18051d3c0` identifies the stored Boost.Bind callback type as a zero-argument `fs::SensorDriver` member-function bind, but does not identify the bound member function. Keep both callback semantics unresolved.
- Added `analysis/ExportWorkerLifecycle.py` to dump disassembly and incoming references for `LAB_18051d9f0`, `LAB_18051da00`, `fs::Thread::~Thread` thunk address `0x18051c820`, worker-loop candidates, dispatch, queue enqueue and lifecycle functions. Run it in Ghidra and commit its output before making lifecycle claims.
- The old top-level anchor saying stream identity is an active task is superseded: depth/color role is already high-confidence (`FUN_18050f3e0` depth, `FUN_18050f2e0` color). Current gate is raw vtable/RTTI, callback target, and Thread stop/join proof.
- Do not implement shutdown or virtual dispatch from inferred destructor order. No code build or runtime integration milestone; retain ~55%.


## 2026-11-29 — Subscription mapping refined
- SensorDriverThread creates connection holders at full object offsets +0x48 and +0x58.
- First connection subscribes to driver-state signal at state +0x50 via `FUN_18051cdb0`; second subscribes to state +0xD0 via `FUN_18051ce20`. Both use a callback closure passed to `FUN_1805194b0` and stored through `FUN_1805158d0`.
- The callback RTTI says the closure is a zero-argument `fs::SensorDriver` member bind. Actual member-function pointers are still in LAB_18051d9f0 / LAB_18051da00 and require disassembly.
- Next: export the thunk bytes/disassembly and find emitters of state +0x50/+0xD0; separately resolve Thread destructor's indirect target and vtable. No lifecycle implementation until stop/join order is proven.


## 2026-11-29 — Driver-state signal inventory
- `FUN_18051c1d0` constructs Boost.Signals2 signals at state offsets +0x50, +0x70, +0x90, +0xB0, +0xD0, +0xF0 (all `void()`) and +0x110 (`void(const std::string&)`).
- SensorDriverThread subscribes to the first (+0x50) and fifth (+0xD0) void signals. Their meanings and callback member functions remain unresolved; locate emitters and inspect thunk bytes.
- Export script now includes the state constructor and both subscription helpers. Still needs execution in Ghidra.


## Immediate worker/thread lifecycle confirmation — 2026-11-29
1. In Ghidra, run `analysis/ExportWorkerLifecycle.py` and preserve the complete output. Specifically verify raw instructions and incoming references at `LAB_18051d9f0`, `LAB_18051da00` and `0x18051c820`.
2. Export the raw `fs::SensorDriverThread::vftable` and `fs::Thread::vftable` QWORD arrays, their COL/CHD/BCA metadata and every resolved slot target. Map the concrete thread run entry and stop/join behavior only from these results.
3. Trace all callers of `FUN_18051bf60` and inspect adjacent code for the explicit Thread start/run call. Its constructor sets up two signal subscriptions but does not visibly start the thread.
4. Find emit/call sites for state signals +0x50 and +0xD0, then correlate them with the two thunk member-function pointers. Signal types are known (`void()`), meanings are not.
5. Do not write shutdown, wakeup, or virtual dispatch code from the current pseudocode alone. No implementation/build/runtime milestone; retain ~55%.


## 2026-11-29 — SensorDriver construction-chain follow-up
- Inspect callers of `FUN_18051c4c0` and adjacent control flow for an explicit start/run operation on the newly allocated worker at SensorDriver +0x10 (state +0x08, worker +0x10 as implied by its construction stores).
- Confirm the 1000 value's meaning by tracing worker context capture and raw parameter flow into the queue wait; for now call it only the configured worker field, not a proven timeout.
- Export the SensorDriverThread and Thread vtables, callback thunk bytes, and Thread destructor target before selecting a worker loop or writing lifecycle code.


- Exporter update: `analysis/ExportWorkerLifecycle.py` now includes `FUN_18051c4c0`, raw instruction bytes, and outgoing instruction references. Run it in Ghidra and commit the actual output; do not treat the code change as evidence that any thunk/vtable has been resolved.


## 2026-11-29 — MSKinectSensorDriver signal-emission follow-up
- FUN_1804fee90 is the shared-pointer factory for fs::MSKinectSensorDriver; derived constructor FUN_180503a10 calls the base SensorDriver constructor, installs the derived vptr and allocates an extra member at +0x18.
- FUN_180506250 (source metadata MSKinectSensorDriver.cpp:0x52) performs Kinect SDK ordinal enumeration, constructs/registers fs::MSKinectSensor, then dispatches state signal +0x50 via implementation holder +0x60.
- Both worker-loop candidates dispatch state signal +0x90 via implementation holder +0xA0. This is not the +0x50 subscription.
- The second worker subscription at +0xD0 (implementation +0xE0) still has no mapped emitter. Resolve its call sites, both callback thunks, and the driver/thread vtables. No lifecycle or native implementation claims; retain ~55%.


## 2026-11-29 — Status-message signal confirmed
- FUN_180506250 calls FUN_180504760 with driver-state +0x120 and a string on both SDK-enumeration failure and no-compatible-device branches.
- State constructor FUN_18051c1d0 maps +0x120 to the implementation of signal<void(const std::string&)> at state +0x110. This is a confirmed user-facing status/error-message signal.
- FUN_1805049e0 is used with void() signal implementations: state +0x50 in the discovery-success path and state +0x90 in periodic worker loops. +0xD0 remains unresolved.


## 2026-11-29 — Derived SDK interface lifecycle candidate
- FUN_180506be0 locks driver-state +0x40, checks the MSKinectSensorDriver-owned pointer-holder at full-object +0x18, invokes the stored interface's virtual slot +0x10, then clears it. Likely interface release/cleanup, but the exact SDK interface/method is not decoded.
- The worker exporter now includes FUN_1804fee90, FUN_180503a10, FUN_180506250, FUN_180506be0, FUN_180504d60, FUN_1805049e0 and FUN_180504760. Commit 76be620; still unexecuted in Ghidra.


## 2026-11-29 — Re-audit of current C export

- `fs-1_MSKinectSensorPlugin.dll.c` was fetched from main and inspected in full. It is a type/declaration export (25,498 bytes), not a function decompilation or raw vtable/RTTI-instance export.
- Do not spend another pass trying to infer slots from this file. Its RTTI declarations only describe structure layouts.
- Immediate evidence gate remains: execute `analysis/ExportMsvcRttiVtables.py` and `analysis/ExportWorkerLifecycle.py` in the original Ghidra project and commit the complete outputs. The first must show QWORD slot targets and COL/CHD/BCA values; the second must show thunk/destructor disassembly and XREFs.
- After output arrives, first resolve `LAB_18051d9f0`, `LAB_18051da00`, `0x18051c820`, the worker vtable/run entry and Thread stop/join path. Do not begin teardown or virtual dispatch implementation before this evidence gate is closed.
- No plugin code/build/runtime milestone; retain ~55%.


## 2026-11-29 — New producer transform requirement

1. Preserve the newly confirmed `FUN_180510d40` transforms in the adapter design: horizontal mirror of each depth/color row; depth `uint16 >> 3` to float; color source four-byte to destination three-byte permutation `dst[2]=src[0]`, `dst[1]=src[1]`, `dst[0]=src[2]`, dropping source byte 3.
2. Before coding the plane converter, inspect the legacy SDK frame format/metadata in the nested device interface and confirm source color byte semantics, row stride, depth invalid-value encoding, and depth units. The pseudocode proves the memory operations, not those semantic labels.
3. Implement calibrated depth-to-color registration/remapping from libfreenect2's native 512x424 float-mm depth and 1920x1080 BGRX color to the configured FaceShift plane only after the intended calibration path and output geometry are established. Do not substitute independent nearest-neighbor resizing.
4. Add focused converter tests using synthetic asymmetric images so horizontal mirroring, channel permutation, row order, and depth shift are unambiguous.
5. Keep the ABI/lifecycle gate active in parallel: execute the two committed Ghidra exporters and commit their output before implementing native FaceShift virtual dispatch or teardown. Overall estimate remains ~55%.


## 2026-11-29 — SensorDriverThread constructor/destructor findings

- `FUN_18051c4c0`: SensorDriver constructor allocates state (0x130 bytes) and worker (0x68 bytes).
- `FUN_18051bf60`: Thread base at worker +0x28; derived `fs::SensorDriverThread::vftable` written there; owner pointer +0x38; argument +0x40. Two Boost.Signals2 callback closures are connected into worker members +0x48 and +0x58 using `FUN_18051cdb0` and `FUN_18051ce20`.
- `FUN_18051c600`: releases callback/shared-pointer members then calls Thread destructor at worker +0x28. `FUN_18051c7b0` destroys worker before state.
- `FUN_18051d7e0` and `FUN_18051d990` are two similar but distinct worker-loop bodies; they process queue callables and periodically invoke sensor registry dispatch. Their mapping to SensorDriverThread virtual slots is not proven.
- Immediate next step requires Ghidra Listing evidence: raw QWORD vtables associated with SensorDriverThread and Thread TypeDescriptors, Thread start/stop/join target addresses, constructor/start xrefs, and all writes to nested stop byte +0x21. Execute both existing exporters and provide full output. Do not implement lifecycle based on the callback labels `LAB_18051d9f0` / `LAB_18051da00`; those are Boost closure callables, not yet proven run() entries.

## 2026-11-29 — Script runtime fix: required user-side execution

1. Pull the latest main versions of analysis/ExportMsvcRttiVtables.py and analysis/ExportWorkerLifecycle.py; both now declare #@runtime PyGhidra.
2. Close the current Ghidra instance.
3. On Windows, launch the same Ghidra installation/project using <GhidraInstallDir>\support\pyghidraRun.bat (not the ordinary ghidraRun.bat).
4. Open the original FaceShift program in CodeBrowser, open Script Manager, refresh the script directories, and run both exporters.
5. Send the complete Script Manager/console output, especially all vtable candidates and the disassembly/xrefs around 0x18051c820.
6. If pyghidraRun.bat is missing or fails, report the exact Ghidra version and the full launcher error. Do not install the Jython extension yet; use it only if the installed Ghidra version cannot support PyGhidra and we explicitly choose that fallback.

## Ghidra exporter execution — Java path (2026-11-29)

The former Python/PyGhidra exporters have been replaced by Java GhidraScript files:
- `analysis/ExportMsvcRttiVtables.java`
- `analysis/ExportWorkerLifecycle.java`

Steps:
1. Pull/download both `.java` files into the Ghidra user script directory (or add the repository's `analysis` directory to Script Manager script paths).
2. Open the original FaceShift program in CodeBrowser.
3. Open Script Manager and refresh script directories. The scripts should appear under the FaceShift category.
4. Run `ExportMsvcRttiVtables.java`, then `ExportWorkerLifecycle.java`.
5. Save and send the complete console output. The scripts are not yet validated against the user's installed Ghidra version; if Java compilation fails, send the full compiler error.
6. Do not interpret candidate addresses as confirmed classes or implement thread teardown until raw vtable/RTTI and destructor evidence is reviewed.

The Java port removes the Python/Jython/PyGhidra runtime dependency. It does not require installing Python.


## New evidence from successful Java Ghidra export — 2026-11-29

1. The confirmed `fs::SensorDriverThread` vftable is `0x1805cd3d8`, with `fs::Thread` in its RTTI base hierarchy. Slot +0x00 is deleting destructor `FUN_18051c960`; slots +0x08/+0x10 point to `FUN_18051d7d0` and `FUN_18051d990`. Inspect `0x18051d7d0` before assigning virtual semantics.
2. The separate `0x1805cd3f8` table is `fs::SensorDriver`, not SensorDriverThread; its three entries are purecall placeholders.
3. Callback thunks `LAB_18051d9f0` and `LAB_18051da00` copy state values +0x4c and conditionally +0x48 into worker +0x40. Trace signal emissions and confirm how +0x40 is passed into the timed queue wait.
4. Resolve imported target behind IAT `0x1805c9608` / external ordinal 0x0e used by `FUN_18051c820` and `FUN_18051c960`. Until resolved, stop/wakeup/join behavior remains unknown.
5. Rerun the expanded `analysis/ExportWorkerLifecycle.java` (commit includes +0x18051d7d0 entry and a 100-instruction dump of `FUN_18051d7e0`); upload/commit the new output. Raw prior outputs are archived in `analysis/`.
6. Export the actual `fs::Thread` base-subobject vftable and constructor writes to worker +0x28. Do not infer the base table from the derived SensorDriverThread table.
7. Keep project estimate ~55%; successful static exports are reverse-engineering evidence, not native implementation or runtime integration.


## 2026-11-29 — After focused teardown V2

1. Export the complete function containing `0x18051c840`; current teardown export starts at `0x18051c820` and only incidentally shows the first part of the adjacent function.
2. Decode the PE import table entry for IAT `0x1805c9608` / Ghidra `EXTERNAL:0000000e`: identify importing DLL and exact symbol or ordinal.
3. Export the `fs::Thread` base-subobject vftable/RTTI and constructor writes to worker +0x28.
4. Locate the actual OS/CRT thread creation and start path, plus all writers to the stop-like byte at captured context +0x21.
5. Do not implement thread teardown until stop/wakeup/join behavior and object lifetime ordering are proven. Current export establishes destructor order only, not synchronization.
6. Overall estimate remains ~55%; no native bridge build/load/hardware milestone.


## 2026-11-29 — After Thread base/import V3

1. Resolve the external import library and full metadata for IAT `0x1805c9600` (`Thread`) and `0x1805c9608` (`~Thread`). The V3 export proves they are external imports but not which DLL supplies them.
2. Inspect the provider DLL/exported implementation or its symbols for the Thread constructor, destructor, and start/stop/wait operations.
3. Determine whether the imported base constructor starts the OS thread internally; the derived `FUN_18051bf60` body contains no explicit start call.
4. Keep the shutdown implementation blocked until the base destructor's synchronization guarantees and worker lifetime are established.


## 2026-11-29 — After Thread import owner V5

1. V5 resolves both imports to `FS-1_COMMON.DLL`, namespace `fs::Thread`: constructor `??0Thread@fs@@QEAA@XZ` at `EXTERNAL:0000000d`; destructor `??1Thread@fs@@UEAA@XZ` at `EXTERNAL:0000000e`.
2. Locate the exact matching `FS-1_COMMON.DLL` from the same FaceShift build/version. Do not substitute a different release unless version/ABI compatibility is checked.
3. Import that DLL into Ghidra and locate the two decorated symbols. Export their full disassembly/decompilation, the `fs::Thread` base vftable/RTTI, and references to OS thread creation, stop flags, condition variables/events, waits, joins, or equivalent synchronization.
4. If Ghidra cannot resolve decorated names, export the provider DLL's imports, exports, RTTI/vtables, and strings around thread-related code.
5. Compare the provider's implementation with `FUN_18051bf60`, `FUN_18051c600`, and the worker loop `FUN_18051d7e0` to establish when the thread starts and how destruction synchronizes.
6. Do not implement stop/wakeup/join or free worker state based on the destructor name alone. No native adapter/build/load/hardware milestone; overall estimate remains ~55%.
