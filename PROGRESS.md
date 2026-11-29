# FaceShift + Kinect v2 — Project Progress

Last updated: 2026-11-28

## Goal
Build a native FaceShift sensor plugin for Kinect v2 using libfreenect2, preserving FaceShift's original RGB-D processing path.

## Current verified baseline
- Kinect v2 RGB + depth capture through libfreenect2 0.2.0 is reported working smoothly in Protonect; preserve this working setup.
- Authoritative integration route: **Kinect v2 → libfreenect2 → native FaceShift plugin → original FaceShift RGB-D processing**.
- OpenNI2 and Unity are explicitly out of scope. Earlier OpenNI2 notes remain historical only.
- Original MSKinectSensorPlugin.dll, source evidence, and Release V1.0 must remain untouched.
- Repository contains split pseudocode chunks coso.pseudo.part-*; direct reads of parts 047–052 are available from GitHub.

## Progress estimate
Current planning estimate: **~55% overall**. This is an engineering-planning estimate, not a claim that 55% of the plugin code exists. The native bridge, FaceShift-loadable build, and runtime integration are still 0% complete.

Milestones:
1. Kinect v2 + libfreenect2 RGB/depth capture — reported working in Protonect.
2. FaceShift RGB-D consumer contract and crash boundary — substantially reverse-engineered; runtime producer contract still needs validation.
3. Original MS Kinect sensor/driver lifecycle — substantially mapped; vtable arrays and exact worker shutdown remain open.
4. Qt 4.8.6 FaceShift plugin loader ABI — entrypoints and interface IID now identified; full interface method contract/build environment still to resolve.
5. Native libfreenect2 adapter implementation — not started.
6. FaceShift load, sensor enumeration, RGB/depth streaming and sustained tracking — not tested.

## Current reverse-engineering focus
- Original binary: MSKinectSensorPlugin.dll; Ghidra export formerly named fs-1_MSKinectSensorPlugin.dll.c.
- Native plugin loader entrypoints: qt_plugin_instance at 0x1804FFBD0 and qt_plugin_query_verification_data at 0x1804FFC50.
- Qt verification data: Qt 4.8.6, release, Windows x64, MSVC.
- Qt metacast accepts SensorPlugin and com.faceshift.Plugin.SensorPluginInterface; it returns the fs::SensorPlugin subobject at QObject +0x10.
- Sensor update candidate: FUN_180510d40; exact fs::MSKinectSensor::vftable[1] match remains unproven.
- Worker construction: FUN_18051bf60; worker loop candidates FUN_18051d7e0 and FUN_18051d990; exact entry/stop dispatch remains open.

## Important constraints
- Do not overwrite or alter the original Release V1.0 or source evidence.
- Do not claim a function, patch, test, or runtime behavior is confirmed unless supported by source/log evidence.
- Keep the working Protonect/libfreenect2 setup intact.
- Record every new finding with source file, function/address, observation, confidence, and next falsification/confirmation step.

## Handoff
Read TECHNICAL_LOG.md and NEXT_STEPS.md before continuing. Update this file whenever a milestone changes.

## Latest evidence update — 2026-11-28
- Directly inspected `FUN_18050b770` and `FUN_18050b880` in `coso.pseudo.part-047`.
- Confirmed the FaceShift class constructor sets the `fs::MSKinectSensor` vtable and initializes a helper object.
- Confirmed the helper's two mode fields default to index 2, which maps to 640x480; it allocates width*height*2 and width*height*4 byte buffers.
- This is useful progress toward understanding the 640x480 behavior, but it does not yet prove the exact stream pixel formats or solve the invalid-depth crash.
- No new percentage claimed: the previously communicated ~60% remains historical only until the integration milestones are retested.

## Latest reverse-engineering update — 2026-11-28
- Inspected the generic FaceShift `fs::Sensor` constructor `FUN_180516ee0` and its setting callbacks.
- Confirmed that FaceShift's base sensor model has separate stream toggles for RGB, Depth and IR, plus per-stream scaling and undistortion settings.
- Identified settings callbacks `FUN_180515b30` and `FUN_180515bc0`, both of which lock the sensor helper mutex and dispatch virtual slot `+0x10`.
- Identified `FUN_180516c20` as initializing a clock synchronizer, mutexes and Boost.Signals2 signals in an associated state object.
- This narrows the next investigation to the MS Kinect vtable and signal connection code. It does not yet establish listener startup or end-to-end stream delivery.


## Follow-up session — 2026-11-28
- Re-fetched and directly inspected `coso.pseudo.part-047`.
- Verified the factory function `FUN_18050f680`: allocates a `0x2a8` object, calls `FUN_18050b770`, then routes the result through `FUN_180506d10`, `FUN_180524bf0`, and `FUN_18051b230`.
- Audited the call to `FUN_18050b880`: call site appears to pass multiple arguments, while the exported body declares/uses only two. This discrepancy is logged; extra arguments are not assumed to affect configuration.
- Confirmed again that part-047 contains only references to `fs::MSKinectSensor::vftable`, not the pointer array. No vtable slots or listener methods have been identified yet.
- Appended the evidence and limitations to `TECHNICAL_LOG.md` (commit `e9a5ae91d0ded36e3527500dd7c26f0fb280404c`).
- Next required input remains the Ghidra Listing/Data export of the complete `fs::MSKinectSensor::vftable` pointer array and its target addresses.


## Frame pipeline finding — 2026-11-28
- Inspected the full FUN_18051a3a0 body in coso.pseudo.part-047.
- Confirmed the generic FaceShift processing path calls frame-interface virtual slot +0x40 for depth data; when depth processing is enabled and cutoff > 0, a null pointer triggers the exact Sensor.cpp assertion 'assert data failed. invalid depth' at line 0x28f.
- Confirmed frame width and height are queried through virtual slots +0x10 and +0x18, then width*height samples are passed to FUN_180527c90.
- This narrows the crash contract to the frame abstraction boundary: depth must be present, correctly sized, and alive during processing. Actual producer cause is not yet known.
- Inspected FUN_180515b30/FUN_180515bc0: both update settings under the helper mutex and call sensor virtual slot +0x10; its implementation remains to be mapped.
- Added the evidence and next actions to TECHNICAL_LOG.md and NEXT_STEPS.md.
- Latest commit for this batch: 13cd0648c9f089f766be0f50993a736de212dd82.
- No original binary, Release V1.0, or working libfreenect2 setup was modified.

## Recalibrated end-to-end estimate — 2026-11-28

**Current estimate: approximately 35% of the complete Kinect v2 → libfreenect2 → OpenNI2 → FaceShift tracking goal.** This replaces the previously communicated ~60% as the current planning estimate; 60% remains a historical estimate from an earlier session, not a verified completion metric.

Basis:
- Hardware + libfreenect2 RGB/depth capture: verified by user in Protonect.
- FaceShift reverse-engineering: substantial partial progress; generic depth assertion and an original RGBDFrame producer path are now identified.
- OpenNI2 bridge enumeration/stream negotiation: not verified in the recovered evidence.
- FaceShift device enumeration and stable RGB/depth delivery: not demonstrated.
- Sustained facial tracking and reproducible final configuration: not demonstrated.

This is an end-to-end milestone estimate, not a measure of how much source analysis has been completed. Do not increase it merely because more pseudocode has been inspected.

