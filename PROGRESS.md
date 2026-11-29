# FaceShift + Kinect v2 — Project Progress

Last updated: 2026-11-29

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
5. Native libfreenect2 adapter — experimental timestamp, pairing, plane-conversion and listener components plus portable tests exist; production acquisition worker/plugin integration is not complete.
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


## 2026-11-29 — Remap-map generation traced through packed interpolation representation

- Inspected `FUN_180526a80` → `FUN_180526df0` → `FUN_1805270c0` / `FUN_180523c70` → `FUN_180526b40` in `coso.pseudo.part-048`.
- Confirmed FaceShift generates a camera-aware per-output-pixel coordinate map using scaled camera parameters, explicit half-pixel terms, and the original camera projection/distortion model.
- The final map packs clamped 16-bit integer source coordinates and four byte-sized interpolation weights. The exact downstream consumer and compatibility with any external remap API remain unverified.
- Found three separately gated map families in `FUN_18051b5b0` at camera-record offsets +0x1a0/+0x1c0/+0x1e0, driven by parameter groups +0x90/+0xd0/+0x110. Their stream identities and connection to the MS Kinect producer are unresolved.
- No code, ABI, SDK/MSVC build, FaceShift load, or hardware milestone changed. Overall estimate remains **~55%**.


## 2026-11-29 — Exact libfreenect2 v0.2.0 data contract checked

- Checked the tagged public Frame/FrameListener API and CPU-depth, TurboJPEG-color, and listener ownership implementations.
- Verified v0.2.0 depth is 512×424 float millimetres with non-positive/NaN/Inf invalid values; color is 1920×1080 BGRX/RGBX; timestamps are uint32 ticks of approximately 0.1 ms; Frame exposes no row-stride field.
- Confirmed the CPU depth output and TurboJPEG color output are tightly packed in those specific paths, and returning false from the listener correctly leaves Frame ownership with libfreenect2.
- Other optional color/depth backends and the user's exact installed build remain unverified. No source code changed, no SDK/MSVC compile or hardware test occurred. Overall estimate remains **~55%**.


## 2026-11-29 — RGB-D conversion scaffold added

- Added `adapter/FaceShiftPlaneConverter.hpp` for float-mm depth sanitization and BGRX/RGBX-to-RGB24 conversion, plus `adapter/tests/FaceShiftPlaneConverterTests.cpp`.
- Host C++17 warnings-as-errors + ASan/UBSan smoke test passed using a local shim matching the repository's `OwnedPlane` and `PixelLayout` declarations. This is not a compile against the actual repository header or SDK.
- Converter is still ABI-independent and not connected to the listener, calibrated registration/remap, or FaceShift RGBDFrame construction.
- Overall estimate remains **~55%**. No MSVC build, FaceShift load, device enumeration, stream test, or tracking test has occurred.


## 2026-11-29 — Plugin subobject offsets recovered; pair conversion and CMake harness added

- Inspected the concrete plugin constructor and Qt qt_metacast body in coso.pseudo.part-047. Confirmed QObject view at offset 0, SensorPlugin/interface adjusted view at +0x10, and exact IID string com.faceshift.Plugin.SensorPluginInterface.
- Confirmed the plugin constructor initializes three SensorPlugin metadata strings; the 3-character middle field remains unresolved and is not assumed to be a version.
- Added adapter/FaceShiftRgbdPlanes.hpp and adapter/tests/FaceShiftRgbdPlanesTests.cpp. This conversion is transactional and deliberately allows independent depth/color dimensions; geometry remains a separate future stage.
- Added adapter/CMakeLists.txt with portable C++17 CTest targets and an optional real-header listener contract target.
- The new CMake/test targets have not yet been run. Raw vtable arrays, RTTI, exact virtual signatures, plugin build/load, and Kinect hardware validation remain outstanding. Overall estimate remains **~55%**.


## 2026-11-29 — Pair conversion test fixture corrected and smoke-tested

- The initial new pair test failed because its 8-byte row stride had only two padding bytes in the fixture. Corrected it to four padding bytes, matching the declared stride.
- Local C++17 warnings-as-errors + ASan/UBSan smoke test for converter and pair helper passed against adapter-compatible local header copies.
- This is not yet a clean checkout CMake/CTest run or a real libfreenect2 SDK/MSVC build. Overall estimate remains **~55%**.


