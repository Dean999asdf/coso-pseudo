> **CURRENT SESSION ANCHOR (~55%):** Continue the native Kinect v2 → libfreenect2 → FaceShift plugin path. OpenNI2 and Unity are excluded. Older OpenNI2 tasks below are historical and must not be executed. Experimental adapter primitives and portable tests exist, and the listener compiles against upstream libfreenect2 v0.2.0 headers; the production acquisition worker, linked SDK validation, FaceShift plugin build, and runtime integration remain incomplete. Active tasks: acquisition-worker lifecycle and depth/color stream identification.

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


## 2026-11-29 — Camera remap map-consumer follow-up

1. In Ghidra, find all XREFs/callers of `FUN_18051b5b0` and the consumers of camera-record offsets +0x1a0, +0x1c0, and +0x1e0. Identify which of the three parameter/map families corresponds to each stream; do not infer RGB/depth/IR from ordering.
2. Trace the packed map produced by `FUN_180526b40`: identify the downstream sampler and verify whether the 16-bit integer coordinates plus four byte weights are consumed as a 2x2 interpolation map. Do not assume OpenCV `convertMaps` compatibility until the consumer is confirmed.
3. Cross-reference the deferred MS Kinect setup path (`FUN_18050fb20` / `FUN_18050f1f0`) with the map records to prove whether these maps are actually used by the MS Kinect sensor's RGB-D producer.
4. Resolve the nested device vtable +0x60 implementation and compare its coordinate direction/calibration with libfreenect2 Registration. Preserve pixel-center offsets and camera intrinsics when targeting the legacy 640x480 output.
5. Continue the primary ABI gate in parallel: obtain raw .rdata QWORD arrays and RTTI for `fs::SensorPlugin`, `fs::SensorPluginInterface`, `fs::MSKinectSensorPlugin`, and `fs::MSKinectSensor`. The pseudocode chunks contain vtable references but not the required pointer arrays.
6. Keep the existing ~55% planning estimate. This map analysis is reverse-engineering progress only; no ABI proof, plugin build, FaceShift load, or hardware validation milestone has changed.


## 2026-11-29 — SDK v0.2.0 contract verification follow-up

1. Build the existing `Libfreenect2FrameListener.hpp` unchanged against the user's exact installed libfreenect2 v0.2.0 headers and libraries; record compiler, backend, and build flags.
2. Confirm which RGB processor/backend the target build selects. The tagged CPU depth and TurboJPEG color paths are tightly packed, but VAAPI/Tegra/other paths still need independent output-pitch verification because the public Frame API has no stride field.
3. Add a small runtime capture diagnostic that logs callback type, format, dimensions, bytes_per_pixel, timestamp, sequence, status, and first/last row samples without retaining Frame ownership. Verify depth invalid values and BGRX/RGBX on the actual Kinect.
4. Keep one shared `TimestampUnwrapper32` for both stream listeners; derive and test synchronization tolerance only after observing paired v0.2.0 timestamp deltas. One tick is documented as approximately 0.1 ms; do not equate legacy Win32 wait timeouts with the pair tolerance.
5. Continue the ABI and remap blockers: raw FaceShift plugin/interface vtable arrays; consumer and stream identity of the three packed camera remap maps; nested device vtable +0x60 implementation.
6. Do not claim a native FaceShift plugin build or raise the ~55% estimate until ABI proof, compilation, FaceShift enumeration, both stable streams, and sustained tracking are demonstrated.


## 2026-11-29 — Integrate and validate the new RGB-D conversion stage

1. Compile `adapter/tests/FaceShiftPlaneConverterTests.cpp` against the actual repository `FramePairSynchronizer.hpp` in the same target compiler configuration used for the adapter; keep the current sanitizer smoke test recorded as a limited host check only.
2. Add an integration helper that consumes a `FramePair` and invokes the depth/color converters, but do not assume equal dimensions or perform geometric resampling there.
3. Validate RGB channel order against a known-good original FaceShift Kinect frame or the downstream RGBDFrame consumer before treating RGB24 as final.
4. Add tests for infinities, negative zero, padded rows, overflow boundaries, and mismatched depth/color dimensions. Keep depth invalids normalized to zero; never pass NaN/Inf downstream.
5. After calibration/registration is resolved, add a separate geometry stage to produce FaceShift's required 640x480 outputs and matching camera map. Do not mix geometric resampling into the byte/format conversion helper.
6. Keep ABI work separate: raw plugin/interface vtables and the concrete RGBDFrame construction/accessor ABI are still required before any FaceShift-facing producer can be written.