## Producer-path finding — 2026-11-28
- Inspected FUN_180510d40 in coso.pseudo.part-047.
- It creates a shared fs::RGBDFrame through FUN_180509550, builds a depth image from the sensor helper buffer at offset +0x30 (16-bit samples converted to float using sample >> 3), builds a color image from helper buffer +0x38 (four-byte source pixels copied/reordered into three-byte output), assigns both to the frame through FUN_180524190 and FUN_180525a80, then calls FUN_18051a3a0(param_1,&local_1a0,3).
- FUN_180509550 allocates a shared object and invokes FUN_180524440, whose constructor sets fs::RGBDFrame::vftable. This confirms the concrete frame class used by this producer.
- FUN_180524190 routes data into the RGBDFrame internal member at frame +0x20 +0x60; FUN_180525a80 routes data into frame +0x20 +0xe8. Their lower-level helper semantics and exact virtual getter mapping still require confirmation.
- The depth conversion is directly visible in the producer: each ushort is shifted right by 3 and stored as float. Do not infer units or physical calibration from this alone.
- The color path visibly writes source bytes in order 2,1,0 into the three-byte destination. This is channel reordering evidence, not enough by itself to label the source as a particular FOURCC/pixel format.
- This materially narrows the original invalid-depth investigation: inspect stream-validity and buffer-population conditions in FUN_180510d40, and map the RGBDFrame virtual getter +0x40 to the depth storage populated by FUN_180524190.
- Important limitation: Ghidra's exported prototypes for some functions omit arguments visible at call sites. Treat the apparent one-argument signatures of FUN_180524190 / FUN_180525a80 as incomplete until their Listing/calling convention is checked.
- No plugin code was written, compiled, or runtime-tested in this update. No original binary or Release V1.0 was modified.


## Typed frame-plane confirmation — 2026-11-28
- Follow-up inspection of FUN_180509460 confirms it creates a shared fs::two_d::Image<float,1> for the depth plane.
- FUN_180509370 creates a shared fs::two_d::Image<unsigned_char,3> for the color plane.
- FUN_18052ad00 and FUN_18052ab60 install/update accessor objects for these planes and log/assert if an existing accessor does not support modification. The exact null-input behavior still needs inspection.
- This confirms the original producer's depth plane is a single-channel float image, while its color plane is a three-channel unsigned-byte image. It does not establish OpenNI2's input pixel format or depth units.


## Architecture correction — authoritative decision (2026-11-28)
**The project target is a native FaceShift sensor plugin fed directly by libfreenect2. OpenNI2 is abandoned; Unity is excluded.** Earlier OpenNI2-based notes in this file are historical exploration only and must not guide implementation or testing.

Recovered prior-session estimate: **55% overall engineering progress**, with approximate sub-estimates:
- Original FaceShift MSKinect architecture reverse-engineered: 85%.
- Sensor buffers and synchronization understood: 80%.
- Native libfreenect2 bridge design: 70%.
- Native bridge implementation: 0%.
- Integration/runtime tests: 0%.

These are planning estimates, not verified build milestones. Hardware capture through libfreenect2 0.2.0 / Protonect had already been verified. The next work is to replace/reimplement the original MSKinect acquisition side while preserving FaceShift's downstream frame-processing path.


## Native acquisition-path follow-up — 2026-11-28
- Re-inspected FUN_18050f3e0 and FUN_18050f2e0: two acquisition routines wait on distinct events, obtain a frame through a device virtual call at +0x48, copy the returned payload into distinct helper-owned buffers, set per-stream ready flags, record metadata/timestamp fields, release the frame accessor at +0x38, and release the device frame at +0x50.
- FUN_180510990 alternates between these acquisition routines based on timestamp/counter state and accepts a synchronized pair only when both stream-ready flags are set and the timestamp delta is below a global threshold. Exact stream identity for each routine and exact timestamp units still need confirmation.
- FUN_180510d40 is the downstream FaceShift frame builder/processor: it consumes the helper buffers, creates fs::RGBDFrame and calls FUN_18051a3a0. This is the key seam for a native libfreenect2 replacement: feed the same helper buffers/metadata contract, preserving downstream processing.
- No plugin code has been implemented or compiled yet.

 
## CURRENT AUTHORITATIVE CHECKPOINT — 2026-11-28 (~55%)

**Carry-forward estimate: approximately 55% overall.** This supersedes older 35% and 60% estimates elsewhere in this file, which remain historical only. Do not silently change this baseline or increase it merely because more pseudocode has been inspected.

**Selected architecture:** Kinect v2 → libfreenect2 → native FaceShift sensor plugin → existing FaceShift frame processing where compatible. OpenNI2 (including freenect2-openni2.dll / NiViewer) and Unity are excluded.

Breakdown: original MSKinect architecture reverse-engineered ~85%; buffers/synchronization understood ~80%; native libfreenect2 bridge design ~70%; bridge implementation 0%; integration/runtime tests 0%.

Verified/recovered state: libfreenect2 0.2.0 RGB+depth capture works in Protonect (user-reported); the original dual acquisition routines and synchronization coordinator have been identified; FUN_180510d40 builds fs::RGBDFrame and calls FUN_18051a3a0. Still unresolved: depth-vs-color identity of the acquisition routines, timestamp units/tolerance, worker lifecycle, exact buffer formats/strides/calibration, and FaceShift ABI details.

**Implementation status:** no native plugin source implementation, compile, new-plugin device enumeration, or sustained tracking test has been completed. Do not describe the plugin as built or working.

**Recordkeeping rule:** after each substantive analysis batch, append dated evidence to TECHNICAL_LOG.md (source/function/address, observation, confidence, unresolved points), update NEXT_STEPS.md with the next evidence-driven tasks, and update this file only when a milestone or estimate genuinely changes. Explicitly state whether code was implemented, compiled, or runtime-tested. Chat analysis is not automatically committed; successful GitHub updates are the durable record.

**Next active task:** trace creation/destruction and ownership of the two acquisition workers around the acquisition state object at param_1 + 0x2a0, while resolving which routine is depth vs color.

## Acquisition lifecycle follow-up — 2026-11-28
- Directly inspected FUN_18050f000 and FUN_18050fac0 in coso.pseudo.part-047.
- FUN_18050f000 is a strong start/stream-setup candidate: under the sensor mutex it queries device vtable slot +0x18 with 0x22, creates two manual-reset events at helper offsets +0x18 and +0x20, opens two device streams through vtable slot +0x30 using stream arguments 4 and 1, invokes device slot +0x38 with the device object and 0x20000, clears timestamp fields +0x50/+0x58, enqueues a type-3 event/command, and sets helper active byte +0x64.
- FUN_18050fac0 is a strong stop candidate: invokes device vtable slot +0x20 and closes both event handles.
- The acquisition routines wait on the two event handles and retrieve frame/accessor data; no explicit CreateThread/_beginthreadex was found in this pseudocode chunk. The thread/dispatch owner and exact MSKinectSensor vtable mapping remain unresolved.
- No implementation code, compilation, or runtime integration test was performed. Overall estimate remains ~55%; no milestone completion is claimed.


## Stream-role identification — 2026-11-28
- **Resolved with high confidence:** `FUN_18050f3e0` is the depth acquisition routine and `FUN_18050f2e0` is the color acquisition routine. Their destination buffers are +0x30 and +0x38 respectively; the constructor allocates these as 2-byte and 4-byte-per-pixel buffers; `FUN_180510d40` consumes +0x30 as ushort depth samples and +0x38 as four-byte color pixels before installing depth and color images.
- Setup order in `FUN_18050f000` associates selector 4 with the first/depth path and selector 1 with the second/color path. Underlying device SDK enum meaning remains unverified.
- `FUN_180510d40` is confirmed as the synchronized update path: `FUN_180510990` obtains a paired frame; it converts both payloads, clears ready flags +0x40/+0x41, then calls `FUN_18051a3a0`.
- Actual MSKinectSensor vtable pointer array and outer update scheduler/caller are not present in the text pseudocode export; continue from Ghidra Listing/Data or additional call-reference exports.
- Estimate unchanged at ~55%. No native bridge code, build, or integration test has been completed.


