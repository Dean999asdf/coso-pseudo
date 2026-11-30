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


## 2026-11-29 — Synchronizer regression tests extended
- Added test-source coverage for repeated mismatch/reacquisition in both stream timestamp orderings and for rejecting stale per-stream publications.
- Test changes are committed in `dbdc92c8a0619da312908ab9e11961cb22200669`; corresponding evidence and limitations are recorded in `TECHNICAL_LOG.md` and `NEXT_STEPS.md`.
- These tests were not executed in this session. No native plugin implementation, MSVC build, FaceShift load, or Kinect integration test is claimed.
- Global planning estimate remains **~55%**; ABI/vtable reconstruction and native implementation remain the critical path.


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


## 2026-11-29 — Helper teardown routine identified
- Located `FUN_18050bd20`, which frees the helper's +0x30 and +0x38 allocations and then deletes the helper object; these offsets match the two buffers allocated by `FUN_18050b880`.
- Caller/xref and exact sensor shutdown ordering remain unverified. See `TECHNICAL_LOG.md` and `NEXT_STEPS.md` for the evidence and follow-up.
- The new legacy mode/byte-size adapter helper and its standalone C++17 tests are committed; local sanitizer-enabled compile/run passed. No native FaceShift plugin build or device integration is claimed.
- Global planning estimate remains **~55%**.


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


## 2026-11-29 — Implementation pivot: acquisition layer added

- Consolidated the experimental RGB-D conversion work from `research/remap-grid-followup-2026-11-29` into the active `work/2026-11-29-remap-sync` branch. The original `main`, original MS Kinect DLL/evidence, and Release V1.0 were not changed.
- Added `adapter/Libfreenect2Capture.hpp`: RAII ownership for libfreenect2 context/device, Color+Depth multi-frame listener, device start/stop/close, frame validation/copy, timestamp unwrapping, and strict timestamp-pairing through the existing synchronizer.
- Added `FaceShiftPlaneConverter.hpp` and `FaceShiftRgbdPlanes.hpp`: independent source-resolution float-depth and RGB24 output planes, legacy horizontal mirroring, BGRX/RGBX channel handling, and invalid depth normalization. This stage deliberately does not resize or register color/depth.
- Added a CMake/CTest harness and conversion/timestamp tests; added an optional compile-only probe for the installed libfreenect2 headers.
- Reverse-engineering evidence consolidated from `analysis/v17.txt`, `analysis/V18.txt`, and `analysis/v19.txt`: two independent event-backed stream callbacks feed helper buffers; the coordinator requires both ready flags and a strict timestamp delta; the frame builder converts depth and color and calls the existing FaceShift processing path. Stream identity and exact timestamp units/threshold remain unresolved.
- **Verification status:** source files were committed, but no local C++ build, SDK compile, Kinect runtime test, FaceShift load test, or native plugin build has been performed in this environment. Do not describe this as a working plugin.
- The caller must provide the timestamp threshold in libfreenect2 v0.2.0 timestamp ticks; it is intentionally not guessed. Registration/remapping and FaceShift Qt ABI remain separate outstanding stages.



### Automated unit-test validation — 2026-11-29

- GitHub Actions run **46328729785** for commit `3ed9d22e9c9b9c08fc3ab36637b227f6c6f55ffd` completed successfully on both `windows-latest` and `ubuntu-latest`. CMake configure, build, and CTest all passed on both platforms.
- This validates the pure synchronizer, timestamp-unwrapper, and pixel/plane conversion tests. It does **not** compile the optional libfreenect2-dependent capture header because no SDK include directory was supplied to CI, and it does not validate Kinect hardware, registration, or FaceShift loading.


### Stream callback mapping correction — 2026-11-29

- Cross-function dataflow now resolves the two acquisition callbacks: `FUN_18050f2e0` → helper `+0x38` → four-byte color conversion, so it is the color callback; `FUN_18050f3e0` → helper `+0x30` → 16-bit depth conversion, so it is the depth callback. Confidence: high from the copy destinations and the consumer's per-pixel operations.
- The numeric device stream arguments used at setup are not independently decoded and are not assigned names from this mapping.

## 2026-11-29 — Windows SDK compile path prepared

- Added `adapter/validate-libfreenect2.ps1` so the installed libfreenect2 headers can be checked on Windows without Python or another Ghidra export.
- Added the command and its limits to `adapter/README.md`. The script compiles the `libfreenect2_capture_compile` object target only; it does not link the library, open the Kinect, or load FaceShift.
- Cross-checked the adapter's API calls against upstream libfreenect2 v0.2.0 source commit `83f88b4`: the listener/device methods and frame fields used by the adapter exist in that release. The v0.2.0 header describes timestamp ticks as roughly or exactly 0.1 ms.
- This is source-level API verification, not proof that the user's installed SDK headers compile. The PowerShell probe is the next actual compile gate.
- No hardware, registration, FaceShift ABI, or plugin-load milestone is claimed. `main` and Release V1.0 remain untouched.