## 2026-11-29 — Portable CMake tests exercised; Release assertion handling fixed

- Found and fixed a test-harness issue: Release mode defines NDEBUG, which would disable assert-based checks. Added /UNDEBUG (MSVC) and -UNDEBUG (GCC/Clang) to all test targets.
- Local mirror build with GCC 14.2.0 / CMake 3.31.6 succeeded; CTest passed **3/3** portable tests.
- The run used local mirror copies, not a clean checkout of the exact GitHub branch, and did not compile the libfreenect2-dependent listener target. No MSVC/SDK/hardware validation yet. Overall estimate remains **~55%**.


## 2026-11-29 — Legacy horizontal mirror recovered and implemented

- Re-read FUN_180510d40 and confirmed both depth and color destination loops write each source row from x=width-1 down to x=0. Color also reverses source channels 0 and 2; the depth loop's uint16 >>3 extraction is specific to the legacy source encoding and is not applied to libfreenect2 float-mm depth.
- Updated FaceShiftPlaneConverter to mirror both depth and color horizontally; no vertical flip is applied.
- Updated tests and re-ran the local CMake mirror: **3/3 portable tests passed** under GCC 14.2.0 / CMake 3.31.6.
- Exact branch clean-checkout build, SDK/MSVC listener test, color-format capture validation, ABI, and hardware remain outstanding. Overall estimate remains **~55%**.


## 2026-11-29 — Listener SDK compile/link test split corrected

- Verified the v0.2.0 Frame declaration and constructor in frame_listener.hpp. Since Frame constructor/destructor are out-of-line, the listener test needs the actual libfreenect2 library to link and run.
- Updated CMake: include directory alone enables a compile-only OBJECT target; include directory plus library enables the runnable listener CTest.
- Portable local CMake mirror still passes 3/3 tests. SDK-specific compile/link validation remains pending.


## 2026-11-29 — Source artifact limitation recorded

- The requested standalone fs-1_MSKinectSensorPlugin.dll.c and original DLL are not present at the repository root on the research branch; the available evidence is the split coso.pseudo.part-NNN exports.
- Raw .rdata vtable arrays therefore remain unavailable from the current repository files. No estimate change.


## 2026-11-29 — RGBDFrame construction path and calibration payloads identified

- Traced FUN_180510d40 beyond pixel copying: it allocates a new fs::RGBDFrame, sets metadata/timestamp, attaches two CameraParameters<float> payloads, then attaches depth and color Image objects.
- Depth Image is float x1, allocated as width*height*sizeof(float); color Image is uint8 x3, allocated as width*height*3. Both allocations are 16-byte aligned and tightly contiguous.
- Depth and color dimensions come from separate sensor-state fields (+0x98/+0x9C vs +0x10/+0x14); they are not forced to match in this function.
- Two camera-parameter blocks are copied from sensor-state offsets +0x08 and +0x90. Their exact semantic association/field meanings remain unproven, but their presence shows that image planes alone are not the complete FaceShift frame contract.
- No geometric registration/remap is visible in this publication path. Current adapter remains a plane conversion layer, not yet a full RGBDFrame producer.
- No code change or new test in this step. Overall estimate remains **~55%**: the frame data contract is better understood, but calibration interpretation, ABI/vtables, SDK build, plugin load and hardware validation remain blockers.


## 2026-11-29 — Camera parameter scaling operation partially understood

- Found FUN_1805266c0: it scales integer fields +0x08/+0x0C with nearest-integer rounding, scales floats +0x10/+0x20 directly, and scales +0x18/+0x24 with a half-pixel coordinate correction.
- This strongly suggests dimensions, focal lengths and principal-point coordinates, but those names remain hypotheses until getter/call-site evidence confirms them.
- Confirmed two distinct copy shapes: FUN_18050b000 copies 23 scalar words through +0x60; FUN_18050b320 copies 32 through +0x84. Do not merge them into one guessed struct.
- No code change. Overall estimate remains **~55%**; calibration schema and full RGBDFrame ABI are still unresolved.


## 2026-11-29 — Camera projection/extrinsic layout decoded