## Generic worker infrastructure discovered — 2026-11-28
- `coso.pseudo.part-048` contains the missing generic framework infrastructure: `fs::SensorDriver` constructs an `fs::SensorDriverThread` (thread subobject at +0x28) and a `BlockingQueue<pair<shared_ptr<fs::Sensor>, std::function<void()>>>`.
- Queue producer `FUN_18051d6c0` enqueues and signals; consumer `FUN_18051d5f0` waits and removes a queued item.
- Worker-loop candidates `FUN_18051d7e0` and `FUN_18051d990` execute queued callable objects. Exact vtable mapping remains unknown.
- `FUN_18051d500` iterates registered active sensor-driver objects and calls their virtual slot +0x08. Whether this dispatch reaches MSKinect `FUN_180510d40` is not yet established.
- The earlier statement that no worker infrastructure was found applied only to part-047; part-048 now supplies generic driver-thread/queue code.
- Global estimate remains ~55%; no libfreenect2 source implementation, build, or runtime test has been completed.


## SensorDriver-to-MS Kinect update dispatch narrowed — 2026-11-28
- `FUN_18051d500` walks registered sensor objects and invokes vtable byte offset +0x08 for each enabled sensor.
- `FUN_18051b540` checks enabled byte `sensor + 0x298 + 0x6D` while holding mutex `sensor + 0x298 + 0xA0`.
- `FUN_180510d40` starts by checking the exact same byte under the exact same mutex before executing the synchronized RGB+depth update path. This makes it the high-confidence candidate for MSKinect's virtual +0x08 callback, pending actual vtable pointer-array confirmation.
- The registry mutex is held across the virtual callback; bridge design must preserve sensor lifetime and avoid lock-order inversion.
- Actual vtable data, registry insertion/removal, scheduling, and shutdown order remain unresolved. Estimate remains ~55%; no native bridge implementation/build/runtime test.


## Worker loop and teardown refined — 2026-11-28
- `FUN_18051d7e0` consumes the task queue, invokes returned callable objects, then runs a driver-state maintenance callback and dispatches `FUN_18051d500` while stop flag remains clear.
- Driver state sets queue wait/config field +0x48 to 1000; units are not confirmed.
- SensorDriver destructor path `FUN_18051c7b0` tears down worker object before driver state. `FUN_18051c600` releases callbacks and calls `fs::Thread::~Thread`, but join semantics remain unverified.
- Constructor wires Boost.Bind callbacks; exact member targets behind `LAB_18051d9f0` / `LAB_18051da00` remain unresolved.
- This is a generic queue worker plus periodic sensor dispatch, not proof of a dedicated Kinect acquisition thread.
- Global estimate remains ~55%; no native libfreenect2 implementation, build, or runtime test.


## Worker dispatch cross-check — 2026-11-28
- Confirmed that both candidate worker loops (`FUN_18051d7e0`, `FUN_18051d990`) call the periodic sensor registry pass `FUN_18051d500` while the stop-state byte remains clear. Which loop is actually installed in `SensorDriverThread::vftable` remains unknown.
- Corrected a prior interpretation: `FUN_18051b2c0` → `FUN_18051a230` appends a `SensorSettingBase` pointer to a contiguous vector; it is not a BlockingQueue producer and is not the sensor tree traversed by `FUN_18051d500`. `FUN_18051dcd0` confirms the setting-registration call path.
- The true BlockingQueue insertion function remains `FUN_18051d6c0`; no direct caller appears in the available part-048 text export. The two Boost.Bind labels in `FUN_18051bf60` remain unresolved.
- The earlier stale bullet claiming depth-vs-color roles were unresolved is superseded by the later high-confidence stream-role finding: `FUN_18050f3e0` depth, `FUN_18050f2e0` color.
- No native bridge code was implemented, compiled, or runtime-tested. Estimate remains ~55%.


## 2026-11-28 — Worker scheduling detail
- `SensorDriver` constructor creates a 0x130-byte state and 0x68-byte thread object. State +0x48 defaults to 1000 and is passed to worker +0x40, which candidate loops pass into the timed queue wait virtual call.
- On the no-item path, candidate loops call `FUN_1805049e0(state +0xa0)` and then periodically invoke `FUN_18051d500`. The primitive at +0xa0 is not yet identified.
- Worker teardown delegates to `fs::Thread::~Thread`; the wrapper does not itself prove join semantics. Driver destructor order is worker object then state.
- Estimate remains ~55%; no bridge code/build/runtime validation.

## 2026-11-28 — Corrección sobre mantenimiento del worker

- `FUN_1805049e0` no es un evento simple: recorre/actualiza un contenedor ordenado/tree bajo `CRITICAL_SECTION`, con referencias compartidas y llamadas virtuales sobre sus elementos. La semántica exacta del objeto en state +0xa0 sigue pendiente.
- El worker invoca esa rutina en el camino sin item tras el timed dequeue; no mapearla todavía a una primitive de wake-up en libfreenect2.
- `fs::Thread::~Thread` está representado por un thunk de jumptable no recuperada en el pseudocódigo disponible. Stop/join/detach no demostrados.
- No hay código del bridge, build ni pruebas de runtime. Estimación global se mantiene ~55%.

## 2026-11-28 — Boost.Signals2 dispatch identificado

- `FUN_18051c1d0` inicializa múltiples objetos `boost::signals2::signal<void()>` en el driver state, incluyendo +0x50, +0x70, +0x90, +0xb0, +0xd0 y +0xf0. El signal de +0x90 guarda su shared implementation pointer en +0xa0.
- Los loops de worker llaman `FUN_1805049e0(state +0xa0)` en el camino sin item: alta confianza de que emiten la señal +0x90 y despachan sus slots.
- `FUN_180506250` emite la señal +0x50 vía su implementation pointer en +0x60 al registrar/actualizar el sensor conectado.
- Corrección: el análisis anterior que clasificaba `FUN_1805049e0` como árbol/registro de sensores era erróneo; el árbol visible es la estructura interna de conexiones/slots de Boost.Signals2.
- `FUN_18051bf60` conecta callbacks a +0x50 y +0xd0; falta localizar subscribers de +0x90.
- No hay bridge nativo, build ni prueba runtime; progreso global se mantiene ~55%.


## Checkpoint 2026-11-28 — Boost.Signals2 connections

Se confirmó el camino de conexión de dos callbacks del `fs::SensorDriverThread`: `LAB_18051d9f0` → señal driver state `+0x50`, y `LAB_18051da00` → señal `+0xD0`. Los helpers `FUN_18051cdb0`/`FUN_18051ce20` pasan por `FUN_1805194b0` → `FUN_1805194e0` → `FUN_180519f00`, consistente con registro interno de slots Boost.Signals2. El destino miembro del primer callable sigue sin resolverse y la señal `+0x90` todavía no tiene una conexión/subscriber identificado en los chunks disponibles.

**Estimación global: ~55% (sin cambio).** El reverse engineering de arquitectura/lifecycle está avanzado, pero la implementación nativa, compilación e integración runtime siguen pendientes y no se contabilizan como realizadas. Arquitectura obligatoria: Kinect v2 → libfreenect2 → plugin nativo FaceShift → procesamiento original FaceShift; OpenNI2 descartado.


## Checkpoint adicional 2026-11-28 — worker loop

El análisis de `FUN_18051d7e0`/`FUN_18051d990` confirma dequeue temporizado mediante cola vtable `+0x10`, ejecución del callable por `+0x10`, liberación por `+0x20`, emisión de signal `+0x90` cuando no hay item y polling del árbol de sensores mediante `FUN_18051d500`. Este último invoca vtable slot `+0x08` de cada sensor activo. Su posible correspondencia con `FUN_180510d40` sigue sin prueba de vtable.

El argumento de espera se inicializa en 1000, pero no está confirmada la unidad. La entrada real del worker, los callbacks type-erased y el stop/join siguen pendientes.