## 2026-11-29 — Next ABI investigation after recovering plugin subobject offsets

1. Use Ghidra on the original PE to export raw QWORD contents for both address points of fs::MSKinectSensorPlugin::vftable, fs::SensorPlugin::vftable, and fs::SensorPluginInterface::vftable, including the 0x10 secondary subobject view. Include RTTI complete-object-locator records and all adjacent entries.
2. Use the now-confirmed qt_metacast pointer adjustment: concrete QObject view at offset 0; SensorPlugin / IID view at offset +0x10. Implement Qt interface declaration and cast behavior only after matching the raw metadata and Qt version.
3. Recover the unresolved 3-character metadata string at DAT_1805c9c2c; do not infer whether it is a plugin version or API revision.
4. Enumerate all virtual slots from the raw arrays and match each function pointer to the decompiled implementation / QObject metaobject methods. Pay special attention to methods called by Faceshift's plugin loader.
5. Run the new portable tests using cmake -S adapter -B build/adapter, cmake --build build/adapter --config Release, and ctest --test-dir build/adapter -C Release --output-on-failure. Then configure with -DLIBFREENECT2_INCLUDE_DIR=<installed include path> to compile the listener test against the real v0.2.0 headers.
6. Keep the converter pair stage separate from geometric registration; depth 512x424 and color 1920x1080 are intentionally retained until the calibrated 640x480 mapping and its exact consumer are identified.
7. Keep the overall estimate at ~55% until ABI proof and a real target build/load milestone.


## 2026-11-29 — Follow-up after pair-test fixture correction

1. Run the repository's CMake/CTest harness in a clean checkout and capture the actual compiler output; the local smoke test was performed with adapter-compatible local header copies, not the complete remote branch checkout.
2. Confirm all source files fetched from the research branch match the local tested copies before using the smoke-test result as a branch validation milestone.
3. Add the remaining optional listener test build using the user's exact libfreenect2 v0.2.0 include directory; this is still required before trusting Frame format and memory assumptions on their machine.
4. Keep the corrected color row fixture: for width=1, BGRX row bytes=4 and stride=8, the second row begins at byte offset 8, requiring four padding bytes after row 0.


## 2026-11-29 — CMake/CTest validation status

1. The CMake harness now undefines NDEBUG on all test targets so assert-based tests remain active in Release builds; do not remove this setting.
2. Local mirror validation with GCC 14.2.0 / CMake 3.31.6 passed 3/3 portable tests in Release mode. This is a useful smoke test but not yet a clean checkout verification of the exact remote branch files.
3. Next perform a clean branch checkout/build and confirm the remote files match the local mirror, then run the optional listener target with the actual libfreenect2 v0.2.0 headers.


## 2026-11-29 — Validate the recovered legacy image orientation

1. Treat horizontal mirroring as a recovered behavior of FUN_180510d40: both depth and color are mirrored in X; do not vertically flip unless another code path proves it.
2. Keep libfreenect2 DepthF32 values in millimetres. Do not apply the legacy uint16 >> 3 operation to the float plane.
3. Verify the Kinect v2 BGRX/RGBX source format and the expected FaceShift RGB channel order with a known capture or downstream consumer. The current BGRX->RGB and RGBX->RGB normalization is explicit, but actual backend output must be checked.
4. Compare a known asymmetric test image and depth target (different left/right markers) through the adapter to confirm that both streams are mirrored identically.
5. Only after orientation and calibration are validated, implement the separate geometric registration/remap stage to produce the required legacy output dimensions.
6. The local 3/3 CTest result is still based on local mirror copies; perform a clean checkout build before treating the exact GitHub branch as validated.


## 2026-11-29 — SDK listener target configuration