- FUN_180525dd0 proves CameraParameters contains a 3x4 affine transform at +0x34..+0x60 followed by perspective normalization, then a 2x3 projection matrix at +0x10..+0x24 to produce image coordinates.
- FUN_1805266c0 scales +0x10/+0x20 and half-pixel-adjusts +0x18/+0x24, strongly indicating focal terms and principal-point terms. +0x14/+0x1C are cross-axis projection coefficients.
- +0x08/+0x0C behave as image extents. Three floats at +0x28..+0x30 remain unknown; no unsupported distortion assumption.
- This materially narrows the calibration format, but full field semantics, mapping to libfreenect2 calibration, plugin ABI and runtime validation remain outstanding. Overall estimate remains **~55%**.


## 2026-11-29 — Lens distortion/remap pipeline recovered

- FUN_180525d90 performs pixel-to-normalized conversion using focal/principal-point fields.
- FUN_180523ce0 applies rational radial plus tangential lens distortion from eight coefficients at +0x68..+0x84.
- FUN_180525d50 projects normalized coordinates back to pixels. FUN_180523c70 composes these operations.
- FUN_180526df0 evaluates this composition over every pixel of a 2D grid to build a remap table. Faceshift therefore has an explicit lens-distortion remap stage; our adapter must preserve calibration and should not assume raw color/depth buffers are already rectified.
- The model matches rational Brown-Conrady structure. The cross-term multiplier is still an unresolved binary constant, and stream/coordinate-frame semantics are not fully identified.
- Major reverse-engineering progress, but no adapter code or runtime validation yet. Overall estimate remains **~55%**.


## 2026-11-29 — Bilinear remap-table format recovered

- FUN_180526a80 composes the distortion-coordinate grid with FUN_180526b40 to create a compact remap table.
- Each pixel entry is 8 bytes: int16 source x, int16 source y, then four uint8 bilinear weights for the 2x2 neighborhood.
- Coordinates are clamped to the valid 2x2 sampling range; fractional weights are quantized and corrected to sum to 128.
- This confirms Faceshift's calibrated remap is a real bilinear resampling stage. The scale constant and exact stream association still need proof. No adapter code changed; overall estimate remains **~55%**.


## 2026-11-29 — Three remap-generation call sites identified

- FUN_18051b5b0 contains all three external calls to FUN_180526a80 found in part-048.
- For each 0x210-byte camera record, the remap outputs are stored at +0x1A0, +0x1C0, and +0x1E0. Their camera-parameter inputs originate from blocks beginning at +0x08, +0x90, and +0x118.
- Three independent parameter/state values are passed into the remap-grid builder, and three flag bits gate generation. This establishes three separately configurable remap paths, but not their semantic stream labels.
- Overall estimate remains **~55%**. This is reverse-engineering progress; production adapter implementation, plugin ABI, complete calibration mapping, and runtime/hardware validation remain outstanding.


## 2026-11-29 — Remap storage ownership and record layout confirmed

- The 0x210-byte camera record owns three vector-like remap objects beginning at +0x1A0, +0x1C0, and +0x1E0. Their data pointers are at +0x1A8, +0x1C8, and +0x1E8; the record destructor frees all three buffers.
- Each remap object stores grid width/height and an allocated width×height array of 8-byte entries (int16 x, int16 y, four uint8 weights).
- This confirms the storage and lifetime model, but not which camera stream each of the three paths represents or where the tables are consumed. Overall estimate remains **~55%**.


## 2026-11-29 — Remap vector allocation semantics verified

- FUN_180526fb0 confirms an 8-byte element stride, standard begin/end/capacity pointers, and roughly 1.5× capacity growth. The destructor frees the data pointer in each of the three remap members.
- No direct readers of the three data-pointer offsets were found in the two available pseudo parts. Consumer tracing is now the main reverse-engineering gap for this subsystem. Overall estimate remains **~55%**.


## 2026-11-29 — Three remap paths' calibration-copy modes distinguished

- The first path can use either a full CameraParameters copy or a short copy that zeros distortion fields +0x68..+0x84. The second and third paths similarly choose between full copies and the short zero-distortion form.
- Enable bits in the function argument are confirmed: bit 0 / bit 1 / bit 2 independently gate remap paths 1 / 2 / 3. Separate state checks control the copy mode.
- Stream identities and downstream map readers remain unknown. Overall estimate stays **~55%**.