**Estimación global: ~55% (sin cambio).** Sin implementación nativa, compilación o runtime test. Arquitectura fija: Kinect v2 → libfreenect2 → plugin nativo FaceShift; OpenNI2 descartado.


## 2026-11-28 — Sensor Kinect derivado y registro

- Identificado FUN_180516ee0 como constructor base fs::Sensor: crea los settings/streams genéricos (RGB, Depth, IR y frame stream).
- Identificado FUN_18050b770 como constructor de fs::MSKinectSensor: llama a la base, instala fs::MSKinectSensor::vftable y crea el helper de streams en offset +0x2A0.
- FUN_18050c4b0 es el destructor derivado; libera buffers/helper y delega al destructor base FUN_1805182e0.
- FUN_180506250 descubre el dispositivo Microsoft Kinect, construye el sensor mediante FUN_18050f680 → FUN_18050b770, lo registra en el árbol del driver y emite la señal Boost.Signals2 +0x50.
- FUN_18051d500 recorre el árbol de sensores y llama al vtable slot +0x08 de cada sensor activo. Esto conecta de forma concreta el worker con fs::MSKinectSensor, pero la dirección exacta de esa entrada requiere recuperar la tabla .rdata.
- FUN_180510d40 sigue como candidato de alta confianza para ese update virtual, no como equivalencia probada.
- Próximo hito: exportar fs::MSKinectSensor::vftable desde Ghidra y resolver slot +0x08; comparar con FUN_180510d40. También mapear start/stop del helper con lifecycle del sensor.
- Estimación global se mantiene ~55%. El reverse engineering de arquitectura avanza, pero no hay bridge nativo, compilación ni prueba runtime. Arquitectura fija: Kinect v2 → libfreenect2 → plugin nativo FaceShift; OpenNI2 descartado.

Nota de corrección: las entradas históricas que atribuían a FUN_1805049e0 el mantenimiento del árbol de sensores quedan supersedidas. Es dispatch Boost.Signals2; el árbol de sensores es recorrido por FUN_18051d500.


## 2026-11-28 — Precisión adicional del registro y estado

- FUN_18051b540 bloquea el estado base del sensor y devuelve el byte +0x6D; FUN_18051d500 usa ese resultado como gate enabled/active antes de invocar el slot virtual +0x08.
- FUN_18051b490 configura/asocia el sensor compartido con un contexto del driver; no es la inserción del nodo.
- La inserción/actualización por nombre "Microsoft Kinect" ocurre inline en FUN_180506250, que busca/crea el nodo y almacena el sensor compartido antes de emitir signal +0x50.
- La correspondencia de slot +0x08 con FUN_180510d40 sigue sin confirmación por falta de tabla vtable.


## 2026-11-28 — Arranque diferido y geometría

- FUN_18050f000 prepara eventos y streams y marca helper +0x64; FUN_180510d40 procesa esa marca llamando a FUN_18050fb20 antes del camino ordinario de frames.
- FUN_18050fb20 consume los ajustes de resolución RGB/Depth (80×60, 320×240, 640×480 o 1280×960), actualiza dimensiones/parámetros de cámara y genera datos geométricos/calibración consultando el dispositivo por vtable +0x60.
- Al terminar, FUN_18050fb20 llama al sensor por vtable +0x10 con argumento 3 y limpia helper +0x64. Es una fase diferida de configuración, no la copia normal de frames.
- FUN_180510d40 luego sincroniza depth/color mediante FUN_180510990 y produce RGBDFrame cuando ambos streams están listos y temporalmente alineados.
- Semántica exacta de las entradas device vtable +0x18/+0x20/+0x30/+0x38/+0x60 y slot de MSKinectSensor +0x08 todavía pendiente de vtables/RTTI.
- Estimación global sigue ~55%; sin implementación nativa, build ni runtime test.


## 2026-11-28 — Driver MS Kinect concreto

- FUN_180503a10 confirma el constructor fs::MSKinectSensorDriver: construye fs::SensorDriver mediante FUN_18051c4c0 (que crea el worker) e instala la vtable derivada.
- FUN_1804fee90 crea el objeto shared_ptr y llama al constructor derivado.
- Queda enlazado el worker genérico previamente analizado con el driver Kinect real. Las vtables concretas aún requieren recuperación de .rdata/RTTI.
- Progreso global permanece ~55%; todavía no hay plugin nativo implementado, compilado ni probado.


## Authoritative correction — native libfreenect2 route (2026-11-28)

The earlier sections above that describe OpenNI2 as the selected route are historical and superseded. The authoritative architecture is the native path recorded in NEXT_STEPS.md:
**Kinect v2 → libfreenect2 → native FaceShift plugin → original FaceShift RGB-D processing.**
OpenNI2, freenect2-openni2.dll, NiViewer, and Unity are explicitly out of scope.

### Current estimate and first-build readiness
- Overall project planning estimate remains **~55%**; this is not a measure of source code completion.
- Reverse-engineering of the MSKinect sensor/driver lifecycle, RGB-D producer path, and synchronization is substantial, but the exact FaceShift plugin ABI/factory/export boundary and sensor vtable dispatch are not yet closed.
- Native bridge implementation: **0%**.
- FaceShift-loadable plugin build: **0%**.
- Integration/runtime validation: **0%**.
- A standalone libfreenect2 adapter/probe could be compiled independently, but that would not yet count as a FaceShift plugin build.
- First FaceShift plugin build gate: establish the exact plugin entry/factory ABI and required runtime dependencies; map the sensor update/frame handoff sufficiently to preserve the original RGBDFrame path; create a separate x64 native project with correct exports and link dependencies.
- Next concrete reverse-engineering priorities: obtain the MSKinectSensor vtable pointer array and plugin factory/export contract; finish acquisition worker ownership/shutdown; verify actual libfreenect2 frame formats, strides, depth units, timestamps, and calibration before conversion.
- No native source implementation, FaceShift plugin build, or runtime integration test has been completed as of this update.

This section supersedes conflicting historical route descriptions above. Preserve those entries as session history, not current instructions.


## 2026-11-28 — Auditoría adicional de fragments 049–052

- Se descargaron e inspeccionaron los cuatro chunks desde `main`; no contienen las tablas .rdata de `fs::MSKinectSensor` o `fs::SensorDriverThread` ni nuevos cuerpos de las funciones Kinect/lifecycle buscadas.
- `part-052` contiene únicamente una referencia unwind `Unwind_1805c1c2c` a `fs::Thread::~Thread` sobre el subobjeto +0x28. No permite afirmar join/stop/detach.
- Siguiente entrada necesaria: export de Ghidra .rdata/RTTI/Listing con punteros de vtable y dispatch real de `fs::Thread`; luego cerrar ABI de carga FaceShift antes de implementar el plugin.
- Sin cambios de código, compilación o prueba runtime. No se tocaron binarios originales ni Release V1.0. Estimación global permanece ~55%.


## 2026-11-28 — SensorPlugin driver factory candidate

FUN_1804ff8e0 (part-047, 0x1804FF8E0) queries plugin member +0x68; on a miss it creates an fs::MSKinectSensorDriver via FUN_1804fee90 and caches shared ownership in plugin members +0x68/+0x70 before returning the shared object. This is a high-confidence behavioral candidate for the SensorPlugin driver-provider method, but its C++ name, prototype and vtable slot remain unknown until the interface vtable is recovered. The chain to FUN_180503a10 and the SensorDriver worker constructor is now linked. No implementation/build/runtime test; estimate remains ~55%.


## 2026-11-28 — Correction: plugin driver cache is not keyed

Follow-up inspection of FUN_180519c60 shows it only copies a shared_ptr-like pair; it does not use the trailing arguments. FUN_1804ff8e0 therefore lazily creates one MSKinectSensorDriver if plugin member +0x68/+0x70 is empty, caches it, and returns a shared_ptr copy. No cache-key semantics are established. This corrects the immediately preceding candidate note. Exact virtual slot and public signature remain unknown.