1. Use LIBFREENECT2_INCLUDE_DIR alone first to compile the listener object against the exact v0.2.0 headers without requiring link symbols.
2. For runtime listener tests, also set LIBFREENECT2_LIBRARY to the matching v0.2.0 library file; do not mix headers and binaries from different builds.
3. Verify the backend used by that library (CPU/TurboJPEG vs VAAPI/Tegra) before relying on the tight-row assumption. The public Frame struct has no stride field.


## 2026-11-29 — Source artifact availability

1. Continue using the available split coso.pseudo.part-NNN exports for decompilation evidence.
2. If the standalone fs-1_MSKinectSensorPlugin.dll.c or original PE is needed for raw .rdata/vtable extraction, locate or add that artifact in a safe research-only location/branch; preserve Release V1.0 and all originals unchanged.
3. Do not infer raw vtable entries from the pseudocode-only export.


## 2026-11-29 — RGBDFrame metadata and calibration follow-up

1. Reverse-engineer fs::CameraParameters<float> field semantics from its constructors, accessors, and call sites. The two source blocks are at sensor-state offsets +0x08 and +0x90; do not assume which is depth or color until corroborated.
2. Trace the RGBDFrame vtable setters/accessors to establish the exact meaning/order of metadata, timestamp, camera-parameter payloads, depth image and color image.
3. Determine how Faceshift expects Kinect v2 calibration to be represented. libfreenect2 calibration data must be translated into the proven CameraParameters layout; do not invent a struct from the 0x88-byte size alone.
4. Keep the current adapter's FaceShiftRgbdPlanes explicitly classified as an intermediate transport object, not a complete FaceShift RGBDFrame.
5. Registration/remap remains a separate stage unless another call path proves otherwise. The original publication function copies depth and color at their respective dimensions and attaches separate camera-parameter objects.
6. Once calibration field mapping is proven, add a dedicated calibration conversion type and unit tests before implementing any geometric registration.


### Camera parameter raw-layout note

- The concrete CameraParameters<float> copy path carries 23 consecutive 32-bit values at offsets +0x08 through +0x60; an ICameraParameters interface subobject begins at +0x68.
- This is not yet a semantic schema. Continue tracing getters and call sites to identify each field and its units; do not map libfreenect2 calibration into a guessed array order.


## 2026-11-29 — Camera parameter scaling clues

1. Use FUN_1805266c0 as the starting point for semantic mapping: +0x08/+0x0C behave like integer image extents; +0x10/+0x20 behave like scale-dependent focal terms; +0x18/+0x24 behave like pixel-center coordinates with a half-pixel correction. These are hypotheses pending corroboration.
2. Find call sites/getters for each CameraParameters field and compare actual constants/data against Kinect v2 calibration to establish names and units.
3. Keep the 23-word FUN_18050b000 copy shape distinct from the 32-word FUN_18050b320 shape; establish which object is attached to RGBDFrame and which is an internal camera record.
4. Trace the 0x210-byte per-camera record fully. The +0x08 and +0x90 getter sources and +0x118 local-copy source should be reconciled before building the C++ struct.


## 2026-11-29 — Projection model recovered

1. Implement a documented mathematical model of FUN_180525dd0 in a standalone test/reference helper only after extracting all exact formulas and edge-case behavior (especially zero/near-zero homogeneous denominator and DAT_1805cbb40).
2. Correlate +0x08/+0x0C against image dimensions and +0x10/+0x20/+0x18/+0x24 against real camera intrinsics; retain +0x14/+0x1C as general cross-axis coefficients.
3. Identify the three auxiliary values at +0x28/+0x2C/+0x30 by finding other CameraParameters methods/call sites; do not call them distortion terms yet.
4. Decode the 3x4 transform's coordinate convention, units and source/destination frame from callers before converting libfreenect2 extrinsics.
5. Keep the 23-scalar projection/transform object separate from the 32-scalar CameraParameters copy shape until their enclosing object layouts are reconciled.


## 2026-11-29 — Lens distortion model and remap grid