- New reverse-engineering result: the three synchronized 32-bit values at sensor offsets `+0x90/+0xD0/+0x110` are float camera scale factors. They are applied by `FUN_1805266c0` to focal lengths, principal points, and image dimensions (with half-pixel correction and integer rounding). The paired byte-valued settings at `+0x150/+0x170/+0x190` are boolean-like controls. Overall estimate remains **~55%**.


## 2026-11-29 — Branch reconciliation checkpoint
- The research branch synchronizer now uses the strict `delta >= max_delta` rejection predicate, consistent with recovered FaceShift behavior; an equality-boundary regression test was added.
- These changes are committed, but compilation and CTest execution are still pending. This is not a runtime or integration milestone.
- Current overall planning estimate remains **~55%**. Native plugin implementation/build and FaceShift runtime integration remain unverified.


## 2026-11-29 — Portable adapter CI milestone
- Added a GitHub Actions clean-checkout build/test workflow on the research branch.
- Fixed two issues exposed by actual CI: a literal escaped newline in an RGB-D fixture and an extreme-timestamp test that contradicted the strict `delta < max_delta` boundary.
- Latest clean CI commit `6bbe8f1565f54ffb9aa58c9e38795317bc607e6d` built all portable targets with warnings-as-errors and passed **3/3 CTest tests** using GCC 15.2.0.
- This is a verified portable-host test milestone only. SDK listener compilation, Windows/MSVC build, plugin ABI/load, and Kinect streaming remain unverified. Overall estimate remains **~55%**.


## 2026-11-29 — Expanded portable converter tests
- Added explicit +Inf, -Inf, and negative-zero depth normalization regression coverage.
- Latest clean CI on commit `02a76a197357659522c5540845cda9505fd52ed8` passed **3/3** portable CTest tests after a clean configure and warnings-as-errors build.
- CI now filters push events to adapter/workflow changes. SDK listener, Windows plugin, FaceShift load, and Kinect runtime remain unverified; overall estimate stays **~55%**.


## 2026-11-29 — libfreenect2 v0.2.0 source contract audit
- Upstream tagged source confirms listener ownership semantics, Frame metadata/formats, timestamp units, depth invalid-value semantics, and absence of a row-stride field. Stock Frame storage is allocated as one width×height×bytes-per-pixel buffer with alignment.
- Upstream Registration is a separate 512x424 depth-centric mapping path; it is not yet proven equivalent to FaceShift's recovered camera remap.
- This is source-level confirmation only; local SDK compilation and hardware runtime checks remain outstanding. Overall estimate remains **~55%**.


## Adapter regression update — 2026-11-29
- Added a dedicated timestamp unwrap regression for 32-bit wraparound and delayed callback ordering across the shared color/depth clock; wired it into the portable CMake/CTest suite.
- Commits: `03eb5e9d1eb5ecb3a8d11e2251be45b0019df23b` and `80b529277dbf3c768eabad5975e55b8a9e6c2e2b`.
- Status pending the corresponding GitHub Actions run. Existing three portable adapter test targets remain distinct from the optional libfreenect2 SDK listener compile/test.
- No change to the overall planning estimate: approximately **55%**. This regression improves adapter confidence but does not advance plugin ABI implementation, FaceShift loading, Kinect runtime integration, or tracking milestones.


## CI result — 2026-11-29
- Portable adapter CI run `46266414816` passed **4/4** CTest targets, including timestamp wraparound and delayed callback ordering. This is verified by the GitHub Actions job log.
- Added a second CI job to compile the listener adapter/test translation unit against the exact upstream libfreenect2 v0.2.0 public header. Run `46266516772` was queued at the time of this update; result still pending.
- No plugin binary, FaceShift loader test, or Kinect device integration test has been produced. Overall planning estimate remains **~55%**.


## libfreenect2 public-header compatibility — 2026-11-29
- GitHub Actions run `46266584011` passed the new compile-only job against upstream `OpenKinect/libfreenect2@v0.2.0` public `frame_listener.hpp`; portable suite also passed in the same run.
- Confirmed at compile time: listener inheritance/callback signature, `Frame::Type`, `Frame::Format`, status/timestamp fields, and the test translation unit are compatible with that header revision.
- Not verified: link against the actual SDK library, run the listener test executable, actual Kinect callback timing/storage, Windows/MSVC build, FaceShift loader ABI, or tracking.
- Overall estimate remains **~55%**; no integration milestone was crossed.