## Plugin interface layout follow-up — 2026-11-28
- Inspected the SensorPlugin constructor/destructor and Qt metacast path in part-047.
- Confirmed the plugin's SensorPlugin subobject is at QObject +0x10, and the metacast recognizes both `SensorPlugin` and `com.faceshift.Plugin.SensorPluginInterface`.
- Identified three metadata string storage members and two pointer-adjustment candidates (+0x28 and +0x48); their exact interface/vtable roles remain unresolved.
- The complete plugin vtable arrays are not present in parts 047–052. Next step is a Ghidra Listing/Data export of the arrays and RTTI, not guessing virtual slots from pseudocode.
- No code written, compiled, or runtime-tested. Overall planning estimate remains ~55%.


## Architecture and progress correction — 2026-11-28
- The older section above that describes an OpenNI2 end-to-end target and estimates 35% is historical and superseded. The authoritative target is **Kinect v2 → libfreenect2 → native FaceShift sensor plugin → original FaceShift RGB-D processing**. OpenNI2 and Unity are out of scope.
- Current planning estimate remains **~55%**, not a verified implementation-completion percentage. Hardware/libfreenect2 capture is reported working in Protonect; substantial original plugin reverse-engineering is complete; native adapter implementation, FaceShift-loadable build, and runtime integration remain unstarted/unverified.
- New reverse-engineering finding: original SDK selector 4 maps to the depth buffer at helper +0x30 (16-bit samples converted to `Image<float,1>`); selector 1 maps to the color buffer at +0x38 (four-byte source pixels converted to `Image<unsigned_char,3>`). Evidence is the cross-reference of `FUN_18050f000`, `FUN_18050b880`, and `FUN_180510d40` in `coso.pseudo.part-047`.
- No source implementation, compilation, FaceShift load, or runtime tracking test was performed in this session.


## RGB-D staging scaffold — 2026-11-28

- Added adapter/FramePairSynchronizer.hpp, a standalone C++17 staging primitive for owned, stride-aware depth/color plane copies and timestamp-paired delivery.
- It is intentionally independent of FaceShift private classes and libfreenect2 headers while the plugin ABI and frame conversion contract remain unresolved.
- The scaffold has not been compiled or tested. No native FaceShift plugin or runtime integration has been completed.
- Overall planning estimate remains **~55%**; this preparatory code does not change the implementation/integration milestone status.


## 2026-11-28 — RGB-D synchronizer validation

- Fixed the malformed FramePair declaration and added a focused C++ test source under adapter/tests.
- Host-side g++ C++17 compile with -Wall -Wextra -Wpedantic -Werror and AddressSanitizer/UndefinedBehaviorSanitizer passed against a local working copy matching the fetched committed header.
- This is not an MSVC/Windows build and does not establish libfreenect2 or FaceShift integration. The plugin bridge/build/runtime stages remain 0%.
- Overall planning estimate remains **~55%**.



## 2026-11-28 — libfreenect2 v0.2.0 API mapping

- Checked the exact v0.2.0 tag headers and Frame allocation/listener implementation.
- Added a uint32 timestamp unwrapper and a thin FrameListener bridge for separate depth/color callbacks. The bridge validates Float depth and BGRX/RGBX color and copies frames before returning false to preserve libfreenect2 ownership.
- Corrected timestamp unit note: v0.2.0 says roughly or exactly 0.1 ms per tick; 0.125 ms belonged to a newer header and must not be applied to v0.2.0.
- The listener bridge has not yet been compiled against the SDK or tested on hardware; no FaceShift integration exists. Overall planning estimate remains **~55%**.



## 2026-11-28 — FrameListener bridge source and smoke test

- Added separate listener adapter for libfreenect2 v0.2.0 Depth/Color callbacks, plus test source.
- The listener validates depth Float and color BGRX/RGBX, copies into owned buffers, shares a uint32 timestamp unwrapper, and always returns false to preserve libfreenect2 ownership.
- Host-side smoke test passed against a minimal SDK-shaped stub with C++17 warnings-as-errors and ASan/UBSan. Actual SDK build and hardware test remain pending.
- Current bridge assumes tightly packed rows because Frame has no public stride field; backend-specific pitch must be checked.
- Overall planning estimate remains **~55%**.


## Adapter scaffold clarification — 2026-11-28
- The earlier milestone line saying native adapter implementation is “not started” is now historical/outdated. Source-only preparatory code exists under `adapter/`: `FramePairSynchronizer.hpp`, `TimestampUnwrapper32.hpp`, and `Libfreenect2FrameListener.hpp`, with host-side test sources.
- Synchronizer/timestamp tests passed in a Linux g++ C++17 ASan/UBSan harness, and listener logic passed against a minimal SDK-shaped stub. This is not compilation against the real libfreenect2 v0.2.0 SDK, not MSVC, not a FaceShift plugin build, and not hardware validation.
- The adapter currently stages/copies raw planes only. The FaceShift-compatible conversion stage (float-mm depth to the original uint16 encoding, channel-order normalization, calibration/registration, and image/accessor integration) is not implemented.
- Revised milestone 5 wording: “native adapter scaffold partially implemented; target SDK/toolchain compile and FaceShift producer integration remain outstanding.” Overall planning estimate remains ~55%; no percentage increase is warranted.
- New reverse-engineering evidence: legacy selector 4 maps to the depth-associated buffer +0x30 and selector 1 to the color-associated buffer +0x38; RGBDFrame setters retain shared image ownership through RAMAccessor objects and clear the accessor when passed null.


## Sensor update dispatch investigation — 2026-11-28
- Confirmed call-site: `FUN_18051d500` invokes virtual slot +0x08 on each active sensor.
- Strong candidate implementation: `FUN_180510d40(this)`, whose signature has only `this` and whose behavior is the complete per-frame RGB-D acquisition, conversion, RGBDFrame construction and synchronous processing submission. Still not a proven slot mapping without the raw `fs::MSKinectSensor::vftable` QWORD array from `.rdata`.
- Confirmed sensor helper storage: `FUN_18050b770` installs the sensor vftable and stores a 0x68-byte helper at +0x2a0; `FUN_18050c4b0` frees helper buffers at +0x30/+0x38 and performs remaining cleanup.
- Keep overall estimate at ~55%. This is stronger reverse-engineering evidence, but no vtable dump, SDK/MSVC build, plugin load or hardware run has occurred.


### Clarification: preferred depth conversion path (2026-11-28)
The earlier scaffold bullet listing “float-mm depth to the original uint16 encoding” describes an unimplemented compatibility idea, not the preferred implementation. Current preferred design is direct float-mm -> `fs::two_d::Image<float,1>` after calibration/range verification, with explicit invalid-pixel sanitization. The uint16 intermediate/shift path is unnecessary if the native producer constructs the downstream float image directly.


## 2026-11-29 — RGBDFrame accessor map refined
- Confirmed the original Kinect frame's depth and color accessor locations within the allocated CameraData object: depth +0x60 and color +0xe8. A third accessor at +0x170 exists but remains semantically unidentified and is not populated by the inspected Kinect producer.
- This narrows the data-plane integration target to the two streams already used by the original Kinect producer; it does not solve the public frame ABI, sensor vtable, plugin factory contract, or native build.
- Overall planning estimate remains **~55%**. No source code, compiler, FaceShift load, or hardware validation milestone was completed.