## 2026-11-29 — User Windows SDK compile and unit-test validation

- User successfully ran `adapter/validate-libfreenect2.ps1` from the cloned work branch against `C:\KinectDev\libfreenect2`.
- The probe detected public headers at `include` and generated config headers under the SDK `build` root, then compiled `Libfreenect2Capture.hpp` with Visual Studio 18 / MSVC 19.51.
- User built all four adapter test executables and CTest reported **4/4 passed**: frame-pair synchronizer, timestamp unwrapper, FaceShift plane converter, and paired RGB-D planes.
- User inventory confirms `freenect2.lib` at `build\lib\Release`, and runtime DLLs including `freenect2.dll`, `libusb-1.0.dll`, and `turbojpeg.dll` at `build\bin\Release`.
- Added an optional linked hardware probe target and source. It uses libfreenect2's direct Color+Depth listener rather than the experimental synchronizer, so it can measure raw pair timestamp deltas without guessing the FaceShift threshold.
- **Not yet verified:** linked executable build, Kinect enumeration/open, live frames, registration, or FaceShift plugin loading. The four passing tests and SDK header compile are not hardware validation.


## 2026-11-29 — Sustained Kinect v2 capture verified

- User ran the linked `libfreenect2_device_probe` against physical Kinect v2 serial `007406443747` for 600 paired maps.
- Device open/start/stop/close succeeded. All 600 maps contained Color+Depth; both statuses were 0; 0 incomplete maps; 0 listener timeouts.
- Runtime formats: Depth 512x424 Float (4 Bpp); Color 1920x1080 BGRX (4 Bpp).
- Elapsed 40.616 s; probe-consumed rate 14.77 pairs/s. Color-vs-depth timestamp delta min/mean/max 179/179.67/180 ticks (~17.9–18.0 ms).
- Startup log contained an RGB packet-size/sequence warning and two depth packet-loss notices; no later parser warnings were shown. Do not claim lossless transport.
- Cadence caveat: displayed per-pair timestamps advance about 533–534 ticks (~53 ms), which does not match the wall-clock consumed rate. Probe telemetry needs consecutive-frame timestamp-gap statistics before inferring sensor cadence or skipped frames.
- New report: `reports/2026-11-29-kinect-v2-sustained-capture.md`.
- Milestone is sustained live acquisition only. Registration, FaceShift calibration compatibility, plugin ABI/load, and tracking remain unverified.


### Registration diagnostic added — 2026-11-29

- Added `adapter/tests/Libfreenect2RegistrationProbe.cpp` and optional CMake target `libfreenect2_registration_probe`, enabled by the same explicit SDK include/import-library paths as the live capture probe.
- The diagnostic constructs `libfreenect2::Registration` from the device's factory IR and color camera parameters after device start, then maps each live Color+Depth pair to undistorted 512x424 depth and registered 512x424 color outputs.
- It reports output dimensions/formats, valid/invalid depth pixel counts, depth range, nonzero registered-color pixels, and a checksum. It does not modify the existing raw capture path or claim FaceShift calibration compatibility.
- README now contains Windows build/run commands. **Source added only; not yet compiled or run on the user's machine.**


## 2026-11-29 — Registration diagnostic compiled and run on physical Kinect v2

- User successfully reconfigured CMake, built `libfreenect2_registration_probe` with Visual Studio 18 / MSVC 19.51, and ran it for 120 paired frames against Kinect v2 serial `007406443747`.
- Device enumeration, open/start, registration processing, stop/close all completed. **120/120 pairs processed; 0 listener timeouts.**
- Runtime inputs matched the earlier capture probe: Depth 512x424 Float millimeters; Color 1920x1080 BGRX/RGBX.
- Outputs: undistorted depth 512x424 Float, 4 Bpp; registered color 512x424 BGRX, 4 Bpp. This confirms the libfreenect2 factory-parameter Registration API executes on the user's actual SDK and Kinect.
- Across 120 outputs: 23,787,150 valid depth pixels and 2,263,410 invalid depth pixels (mean 198,226 valid / 18,862 invalid per frame); observed depth range 508.849–4,486.64 mm. Registered color had 20,218,591 nonzero pixels in aggregate (mean ~168,488 per frame); checksum `6460199373183031660`.
- Startup/parser warnings remain: one RGB packet-size/sequence mismatch and depth packet-loss notices (1 and 3 packets in the shown log). They did not stop the run, but packet-perfect transport is not established.
- **Scope limit:** this validates execution and nonempty output from libfreenect2 Registration with factory camera parameters only. It does not prove geometric/calibration compatibility with FaceShift, exact pixel alignment, original depth scaling equivalence, or plugin integration. No plugin ABI/load or facial tracking test has occurred.
- Detailed output supplied in the project conversation on 2026-11-29; next engineering step is to compare the registration coordinate/calibration contract with the original FaceShift Kinect geometry path before integrating it.