1. Recover DAT_1805ce510 and confirm the tangential cross-term multiplier rather than assuming it is 2.
2. Identify the exact source of all eight distortion coefficients at +0x68..+0x84 and confirm the rational Brown-Conrady field ordering against the SDK calibration format.
3. Trace who calls FUN_180526df0, what image stream its remap grid targets, and how the generated map is consumed (CPU image remap, GPU texture map, or another stage).
4. Reconcile the 23-scalar projection/transform block with the 32-scalar full intrinsic+distortion copy. Keep +0x28..+0x30 marked unknown.
5. Determine the per-stream camera coordinate conventions and extrinsics before converting libfreenect2 calibration into these records.


## 2026-11-29 — Bilinear remap semantics

1. Trace all call sites of FUN_180526a80 and identify whether each generated map targets color, depth, or both.
2. Recover DAT_1805ce9c0 and verify the weight scale/quantization rule; retain the observed sum target of 128.
3. Determine whether libfreenect2 already provides rectified streams or whether the adapter must generate equivalent maps from its calibration model.
4. Add a standalone remap-map representation only after the stream association and coordinate direction are proven; unit-test border clamping, fractional weights, and exact 8-byte layout.


## 2026-11-29 — Follow-up after locating all three remap call sites

1. Trace the producer and consumer of the 0x210-byte records processed by FUN_18051b5b0; identify what each parameter block at +0x08, +0x90, and +0x118 represents.
2. Trace the consumers of remap outputs at +0x1A0, +0x1C0, and +0x1E0. Determine table allocation size, element count, lifetime, and whether the maps are applied to CPU images, GPU textures, or another representation.
3. Identify the three synchronized state holders at param_1+0x90, +0xD0, and +0x110. FUN_180521bb0 returns their stored 32-bit values, which are forwarded to FUN_180526df0 as its third argument.
4. Determine the meaning of the three independent enable bits in FUN_18051b5b0's param_2 before assigning stream names (color/depth/IR).
5. Keep all three stream labels and coordinate directions unresolved until producer/consumer evidence is found. Do not change adapter remap code yet.


## 2026-11-29 — Remap table storage model confirmed

1. Find readers of the three vector data pointers at record offsets +0x1A8, +0x1C8, and +0x1E8, and determine the sampling operation that consumes the 8-byte entries.
2. Trace where the three CameraParameters objects (+0x08, +0x90, +0x118) are populated and correlate their dimensions/calibration with libfreenect2 color, depth, and IR streams.
3. Recover FUN_180526fb0 allocation/container semantics and verify exact width×height overflow behavior and ownership.
4. Identify the third argument forwarded by FUN_180526a80 to FUN_180526df0; do not assume it is a stream selector until its use is traced.
5. Preserve the current 55% estimate until a concrete ABI-compatible frame path and executable plugin build are achieved.


## 2026-11-29 — Consumer references not present in available pseudo parts

1. Continue searching indirect/virtual call paths that receive the 0x210 camera record or its remap-vector members; direct textual references to +0x1A8/+0x1C8/+0x1E8 are absent outside destruction.
2. If no consumer appears, identify missing pseudo sections or obtain the corresponding disassembly for downstream image processing; do not infer application from the writer alone.
3. Check whether the three maps are copied/moved through FUN_18050bb50 or passed to image-processing code through opaque pointers/iterators rather than fixed record offsets.


## 2026-11-29 — Calibration mode branching documented

1. Trace the boolean state holders at param_1+0x150, +0x170, and +0x190 to learn what triggers distortion-preserving versus zero-distortion calibration copies.
2. Trace the scalar values returned from param_1+0x90, +0xD0, and +0x110 and forwarded to FUN_180526df0.
3. Find the indirect invocation path for FUN_18051b5b0 and any omitted pseudo/disassembly for the downstream remap consumers.
4. Do not assign semantic stream names to paths 1/2/3 until corroborated by sensor stream registration or frame processing code.


5. Trace the origins/setters/defaults for the three float scale settings at `+0x90/+0xD0/+0x110` and boolean settings at `+0x150/+0x170/+0x190`; recover UI names and allowed ranges if present.
6. Map those three per-input pairs to actual RGB/depth/IR streams using sensor registration and frame acquisition code; do not infer stream identity from offsets alone.
7. Continue searching for consumers of the three remap buffers (`+0x1A8/+0x1C8/+0x1E8`) and any indirect invocation of `FUN_18051b5b0`.