## 2026-11-29 — Independent legacy stream resolution modes identified
- The original sensor's deferred setup maps two separate mode settings to 80×60, 320×240, 640×480, or 1280×960; depth and color dimensions are stored independently and used by the per-frame image constructors.
- This exposes a new Kinect v2 integration constraint: native libfreenect2 sizes (512×424 depth, 1920×1080 color) may not match FaceShift's configured output modes. Any scaling/registration must keep camera intrinsics and mapping data consistent.
- No native conversion, ABI proof, compilation, FaceShift load, or hardware validation was completed. Overall estimate remains **~55%**.


## 2026-11-29 — Original pair wait policy confirmed
- Pairing waits first on the older stream (0x33 ms), falls back to the other (0x11 ms), and accepts only when both streams are ready and timestamp delta is strictly below `DAT_1805cbb70`.
- The threshold's numeric value and time units are still unknown; keep the adapter tolerance configurable/calibrated. The timeout values are wait durations, not synchronization tolerance.
- No implementation/build/test milestone completed; overall estimate remains **~55%**.


## 2026-11-29 — Default output dimensions identified
- Recovered the original sensor constructor defaults: depth selector=2 and color selector=2, both mapping to **640×480**.
- Initial FaceShift integration should target two 640×480 planes. Kinect v2 native planes must be resampled/registered with consistent calibration; simply passing native sizes or resizing each plane independently is not sufficient.
- No code, ABI, build, load, or hardware milestone completed; overall estimate remains **~55%**.


## 2026-11-29 — Geometric mapping path narrowed
- Original setup samples a 3D grid at 600, 800, and 1000 mm, calls nested device vtable +0x60 for coordinate mapping, performs matrix inversion, and packages a mapping/calibration update.
- This confirms geometric registration is part of the original device setup. Exact virtual implementation and calibration constants remain unresolved; no guessed values will be used.
- No source/build/ABI/hardware milestone completed; overall estimate remains **~55%**.


## 2026-11-29 — Lens distortion math found
- `FUN_180523e50` performs 3D-to-image projection with nonlinear radial and tangential distortion terms (Brown-Conrady-like), then focal/principal-point-like scaling and offsets.
- Exact coefficient mapping and calibration values remain unresolved; preserve libfreenect2's calibrated registration and do not invent parameters.
- No implementation/build/ABI/hardware milestone; overall estimate remains **~55%**.


## 2026-11-29 — Projection chain separated into extrinsic and intrinsic stages
- Recovered `CameraParameters<double>` constructor/default grouped layout and dimension fields.
- `FUN_180523fd0` applies a 3×4 affine transform before `FUN_180523e50` performs perspective projection and lens distortion.
- Some distortion reads extend beyond the visible CameraParameters<double> constructor block; containing structure remains to be identified.
- No ABI/build/hardware milestone; overall estimate remains **~55%**.


## 2026-11-29 — Camera calibration conversion/resize path refined
- Identified an explicit double-to-float CameraParameters conversion helper and a camera resize helper that updates focal/principal-point terms and output dimensions with a half-pixel convention.
- Resolved the apparent distortion-field overread: the double projection path receives an extended camera object initialized as CameraParameters<double> plus eight additional zeroed qwords at +0xb8..+0xf0.
- This gives a more precise path for transforming calibration alongside the 640×480 output resampling, but callers, field semantics, global half-pixel constant, and device mapping vtable remain unresolved.
- No plugin ABI proof, real SDK/MSVC build, FaceShift load, or hardware validation completed. Overall planning estimate remains **~55%**.


## 2026-11-29 — Calibrated per-pixel camera remap identified
- Cross-reference shows FUN_180526df0 uses FUN_1805266c0 to resize camera intrinsics and then generates a per-pixel remap grid through FUN_1805270c0 and FUN_180523c70, including pixel-center offsets.
- This is direct evidence that FaceShift has a camera-aware resampling path; it strengthens the design requirement to transform calibration/remap geometry rather than resize depth/color planes independently.
- Exact mapping direction, use by the MS Kinect producer, and equivalence to libfreenect2 registration remain to be established. No ABI/build/load/hardware milestone; estimate remains **~55%**.


## 2026-11-29 — Strict synchronizer boundary corrected; remap path cross-checked

- Audited the committed `FramePairSynchronizer` against FaceShift's strict timestamp rule and found the source still accepted `delta == max_delta`; corrected it to reject equality and added a regression test for the exact boundary.
- Commits: `4955deef0dbff5ad086658f3ed18bb4a5561915c` (implementation), `9c626b623d3cbda74dde662c7a8c9e8c863075ec` (test). The test has **not yet been executed** in this session.
- Cross-checked the calibrated remap path: `FUN_180526df0` creates an output-resolution map and for each pixel uses `FUN_1805270c0` plus `FUN_180523c70` (inverse projection → distortion/project → forward projection). Exact helper coordinate semantics and relevance to MS Kinect depth/color registration remain unresolved.
- No plugin build/load/runtime milestone changed. Overall planning estimate remains **~55%**.

## 2026-11-29 — Acquisition start/stop and driver loop cross-check

- Confirmed from pseudocode that `FUN_18050f000` configures selectors 4 and 1, creates the two frame events, and starts the nested device through vtable slot +0x38; `FUN_18050fac0` stops through slot +0x20 and closes both events.
- Confirmed both wait routines copy frame data into FaceShift-owned helper buffers before releasing acquired frame/device handles. `FUN_180513240` provides a separate zero-timeout poll path, but its external callers remain unidentified.
- Traced sensor construction through `FUN_18050f680` → `FUN_18050b770` → shared ownership/`FUN_18051b230`; traced driver periodic dispatch through `FUN_18051d500` virtual sensor slot +0x08. Worker loop candidates `FUN_18051d7e0` and `FUN_18051d990` both process queued callbacks and periodically dispatch registered sensors; raw vtable data is still needed to choose the actual entry.
- Clarified strict timestamp tolerance comment in adapter (commit `1868cf1`).
- No compile/build/runtime milestone. **Overall remains ~55%.**

## 2026-11-29 — Registry and queued-task ownership clarified

- Corrected prior note: `FUN_18051b230` is shared_ptr assignment, not registry insertion.
- Found concrete registration in `FUN_180506250`: create sensor, attach a shared driver reference through `FUN_18051b490`, then insert/update the driver's ordered tree keyed by `"Microsoft Kinect"` with the sensor shared_ptr. `FUN_18051d500` traverses this tree for periodic sensor dispatch.
- Confirmed the worker queue stores `pair<shared_ptr<fs::Sensor>, function<void()>>`; enqueue helper `FUN_18051d6c0` increments count/signals and links a node. The worker's wait/pop and callback execution therefore hold sensor ownership across queued work.
- Unregister path, signal callback meaning, worker vtable dispatch, and safe teardown order remain unresolved. No build/load/runtime milestone. Overall estimate stays **~55%**.


## 2026-11-29 — Driver teardown findings

- fs::SensorDriver owns a state object and a separate fs::SensorDriverThread. Its destructor path FUN_18051c7b0 destroys the thread object first, then the state.
- Thread-object cleanup releases two signal connection holders and calls fs::Thread::~Thread; the actual base destructor implementation is not resolved, so stop/join semantics remain unknown.
- State cleanup destroys signal-related members and the blocking queue. Queue destruction calls FUN_18051cce0, which drains/destroys queued nodes and releases each callable and sensor shared_ptr, then destroys mutex/condition variables. This does not prove that a worker was woken or joined first.
- FUN_180506be0 separately stops the enumerated SDK device under its mutex and clears its pointer; this is not the per-sensor stream stop routine.
- Shutdown ordering is still unsafe to reproduce until the base thread destructor and worker dispatch vtable are resolved. No build/load/runtime milestone; global estimate remains **~55%**.