## Reverse-engineering update — 2026-11-29
- Recovered additional `MSKinectSensorDriver`/base `SensorDriver` object-layout evidence from constructor and destructor pseudocode: base-owned configuration pointer at `+0x08), worker at `+0x10), derived extra member at `+0x18); worker's embedded Thread begins at `+0x28).
- This narrows the lifecycle investigation but does not yet identify virtual slot indices, the sensor's full vtable, or the FaceShift frame-consumer ABI. No percentage increase: global estimate remains **~55%**.


## 2026-11-29 — SensorDriverThread signal wiring recovered
- Refined the worker layout: worker +0x48 and +0x58 are connection-like objects subscribed to two Boost.Signals2 signals in the driver's config at +0x50 and +0xD0. Their event semantics remain unknown.
- The driver's 0x130 config object contains a blocking queue, mutex, several signals, and a string-argument signal. Worker teardown releases both connections and invokes the embedded fs::Thread destructor, but the destructor's actual stop/join behavior is unresolved.
- Repository inspection found no raw .rdata vtable dump or PE image in the active branch, so exact virtual slots remain blocked on Ghidra data export.
- No plugin binary, FaceShift load, Kinect runtime, or tracking milestone has been achieved. Overall estimate remains **~55%**.


## 2026-11-29 — Legacy device discovery routine mapped
- FUN_180506250 now establishes the legacy driver's enumeration sequence: count via Ordinal_5, indexed device lookup via Ordinal_6, then device-vtable calls at byte offsets +0xD0 and +0x10. A successful object is wrapped and registered through FUN_18050f680 / FUN_18051b490.
- The driver's derived +0x18 member is used as the device-holder output for enumeration. Exact SDK import names, ownership, and vtable method semantics remain unresolved.
- This is useful for reconstructing the FaceShift sensor-registration path, but it is still the legacy Microsoft Kinect SDK implementation, not the replacement libfreenect2 backend.
- No native plugin build/load, FaceShift enumeration, or hardware tracking milestone. Overall estimate remains **~55%**.


## 2026-11-29 — Legacy sensor wrapper and stream startup mapped
- Recovered fs::MSKinectSensor construction (0x2A8 bytes) and its nested 0x68-byte acquisition state at +0x2A0. The default mode value 2 maps to 640x480 and allocates separate 16-bit and 32-bit pixel buffers; other modes map to 80x60, 320x240 and 1280x960.
- Mapped legacy start/stop sequence: device calls at vtable byte offsets +0x18, +0x30 (two stream selectors), +0x38; stop uses +0x20 and closes two event handles. These are legacy SDK operations, not libfreenect2 API calls.
- FUN_180510d40 confirms conversion of 16-bit depth samples with >>3 to float and 4-byte color pixels to 3-byte output with first/third byte swap before FaceShift frame publishing. Exact downstream frame ABI remains open.
- No native plugin build/load or hardware milestone. Global estimate remains **~55%**.


## 2026-11-29 — FaceShift image-queue consumer path identified
- Traced the tail of legacy frame processing: FUN_180510d40 calls FUN_18051a3a0 with the sensor/frame-side shared object and flags value 3.
- FUN_18051a3a0 performs per-sensor identity/timestamp handling, uses GlobalClockSynchronizer, consults stream/configuration methods, applies stream-specific helpers, and ultimately retrieves the image queue at config +0x28 and calls its virtual +0x08 enqueue method with a shared object.
- This establishes the FaceShift-facing integration target beyond FrameListener and plane conversion. The exact sensor vtable and queued object/RGBDFrame ABI are still unresolved.
- No native plugin build/load or Kinect hardware milestone. Overall estimate remains **~55%**.