## 2026-11-29 — Immediate next actions after branch reconciliation

1. Clean-checkout `research/remap-grid-followup-2026-11-29` and verify the two updated synchronizer files match commits `6ef2506c4254a630a75bbf81b8fddb3b3557318b` and `e50f96252dcb11fefebecddb7dcb84b922787788`.
2. Run the branch's portable CMake/CTest suite with assertions enabled; record exact compiler/version and actual test output. The new equality regression is not yet executed.
3. Compare `work/2026-11-29-remap-sync` and `research/remap-grid-followup-2026-11-29` adapter trees. Preserve the converter and timestamp-unwrapper work; reconcile changes deliberately rather than overwriting one branch with the other.
4. After tests, inspect converter edge cases (positive/negative infinity, negative zero, overflow boundaries, padded rows) and add only evidence-backed tests.
5. Continue Ghidra ABI blockers independently: raw `.rdata` vtable arrays/RTTI for FaceShift plugin interfaces and MSKinectSensor, plus the nested device vtable target at +0x60.
6. Keep the calibrated remap consumer and libfreenect2 v0.2.0 listener/runtime checks open. No geometric resize to 640x480 until registration and camera-parameter mapping are proven.
7. Keep overall planning estimate at ~55%; no plugin build, FaceShift load, sensor enumeration, or sustained tracking milestone has been demonstrated.


## 2026-11-29 — After first passing clean CI

1. Add focused converter edge tests for +Inf, -Inf, negative zero, and mismatched depth/color dimensions; preserve current behavior (invalid depth becomes +0.0f and differing dimensions remain accepted by the transport stage).
2. Re-run the clean CMake/CTest workflow after each small test/code change; require all portable tests to pass.
3. Compile `Libfreenect2FrameListener.hpp` against the user's exact libfreenect2 v0.2.0 headers, then with the matching library. This has not yet been done in CI.
4. Inspect the actual SDK/backend row-pitch behavior before assuming tight rows; Frame v0.2.0 exposes no stride member in the current listener adapter.
5. Continue independent FaceShift ABI work: raw `.rdata` vtable arrays/RTTI for plugin interfaces and MSKinectSensor, plus nested device vtable +0x60 target.
6. Keep the two divergent branches unmerged until their file-level changes have been reconciled deliberately.
7. Overall estimate remains ~55%; passing portable CI validates only the intermediate RGB-D staging code, not a native plugin or FaceShift integration.


## 2026-11-29 — Next work after expanded converter CI

1. Validate the listener against the exact installed libfreenect2 v0.2.0 SDK (include-only compile, then matching-library runtime test); record backend and row-pitch assumptions.
2. Add listener-specific checks for unsupported Frame types/formats, nonzero status, null data, and shared timestamp clock rollover using the exact SDK definitions.
3. Investigate the clock-domain assumption: both listener callbacks share one TimestampUnwrapper32, so verify v0.2.0 color/depth timestamps are from the same monotonic 32-bit clock and quantify inter-stream arrival reordering.
4. Obtain the original plugin/interface and MSKinectSensor raw vtable arrays plus RTTI from Ghidra; current pseudocode export does not contain those pointer arrays.
5. Keep remap-map stream identity/consumer and CameraParameters semantic layout unresolved until disassembly/call-site evidence identifies them.
6. Do not claim native plugin implementation, FaceShift enumeration, or tracking until an ABI-compatible Windows build and runtime test exist. Overall planning estimate stays ~55%.


## 2026-11-29 — SDK source audit follow-up

1. Compile `Libfreenect2FrameListener.hpp` and `Libfreenect2FrameListenerTests.cpp` against the exact local v0.2.0 SDK. Upstream header audit confirms ownership semantics and no explicit stride member, but this is not a substitute for the user's installed headers/library.
2. Log actual callback `type/format/width/height/bytes_per_pixel/status/timestamp/sequence` for the CPU/TurboJPEG backend and any selected alternate backend; compare row samples and pitch assumptions.
3. Validate whether the Color and Depth timestamps share one hardware clock domain and measure real inter-stream deltas before selecting the synchronizer threshold.
4. Do not substitute libfreenect2's built-in Registration output for FaceShift's calibrated remap without proving matching coordinate direction, intrinsics, and consumer semantics.
5. Continue raw vtable/RTTI extraction and the unresolved FaceShift frame ABI; no plugin build/load milestone changes.