### 2026-11-29 update — driver signal map
- Driver state has seven Boost.Signals2 signals; worker subscribes to +0x50 and +0xD0 and stores both connection holders.
- Worker teardown releases the two connections before invoking unresolved `fs::Thread::~Thread`; safe stop/join remains unproven.
- Queue teardown drains queued callable/sensor ownership, but does not establish worker synchronization.
- Overall planning estimate remains ~55%; native FaceShift plugin build/load/runtime milestones remain uncompleted.


## 2026-11-29 — Ghidra .rdata vftable inventory
- Read the full 5,386,553-byte `faceshift_ghidra_dump.txt` blob (SHA `152e492fc407a8c86805a4bc15b6c923cc2a3ed2`); prior direct raw fetch failed because the file is large, but GitHub blob retrieval succeeded.
- The dump has .rdata symbols and vftable metadata: each `vftable_meta_ptr` points at a COL address, followed by a `vftable` pointer array whose slot count is exported. However, the array contents are collapsed as `pointer[N] | null`; actual function-pointer QWORDs are missing. COL/CHD/BCA records are similarly declared but their field values are omitted.
- TypeDescriptors are present: MSKinectSensor `0x18064c8f0`; SensorDriverThread `0x18064df60`; Thread `0x18064df90`. Their presence does not establish vtable ownership.
- Confirmed candidate vftable pair `0x1805cbcf0` (COL `0x18060b018`, 5 slots) and `0x1805cbd20` (COL `0x18060a8b8`, 5 slots) sits near plugin metadata and is consistent with the two vptr writes at +0/+0x10 in `FUN_1804fef70`; do not assign primary/secondary roles until COL contents or exact constructor addresses are exported. `FUN_1804fef70` uses the same symbolic vftable label for both writes.
- Focused candidate Kinect/driver region includes vftables `0x1805cccf0` (7 slots), `0x1805ccd30` (4), `0x1805ccd58` (4), `0x1805ccd80` (4), `0x1805ccda8` (7), `0x1805ccde8` (7), `0x1805cce28` (4), `0x1805cce50` (4), `0x1805cce78` (5), `0x1805ccea8` (5), `0x1805cced8` (5), `0x1805ccf08` (5), `0x1805ccf38` (7), `0x1805ccf78` (7), `0x1805ccfb8` (7), plus `0x1805cd3d8` (3), `0x1805cd3f8` (3), `0x1805cd418` (6), `0x1805cd450` (6), `0x1805cd488` (4), `0x1805cd510` (6). These are candidates only, not class assignments.
- Added `analysis/VFTABLE_RDATA_INVENTORY.md` with candidate addresses, COL pointers, slot counts, caveats, and exact required next export.
- Next: export raw QWORD entries and decoded COL/CHD/BCA from Ghidra; use constructor xrefs to associate exact class tables; then map SensorDriverThread run/stop slots and Thread destructor dispatch. No source, DLL, or Release V1.0 modified; no build/runtime test. Overall remains ~55%.


## 2026-11-29 — Worker loop and sensor dispatch semantics
- Re-read complete `coso.pseudo.part-048` worker/queue functions and cross-referenced `FUN_18051b540` in the same part.
- `FUN_18051d7e0` and `FUN_18051d990` share the same control-flow shape: check a stop byte at captured context +0x21; wait/pop through the queue interface's virtual slot at vptr+0x10; if an item is returned, invoke the stored callable through its vtable slot at +0x10; if the wait reports timeout (`iVar6 == 0`), call `FUN_1805049e0` with a driver-owned signal object; while not stopping, call `FUN_18051d500` to dispatch registered sensors. These are worker-loop implementations, but their precise association to the two closure callbacks / concrete thread virtual slot is still not established.
- `FUN_18051d500` locks the driver registry mutex, traverses the ordered sensor registry, and for each registered sensor calls `FUN_18051b540`; when that returns nonzero it invokes the sensor object's virtual function at vptr+0x08. This identifies a periodic sensor-dispatch slot offset, not the concrete method name or table entry target.
- `FUN_18051b540` obtains a nested object pointer at sensor-relative +0x298, locks its mutex at nested+0xA0, reads a byte at nested+0x6D, then unlocks. This byte gates the virtual +0x08 dispatch. It is likely an active/ready state flag, but retain neutral naming until the owning field and writers are cross-referenced.
- The worker's queue call is a virtual method at queue vptr+0x10 with a timeout argument and output item; on success it invokes the queued callable at callable vptr+0x10. This confirms queued-task execution plus timed waiting and periodic sensor iteration. Do not confuse these queue/callable vtable slots with `SensorDriverThread` slots.
- Thread teardown remains unresolved: `fs::Thread::~Thread` at `0x18051c820` is emitted as a thunk/jump with an unrecovered target. `FUN_18051c600` releases two signal connection holders and then calls that destructor; no evidence yet proves wakeup/join ordering. Keep shutdown implementation blocked pending actual base-thread destructor target and thread-start/run dispatch.
- No source code or binary modified, no build/runtime test. Overall remains ~55%.


## Latest continuation — 2026-11-29
- Re-audited the worker and acquisition pseudocode in parts 047–048. Stream roles remain high-confidence: `FUN_18050f3e0` depth and `FUN_18050f2e0` color; they are not the current unresolved task.
- `FUN_18051d3c0` reveals the Boost.Bind callback's RTTI type: zero-argument member-function bind on `fs::SensorDriver`. Actual bound member and signal meaning remain unknown.
- Added two Ghidra evidence exporters: `analysis/ExportMsvcRttiVtables.py` and `analysis/ExportWorkerLifecycle.py`. Both are committed but neither has been run in Ghidra yet.
- Current blocker: obtain raw QWORD vtables/COL/CHD/BCA, resolve callback target thunks and prove base Thread stop/wakeup/join. Do not implement teardown before that.
- Overall planning estimate remains ~55%; native bridge implementation, Windows x64/MSVC build, FaceShift load, and hardware integration remain uncompleted.


## Latest continuation — subscription map
- Confirmed the worker constructor installs two subscriptions: driver-state +0x50 -> connection object +0x48, and driver-state +0xD0 -> connection object +0x58. Callback type is zero-argument `fs::SensorDriver` member bind; concrete member methods and signal meanings are still unresolved.
- New source functions inspected: `FUN_18051cdb0` and `FUN_18051ce20`. Next work is to recover callback thunk machine code and locate signal emitters. Keep ~55% overall; this is further reverse-engineering, not implementation or integration.


## Latest continuation — signal inventory
- Resolved types of the two worker subscriptions: both target Boost.Signals2 `signal<void()>` members in SensorDriver state, at +0x50 (first signal) and +0xD0 (fifth signal).
- State constructor also creates void() signals at +0x70/+0x90/+0xB0/+0xF0 and a string-argument signal at +0x110. Event semantics are not yet known.
- Still reverse-engineering only; overall estimate ~55%, no plugin build or runtime test.


## 2026-11-29 — Worker constructor context clarified
- `FUN_18051bf60` initializes `fs::Thread` at subobject +0x28, stores the driver pointer at +0x38, and registers two callback closures: `LAB_18051d9f0` -> state signal +0x50 / connection +0x48; `LAB_18051da00` -> state signal +0xD0 / connection +0x58.
- The constructor does not visibly start the thread. The two worker-loop candidates both show timed queue waits, queued-callable dispatch, and periodic sensor dispatch, but their concrete vtable/entry association remains unresolved.
- `FUN_18051c960` calls the Thread base destructor but does not resolve the thunk at 0x18051c820 or prove stop/join behavior.
- Next gate: execute the Ghidra exporter, capture raw thunk and destructor disassembly, and export SensorDriverThread/Thread vtables plus constructor start-call references. No code/build/runtime milestone; overall remains ~55%.