## 2026-11-29 — 600-pair timestamp-gap telemetry completed on physical Kinect v2

- User rebuilt the updated adapter/tests/Libfreenect2DeviceProbe.cpp successfully and ran 600 paired frames against Kinect v2 serial 007406443747.
- **600 valid pairs; 0 nonzero-status pairs; 0 incomplete frame maps; 0 wait timeouts.** Wall-clock elapsed: 40.706 s; observed listener pair rate: 14.74 pairs/s.
- Within-pair Color-vs-Depth timestamp delta: min/mean/max = 179 / 179.67 / 180 ticks.
- Color consecutive received-frame gaps: min/mean/max = 533 / 534.22 / 1067 ticks; 599 samples. Histogram: 533 ticks = 399, 534 ticks = 199, 1067 ticks = 1.
- Depth consecutive received-frame gaps: identical values and histogram.
- libfreenect2 v0.2.0 timestamp unit is documented approximately 0.1 ms/tick. Thus the common 533/534 gaps are about 53.3–53.4 ms; the single 1067 gap is about 106.7 ms.
- Timestamp range from first to last sampled pair: depth 1,389,508 to 1,709,508 = 320,000 ticks (~32.0 s); wall-clock capture took 40.706 s. This ~8.7 s difference is a meaningful observation, but not yet a proven queue-latency measurement because timestamps and wall clock are not tied to a shared clock origin and listener buffering behavior has not been characterized.
- Log showed one RGB packet-size/sequence mismatch at startup. No depth packet-loss warnings appeared in this run. Parser silence is not proof of lossless USB transport.
- **Interpretation:** both streams' listener-delivered timestamp gaps are extremely consistent around 53.3 ms, with one roughly doubled gap. The listener delivered 600 pairs at only 14.74 pairs/s wall-clock. This establishes the cadence of the pairs observed by this probe, not the Kinect's native sensor cadence or an exact frame-drop count. The identical Color/Depth gap distributions and stable within-pair delta are useful evidence of synchronized paired delivery.
- Detailed report: reports/2026-11-29-kinect-v2-timestamp-gaps.md.


## 2026-11-29 — Host-arrival telemetry added

- Extended `adapter/tests/Libfreenect2DeviceProbe.cpp` to timestamp each successful paired `waitForNewFrame` return immediately with `std::chrono::steady_clock`.
- The summary now reports host pair-arrival span and min/mean/max inter-arrival intervals, independently from Color/Depth device timestamp gaps and within-pair skew.
- Source change committed, but it has **not yet been compiled or run on the user's Windows machine**. The next action is a targeted rebuild and a 600-pair capture; inspect compiler output before running.
- This measures when the paired listener makes a map available to the consumer. It does not directly expose USB packet arrival, sensor exposure time, or internal queue depth.
\n\n## 2026-11-29 — Timestamp clock scale reconciled with host arrivals\n\n- User completed the 600-pair host-arrival probe on physical Kinect v2 serial `007406443747`: 600 valid pairs, 0 bad-status pairs, 0 incomplete maps, 0 timeouts; elapsed 40.681 s; first-to-last host-arrival span 40,000.20 ms; mean host inter-arrival 66.78 ms.\n- Color and Depth timestamp gaps were identical: mean 534.22 ticks. The within-pair delta remained 179–180 ticks.\n- The v0.2.0 header comment says approximately 0.1 ms/tick, but this is too imprecise for conversion. Current upstream libfreenect2 documentation specifies 0.125 ms/tick and describes 533 ticks as a typical 15 Hz interval. Empirical cross-check: 534.22 × 0.125 ms = 66.7775 ms, matching the measured 66.78 ms host interval; 320,000 ticks × 0.125 ms = 40,000 ms, matching the 40,000.20 ms host span.\n- **Correction:** the earlier apparent 8.7-second mismatch was a timestamp-unit conversion error, not evidence of a queue backlog. The timestamp cadence and host delivery cadence agree at approximately 15 pairs/s. Do not use 0.1 ms as an exact conversion. Keep thresholds expressed in raw device ticks.\n- The single 1067-tick gap in the earlier 600-pair run remains a received-frame gap worth monitoring; this dataset does not establish native sensor cadence or exact dropped-frame counts.\n- Detailed host timing report updated. Next priority returns to FaceShift geometry/calibration analysis, not more capture timing instrumentation.\n