## Current continuation override — 2026-11-29 (native libfreenect2 path)
- Active architecture remains **native FaceShift plugin + libfreenect2**. OpenNI2 tasks in this file are historical only and must not be resumed.
- Experimental adapter components now exist for timestamp unwrapping, RGB-D frame pairing, pixel-plane conversion, and a thin libfreenect2 `FrameListener`. Portable tests do not constitute a FaceShift-loadable plugin or device integration.
- New regression `timestamp_unwrapper32_tests` covers wraparound plus delayed cross-stream callback ordering; latest CI run for commit `80b529277dbf3c768eabad5975e55b8a9e6c2e2b` must be checked before marking it green.
- Next: compile `Libfreenect2FrameListener.hpp` and its test against the exact installed libfreenect2 v0.2.0 headers (include-only compile first; then link only against the matching installed library). Do not infer success from the portable test job.
- Then measure real color/depth timestamp deltas and callback ordering on the user's working Kinect setup, verify actual frame storage layout, and select the synchronization threshold from measurements.
- In parallel, resume Ghidra Listing/Data inspection of the complete `fs::MSKinectSensor::vftable` pointer array and target addresses. The split pseudocode parts contain constructor references but are not a substitute for the actual vtable data.


## CI status correction — 2026-11-29
- Portable CI run `46266414816` passed **4/4** tests, including the new timestamp wrap/out-of-order regression.
- A separate compile-only job was added to build `Libfreenect2FrameListenerTests.cpp` against the upstream `OpenKinect/libfreenect2` `v0.2.0` public listener header. Run `46266516772` is pending at the time of this note; inspect it before treating the listener compile as validated.


## libfreenect2 header compile result — 2026-11-29
- CI run `46266584011` passed both jobs. The listener source/test now compiles against the exact upstream v0.2.0 `frame_listener.hpp` API (compile-only; no SDK link or runtime execution).
- Next integration gate: on the target Windows environment, compile and link against the installed matching libfreenect2 SDK/library, then execute listener tests. After that, instrument real color/depth callbacks to establish clock-domain equivalence, timestamp deltas, actual dimensions/formats, and memory layout.