## 2026-11-29 — SensorDriver construction chain
- `FUN_18051c4c0` constructs the SensorDriver state (`0x130` bytes) and SensorDriverThread (`0x68` bytes) using `FUN_18051c1d0` and `FUN_18051bf60` respectively.
- The state constructor initializes state +0x48 to 1000; the SensorDriver construction path passes that value to the worker constructor, which stores its fourth visible argument at worker +0x40. Meaning remains provisional until raw parameter/capture flow is resolved.
- This confirms construction/layout only; no explicit worker start call or safe stop/join has been established. No implementation/build/runtime milestone; overall remains ~55%.


## 2026-11-29 — MSKinectSensorDriver signal trace refinement
- Confirmed legacy driver factory FUN_1804fee90 -> derived constructor FUN_180503a10 -> base SensorDriver constructor FUN_18051c4c0.
- FUN_180506250 is attributed to MSKinectSensorDriver.cpp:0x52, performs Kinect SDK ordinal enumeration, creates/registers the legacy sensor, and dispatches void() signal +0x50 on successful discovery.
- Periodic worker loops dispatch the distinct void() signal +0x90. Error/no-device branches dispatch string signal +0x110 with a user-facing status message.
- The second worker subscription (+0xD0) and actual callback member pointers remain unresolved. No native implementation/build/runtime milestone; estimate remains ~55%.


## 2026-11-29 — Re-audit of the Ghidra C export

- Re-fetched `fs-1_MSKinectSensorPlugin.dll.c` from main (25,498 bytes; current blob SHA recorded in TECHNICAL_LOG.md).
- Confirmed it contains type declarations and generic MSVC RTTI structure layouts, but no function bodies, raw vftable QWORD arrays, or concrete COL/CHD/BCA records.
- This is a type reference, not the missing vtable export. ABI/lifecycle gate remains open; next evidence must come from executing the committed Ghidra exporters against the original program.
- No code/build/runtime milestone. Overall planning estimate remains ~55%; original DLL and Release V1.0 untouched.


## 2026-11-29 — Legacy producer orientation cross-check

- Re-extracted `FUN_180510d40` from current `coso.pseudo.part-047`.
- New confirmed detail: both depth and color output planes are horizontally mirrored row-by-row. Depth uses `uint16 >> 3` into a float single-channel image. Color consumes four source bytes, writes three output bytes with raw permutation dst[2]=src[0], dst[1]=src[1], dst[0]=src[2], and drops source byte 3.
- This is now a required compatibility behavior for the replacement adapter unless another downstream transform is proven. Do not label original source color channel semantics or depth physical units yet.
- Calibrated registration/remapping from libfreenect2's native 512x424 depth / 1920x1080 color to the legacy configured plane dimensions remains unimplemented. No build/runtime milestone; overall remains ~55%.


## 2026-11-29 — SensorDriverThread lifecycle static analysis

- Re-read current `coso.pseudo.part-048` and confirmed SensorDriver constructs a 0x68-byte SensorDriverThread containing a Thread base at +0x28, owner pointer at +0x38 and two signal-connected callback closures stored via members +0x48/+0x58.
- Confirmed SensorDriverThread destruction releases both callback/shared-pointer members before invoking Thread destructor; SensorDriver destroys worker before its 0x130-byte state.
- Confirmed two distinct worker loop bodies (`FUN_18051d7e0`, `FUN_18051d990`) perform queue/callable processing and periodic sensor dispatch. Exact virtual slot mapping, thread launch, stop/wakeup and join semantics remain unresolved.
- No native adapter code, build, or runtime milestone. Overall remains ~55%; original DLL and Release V1.0 untouched.

## 2026-11-29 — Ghidra exporters ported to PyGhidra

- Corrected both committed analysis scripts from the legacy Jython runtime declaration to PyGhidra: analysis/ExportMsvcRttiVtables.py and analysis/ExportWorkerLifecycle.py.
- This addresses the user's Script Manager load error at the metadata/runtime-selection level. The scripts have not yet been executed in the user's Ghidra instance, so successful export is pending.
- Launch Ghidra through support\pyghidraRun.bat on Windows; simply refreshing Script Manager under a normal non-PyGhidra launch may still leave the runtime unavailable.
- Overall engineering estimate remains ~55%; this tooling fix does not count as native adapter implementation or runtime integration progress.

## 2026-11-29 — Ghidra analysis tooling ported to Java

- Added Java GhidraScript exporters for MSVC RTTI/vftable candidates and worker/thread lifecycle evidence.
- Removed the Python/PyGhidra exporter files; Python is no longer required for these two analysis tasks.
- The Java scripts are committed but still require execution in the user's installed Ghidra. This is a tooling improvement only: reverse-engineering evidence, native plugin implementation, Windows build, FaceShift load, and Kinect runtime milestones are unchanged.
- Overall planning estimate remains ~55%.


## 2026-11-29 — Java Ghidra export executed successfully

- Both Java exporters ran successfully in the user's Ghidra session and their full outputs are archived in `analysis/`.
- RTTI resolves `0x1805cd3d8` to `fs::SensorDriverThread` (base `fs::Thread`); the three vtable entries and two callback-thunk data movements are documented in `analysis/GHIDRA_EXPORT_REVIEW_2026-11-29.md`.
- Worker lifecycle is not fully resolved: exact virtual entry semantics and imported Thread destructor target still need investigation.
- Updated the worker exporter to collect the vtable +0x08 entry and a longer worker-loop disassembly. Native bridge implementation/build/hardware milestones unchanged; overall remains ~55%.


## 2026-11-29 — Focused teardown export V2 completed

- User ran `ExportThreadTeardownV2.java` successfully; output archived at `analysis/ExportThreadTeardown.txt`.
- Confirmed `SensorDriver` destructor `FUN_18051c7b0` calls worker cleanup `FUN_18051c600` and frees worker before destroying/freeing driver state.
- Confirmed worker cleanup releases connection/shared holders at +0x60 and +0x50, then invokes the `fs::Thread` base destructor thunk at `0x18051c820` on subobject +0x28.
- The thunk jumps through IAT `0x1805c9608` / `EXTERNAL:0000000e`; imported DLL/name and stop/join semantics remain unresolved.
- The derived vtable +0x08 entry `0x18051d7d0` is `RET 0`; loop body begins at `0x18051d7e0`. This corrects the earlier assumption that +0x08 directly pointed to the loop body.
- These are static reverse-engineering findings only. No native implementation, build, FaceShift load, or Kinect hardware test; overall remains ~55%.


## 2026-11-29 — Thread base/import follow-up V3 completed

- V3 export confirms `FUN_18051bf60` calls imported base constructor `Thread` through IAT `0x1805c9600` on subobject `worker+0x28`, then installs the derived `SensorDriverThread` vftable.
- `FUN_18051c820` calls imported `~Thread` through IAT `0x1805c9608`. The supplying DLL and implementation semantics remain unknown; no join/wait/stop guarantee is established.
- No explicit start call appears in the derived constructor, but the imported base constructor may perform it internally.
- `FUN_18051c840` is a shared-ownership assignment helper, not a thread shutdown routine.
- Static analysis only; no native implementation/build/runtime milestone. Overall remains ~55%.


## 2026-11-29 — Thread import owner resolved (V4/V5)

- V4/V5 Ghidra exports identify `FS-1_COMMON.DLL` as the provider for both imported `fs::Thread` methods.
- V5 resolves the exact decorated imports: constructor `??0Thread@fs@@QEAA@XZ` and virtual destructor `??1Thread@fs@@UEAA@XZ`, each with one matching external FunctionSymbol.
- This closes the provider-DLL identification question, but not the implementation/synchronization question. The actual destructor behavior (stop/wakeup/join/wait) remains unknown until the matching provider DLL is analyzed.
- Next: obtain the matching `FS-1_COMMON.DLL`, inspect Thread constructor/destructor and base vftable, then trace OS thread start and shutdown synchronization. No native adapter, build, FaceShift load, or Kinect runtime milestone; overall remains ~55%.