## 2026-11-29 — Higher-level frame grouping distinguished from RGB-D pairing
- FUN_18051a3a0's image-queue path uses a shared queue object and invokes its +0x08 method with a shared frame-side object; a batch counter triggers a bound fs::Sensor callback through FUN_18051b190.
- FUN_180522f80 performs a separate higher-level matching/grouping operation: it checks sensor stream-availability methods and compares timestamp-like values from sensor vtable +0xA8 against a configured tolerance. It is not the same operation as pairing Kinect v2 color and depth callbacks.
- Architectural implication: keep the adapter's per-device color/depth pairing separate from FaceShift's multi-sensor/frame grouping layer.
- Exact queue payload, sensor vtable and scheduler behavior remain unresolved. Overall estimate stays **~55%**.


## 2026-11-29 — FrameCombiner structure recovered further
- Identified FrameCombiner.cpp from its embedded source diagnostic. Constructor initializes four ring/deque-like containers, a queue pruning threshold of 5 at +0xC0, a caller-supplied float timestamp tolerance at +0xC4, and a mutex at +0xC8.
- Per-queue insertion rejects non-increasing timestamps using sensor/frame virtual +0xA8. The combiner uses three stream-presence bits (1, 2, 4), three per-stream histories and a combined queue; it matches candidate frames within the configured tolerance and prunes old queue entries above the threshold.
- FUN_18051b190 builds an fs::Sensor callback and FUN_18051b000 forwards it through an executor-like virtual +0x18 interface. Actual dispatch thread semantics remain unproven.
- Stream names, queued frame type and combined queue consumer remain unresolved. Global estimate remains **~55%**.


## 2026-11-29 — Stream mask and queue topology clarified
- The three FrameCombiner mask bits originate from three locked bool settings at sensor offsets +0x30, +0x50 and +0x70, contributing values 1, 2 and 4. Their semantic stream names remain unknown.
- Distinguished per-sensor FrameCombiner instances (array stride 0x210, base +0x200) from the downstream image queue at context +0x28. Sensor callbacks are dispatched through a separate executor-like object at context +0x18 after the downstream queue reaches its batch count.
- This prevents conflating stream combination, image delivery, and callback notification in the future native plugin architecture. Global estimate remains **~55%**.


## 2026-11-29 — FrameCombiner construction path and tolerance source narrowed
- Connected legacy sensor startup FUN_18050f000 to FUN_180517a50, then to shared fs::FrameCombiner construction through FUN_180515830 / FUN_180522520 / FUN_180522570.
- Confirmed that the 32-bit value passed from startup is stored at combiner +0xC4 and consumed as a float timestamp tolerance by FUN_180522f80. Its source is global data DAT_1805cbb80; the numerical value and time unit remain unresolved.
- Confirmed FUN_180522dc0 inserts a shared-pointer copy into the ring/deque queue and increments the queue element count. This is evidence about internal ownership, not a complete queue-pop/eviction model.
- No native plugin build, FaceShift load, Kinect hardware test, or tracking milestone. Overall estimate remains **~55%**.


## 2026-11-29 — Combined FrameCombiner queue consumer mapped
- Recovered the consumer loop in FUN_18051a3a0: it drains combined items from each per-sensor FrameCombiner, forwards each shared payload into the separate downstream image queue, increments the batch counter, and dispatches the Sensor callback when the batch threshold is reached.
- FUN_180522c60 copies the combined queue's front shared pointer and calls FUN_180522d40 to pop/release that slot while retaining the output reference. This establishes FIFO-like combined-queue delivery and distinguishes it from per-stream candidate history.
- Exact dynamic payload type and per-stream history eviction semantics remain open. No native plugin build/load or hardware milestone; global estimate remains **~55%**.


## 2026-11-29 — Candidate matching behavior clarified
- `FUN_180522f80` checks requested stream-presence predicates and directly queues a complete frame when all requested streams are present. Otherwise it searches per-stream histories and selects the nearest eligible timestamp candidate, merges the missing payload, and queues the combined frame.
- The combiner timestamp comes from a frame virtual returning `double` at byte offset +0xA8. `Sensor.cpp` pairs it with a second clock value from +0xE0 through `GlobalClockSynchronizer::add_time_sample`; this reinforces that the native adapter must respect FaceShift's timestamp domain rather than compare raw Kinect timestamps blindly.
- Candidate-search constants `DAT_1805cbbe0` and `DAT_1805ce508`, and tolerance source `DAT_1805cbb80`, still require raw data decoding. Stream names remain unassigned.
- No plugin build/load/device test. Global estimate remains **~55%**.