## Reverse-engineering checkpoint — MSKinectSensorDriver layout (2026-11-29)
- New constructor/destructor evidence maps the base driver layout: vptr `+0x00`, configuration/state pointer `+0x08`, `SensorDriverThread*` `+0x10`; derived MSKinect driver adds an 8-byte member at `+0x18`.
- Worker object size is `0x68`; embedded Thread subobject at worker `+0x28`, driver/context at `+0x38`, 32-bit mode at `+0x40`, callback/queue and synchronization state from `+0x48) onward.
- This is not yet the target sensor vtable or its virtual slot map. Next inspect raw .rdata pointer arrays/RTTI and trace the worker's start/stop/join call sites and derived cleanup for the `+0x18` member. Keep ABI implementation deferred until these are grounded.


## 2026-11-29 — Worker signal subscriptions and teardown

1. Trace all writers/invokers of the SensorDriver config signals at +0x50 and +0xD0; worker +0x48 and +0x58 hold connection-like objects subscribed to those two signals. Recover the emitting call sites before assigning event names.
2. Inspect the full fs::Thread implementation and its vtable in Ghidra. The pseudocode only exposes an unresolved destructor thunk; do not assume it joins or stops the worker.
3. Trace FUN_18051c600's two connection releases and determine whether the worker's embedded thread is guaranteed stopped before the base driver destroys config at +0x08.
4. Continue searching for the actual fs::MSKinectSensorDriver::vftable and fs::MSKinectSensor::vftable pointer arrays/RTTI. The current repository snapshot contains pseudocode exports but no raw .rdata dump.
5. Trace the +0x18 derived driver allocation and its consumers; it is a separate 8-byte state/handle slot and must not be modeled until call sites identify it.
6. Keep native libfreenect2 as the only acquisition backend. Do not resume OpenNI2. No plugin build/load milestone has been crossed; global estimate remains approximately 55%.


## 2026-11-29 — Legacy MS Kinect device discovery path

1. Recover the import names behind Ordinal_5 and Ordinal_6 (or inspect their import-library/DLL binding) to identify the legacy SDK enumeration API and its device-holder ownership contract.
2. Obtain the raw device interface vtable/RTTI and identify the methods at byte offsets +0xD0 and +0x10. Current evidence only supports a boolean-like gate followed by a second call.
3. Trace FUN_18050f680 and FUN_18051b490 to recover how the discovered device wrapper enters the FaceShift sensor registry at config +0x30, including sensor identity, lifecycle callbacks, and the path that publishes frames.
4. Compare the registry insertion/notification sequence with the native plugin's intended libfreenect2 sensor wrapper. Reproduce the FaceShift-facing contract, not the old MS Kinect SDK enumeration calls.
5. Keep the global estimate at ~55%; this is legacy-driver reverse-engineering evidence, not a working libfreenect2 plugin or a tested sensor.


## 2026-11-29 — MSKinectSensor wrapper and stream lifecycle

1. Trace the FaceShift frame/publishing tail of FUN_180510d40 and FUN_18051a3a0 into the actual RGBDFrame consumer, including exact frame dimensions, planes, timestamps, ownership and virtual calls.
2. Recover the interface behind legacy device vtable offsets +0x18, +0x20, +0x30 and +0x38 plus Ordinal_5/Ordinal_6. These calls document old SDK behavior only; do not copy them into the libfreenect2 backend.
3. Identify how the callback/worker created in FUN_18050f000 reaches FUN_180510d40 and whether it is the same SensorDriverThread instance or a separate per-sensor worker.
4. Treat 640x480 as the observed default legacy mode, not a universal FaceShift requirement. Resolve which configuration paths select 80x60, 320x240, 640x480 or 1280x960 before adapting resolutions.
5. Compare the legacy two-plane conversion with adapter FaceShiftPlaneConverter, but preserve the adapter's Kinect v2 native dimensions and do not add resize/registration until the FaceShift consumer and camera parameters prove the required geometry.


## 2026-11-29 — FaceShift sensor consumer / image queue

1. Recover the raw vtable for the object passed as param_2 to FUN_18051a3a0. Current virtual offsets observed include +0xC8, +0xA8, +0xE0, +0xD8, +0x68, +0x28, +0x48, +0x08 and +0xF0; map each through Ghidra's vtable data/RTTI before naming it.
2. Trace the shared object passed to the image queue's virtual +0x08 method after FUN_180519c60; establish whether this is fs::RGBDFrame or a wrapper and recover exact layout, plane ownership, dimensions and timestamp fields.
3. Inspect FUN_18051b190 and FUN_180522f80 to understand queue batching and per-sensor stream bookkeeping.
4. Follow FUN_180514de0, FUN_180515030 and FUN_180515280 to map each stream-specific data path and camera-parameter transform.
5. Build the native libfreenect2 sensor wrapper against this FaceShift consumer contract only after the vtable and frame object are grounded. The current listener/pair/plane adapter is staging code, not the final ABI.


## 2026-11-29 — Queue batching and higher-level frame matching

1. Trace FUN_18051b000 and the callable created by FUN_18051b190 to establish the scheduler/executor and callback thread semantics.
2. Complete FUN_180522f80 analysis: identify the owner structure, configured timestamp tolerance at +0xC4, stream flags at sensor vtable offsets +0x48/+0x08/+0xF0, and all candidate-queue mutations.
3. Keep two synchronization layers distinct: libfreenect2 color/depth pairing inside one Kinect v2 device, then FaceShift's higher-level sensor/frame grouping layer represented by FUN_180522f80.
4. Recover the exact shared frame type passed to the image queue and the sensor vtable before attempting to implement either FaceShift queue layer.


## 2026-11-29 — FrameCombiner structure and dispatch

1. Recover the three stream labels for the sensor presence methods at vtable byte offsets +0x48, +0x08 and +0xF0. Keep the bit mapping (1, 2, 4) but do not assume color/depth/IR labels until the interface methods are identified.
2. Trace FUN_180522dc0 and helpers FUN_180524bf0 / FUN_180522840 to document ring-buffer insertion, ordering, and exact shared payload ownership.
3. Determine which object is returned by FUN_180519c60 in FUN_18051b000 and identify the executor interface behind its virtual +0x18 call; test whether dispatch is synchronous or asynchronous from implementation/callers.
4. Keep the combiner's +0xC0 pruning threshold (5) distinct from its +0xC4 timestamp tolerance (float supplied by caller). Find the caller that configures the tolerance.
5. Recover the combined queue consumer after +0x90 and the concrete shared frame payload before designing the FaceShift-facing plugin wrapper.


## 2026-11-29 — Stream mask and queue separation

1. Identify the names/meaning of the three bool settings at sensor offsets +0x30, +0x50 and +0x70; their mask contributions are respectively 1, 2 and 4.
2. Recover the array owner at base +0x200, its per-sensor FrameCombiner instances (stride 0x210), and the caller-supplied tolerance.
3. Trace the image queue at context +0x28 separately from the per-sensor FrameCombiner array. Recover the shared payload copied/enqueued and the batch counter/limit at owner +0x88/+0x8C.
4. Identify the dispatcher object at context +0x18 and the semantics/threading of its virtual +0x18 callback submission.


## 2026-11-29 — FrameCombiner construction and tolerance source

1. Inspect raw data at DAT_1805cbb80 (including storage width and float interpretation). It is passed from legacy sensor startup through FUN_180517a50 → FUN_180515830 → FUN_180522520 → FUN_180522570, where it is stored at combiner +0xC4 and later read as a float by FUN_180522f80. Do not assign units until the timestamp source's units are established.
2. Trace all callers of FUN_180517a50 to determine whether the same tolerance constant is used for every sensor mode and whether there are other construction paths.
3. Inspect FUN_180522c60 and the pop/erase helpers called by FUN_180522f80 to identify how matching frames are removed from per-stream histories and delivered from the combined queue at +0x90.
4. Preserve the confirmed ownership rule: FUN_180522dc0 copies a shared pointer into a ring/deque slot and increments its control-block reference count. Do not replace this with raw-pointer ownership in a future adapter.
5. Keep the global progress estimate at ~55%; this is improved reverse-engineering evidence only, not a plugin implementation or runtime milestone.


## 2026-11-29 — Combined queue consumer recovered

1. Preserve the confirmed pipeline: incoming FaceShift frame → per-sensor FrameCombiner stream histories/matching → combined FIFO-like queue at +0x90 → downstream image queue at sensor context +0x28 → batch-triggered Sensor callback.
2. `FUN_180522c60` copies the front shared pointer from the combined queue and removes that queue entry through `FUN_180522d40`; follow the returned object's dynamic type and vtable to identify the exact frame payload.
3. Continue tracing the per-stream queue pop/eviction paths separately from the combined queue drain. Do not conflate candidate-history pruning with downstream delivery.
4. Keep global progress at ~55%; the queue path is better understood, but the native plugin and FaceShift ABI integration remain unimplemented.


## 2026-11-29 — Candidate matching and timestamp domain

1. Recover numeric representations of DAT_1805cbb80 (combiner tolerance), DAT_1805cbbe0 and DAT_1805ce508 (candidate-search comparison bound). No units are confirmed yet.
2. Recover the frame vtable methods at byte offsets +0xA8 (double timestamp), +0xE0 (second clock sample), +0x48/+0x08/+0xF0 (stream presence), and the merge/copy helpers. The +0xA8/+0xE0 pair is passed to GlobalClockSynchronizer::add_time_sample.
3. Preserve candidate matching semantics in any future portable implementation: direct enqueue when all requested streams are present; otherwise search per-stream histories for the nearest eligible timestamp candidate, merge its payload, and queue the combined frame.
4. Keep stream semantic names unresolved until raw vtable/RTTI/call-site evidence is available.
5. Overall progress remains ~55%; this is recovered behavior, not a completed plugin milestone.
