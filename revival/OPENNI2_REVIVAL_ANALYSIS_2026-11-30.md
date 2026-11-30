# OpenNI2 revival — análisis inicial del driver FaceShift/Kinect v2

Fecha: 2026-11-30  
Rama: `work/2026-11-30-openni2-revival`  
Base: `main` en `e52bcd6ef3219899040b738128369ec402982057`

## Alcance y preservación

Se inspeccionó el paquete subido a `revival/`. No se modificó ni recompiló ningún DLL. Los binarios originales deben conservarse intactos; cualquier prueba futura debe hacerse sobre copias.

Paquete actualmente presente:

| Archivo | Tamaño | SHA-1 del blob Git |
|---|---:|---|
| `freenect2-openni2.dll` | 104,448 B | `20f2880386b6bf51ca71b778f3e4c32c7480d244` |
| `freenect2.dll` | 172,544 B | `2faef856a03f4285902e9e87a3d25c9586de455e` |
| `libusb-1.0.dll` | 166,400 B | `539b5d070a8f13219d9b2fc3cfad0ecba5609855` |
| `turbojpeg.dll` | 1,090,560 B | `a1cb3384f9b2d906a2813340d4807ed162e0cb86` |

Dependencias observadas en el PE del driver: `freenect2.dll`, runtime MSVC y API-set de Windows. `freenect2.dll` importa `libusb-1.0.dll` y `turbojpeg.dll`. La presencia de cadenas UsbDk en libusb no demuestra por sí sola que UsbDk sea el backend activo en runtime.

## Qué es realmente el driver

Las cadenas del binario `freenect2-openni2.dll` identifican un driver OpenNI2 de libfreenect2, no un `PS1080.dll` original modificado. El binario incluye las cadenas `Freenect2Driver`, `PS1080`, `freenect2`, el esquema URI `freenect2://`, y mensajes de depuración asociados a `DeviceDriver.cpp`, `DepthStream.cpp` y `ColorStream.cpp`.

La palabra `PS1080` por sí sola no prueba que se haya reemplazado el DLL original de PrimeSense. La hipótesis más sólida es que el driver de libfreenect2 se hizo pasar por un dispositivo compatible/esperado por FaceShift/OpenNI. Falta recuperar la configuración exacta de instalación y el nombre/ruta del DLL que FaceShift cargaba.

## Fuente de referencia y correspondencia

Se revisó la fuente pública de libfreenect2 tag `v0.2.0`:
- https://github.com/OpenKinect/libfreenect2/tree/v0.2.0/src/openni2
- https://github.com/OpenKinect/libfreenect2/blob/v0.2.0/src/openni2/DeviceDriver.cpp
- https://github.com/OpenKinect/libfreenect2/blob/v0.2.0/src/openni2/VideoStream.cpp
- https://github.com/OpenKinect/libfreenect2/blob/v0.2.0/src/frame_listener_impl.cpp

La estructura y los mensajes coinciden con las cadenas del DLL, pero **no se ha demostrado que el código público v0.2.0 sea byte-a-byte o línea-a-línea el código exacto usado para compilar el binario de revival**. Las cadenas de depuración adicionales indican que hubo modificaciones locales.

## Hallazgo prioritario: el listener espera tres streams, no dos

En la implementación de referencia v0.2.0, `DeviceImpl` crea:

```cpp
listener(libfreenect2::Frame::Depth |
         libfreenect2::Frame::Ir |
         libfreenect2::Frame::Color)
```

Y el hilo de captura hace `listener.waitForNewFrame(frames)`. La implementación de `SyncMultiFrameListener` solo considera que hay un conjunto listo cuando:

```cpp
ready_frame_types_ == subscribed_frame_types_
```

Por tanto, exige recibir IR + Depth + Color antes de entregar el lote. Luego `DeviceImpl::run()` recorre las tres streams y llama `buildFrame()` para cada una. Esto puede hacer que la tasa de salida de color/profundidad quede limitada por la stream más lenta, aunque FaceShift no consuma IR. No demuestra por sí solo la causa de los 10 FPS, pero es el primer cuello de botella estructural que conviene aislar.

La misma implementación bloquea la aceptación de nuevos frames mientras el lote anterior no haya sido liberado (`current_frame_released_`). Durante ese tiempo, `onNewFrame()` rechaza frames nuevos. Esto funciona como backpressure/drop de frames, pero significa que cualquier demora en `buildFrame()` o en el callback de OpenNI también reduce la cadencia efectiva.

### Prueba A/B prioritaria

En una copia de trabajo del driver:
1. Cambiar la máscara del listener para suscribirse solo a `Depth | Color`.
2. Mantener la sincronización de ambas streams; no separar todavía los relojes ni quitar el emparejamiento.
3. Procesar/liberar únicamente los dos frames presentes.
4. Medir FPS y tiempos de espera/copia por separado.

Si sube claramente la tasa, IR era parte del bloqueo. Si no cambia, el siguiente foco es el tiempo que FaceShift/OpenNI tarda en consumir los frames y el coste de `buildFrame()/raiseNewFrame()`.

## Segundo hallazgo: timestamps sintéticos

En `DeviceImpl::run()` de la referencia, el driver reemplaza el timestamp original de cada frame por `seqNum * 33369`. El contador se incrementa usando una stream elegida como `seqType`, y el mismo valor se asigna a IR, Depth y Color del lote.

Esto fuerza timestamps iguales entre streams, posiblemente para satisfacer la sincronización del consumidor, pero descarta los tiempos reales del sensor. No cambiarlo todavía: FaceShift podría depender de esta convención. Primero medir el comportamiento y confirmar las unidades/contrato temporal esperado por OpenNI y FaceShift.

## Tercer hallazgo: modo depth 640x480 rellena una imagen 512x424

En `DepthStream.cpp` de referencia:
- El modo predeterminado es depth 640x480 a 30 FPS.
- La fuente nativa del Kinect v2 es 512x424.
- `VideoStream::buildFrame()` usa `min(destino, fuente)` para el área copiada.
- Si el destino es mayor que la fuente, `DepthStream::populateFrame()` limpia todo el buffer destino y copia solamente 512x424 píxeles en la esquina superior izquierda.

No hay escalado a 640x480. Queda una imagen 640x480 con área válida de 512x424 y padding cero. El URI personalizado con `depth-size=512x424` parece existir precisamente para seleccionar el modo nativo y evitar ese padding. Para las pruebas, conviene empezar por 512x424 y comparar con 640x480, sin cambiar simultáneamente otras variables.

Color se entrega por defecto como RGB888 1920x1080. La ruta sin registro convierte BGRX/RGBX de 4 bytes a RGB888 de 3 bytes mediante copia por filas. La ruta de registro usa un buffer de 512x424. En los logs previos del usuario, el registro figuraba desactivado (`registered=0`), así que no debemos atribuir el coste principal a la registración sin medirlo.

## Cuarto hallazgo: comportamiento de mirroring en DepthStream

La función de copia de profundidad de la referencia inicia la escritura invertida con `dst += width` y luego escribe `width` píxeles decrementando el puntero. Si `mirroring=true`, eso parece escribir un elemento más allá del final de cada fila y dejar el primer píxel sin escribir. Es un posible defecto de memoria/imagen en esa rama, pero no afecta si mirroring está desactivado. Confirmar el estado de la propiedad antes de corregirlo.

## TurboJPEG y el supuesto cuello de botella

`turbojpeg.dll` es dependencia de `freenect2.dll`, que procesa el stream RGB comprimido. Sin embargo, una vez que el frame llega a `ColorStream::populateFrame()`, el driver OpenNI copia los píxeles ya decodificados; no llama a TurboJPEG allí. La prueba independiente previa de libfreenect2 mostró captura/procesamiento muy por encima de 10 FPS, por lo que no hay evidencia actual para culpar a TurboJPEG o a libusb como causa primaria.

## Plan de diagnóstico ordenado

1. Recuperar el código local exacto que generó `freenect2-openni2.dll`, si sigue en `C:\KinectDev\libfreenect2\src\openni2\`. Es especialmente importante conservar las modificaciones que generan mensajes como `ENTRO A DepthStream::populateFrame`, `DEPTH BUFFER` y `COLOR FRAME`.
2. Sobre una copia, instrumentar tiempos de: `waitForNewFrame`, `buildFrame(depth)`, `buildFrame(color)`, callback `raiseNewFrame` y `release(frames)`.
3. Hacer A/B Depth+Color vs IR+Depth+Color, sin cambiar resolución, registro ni USB.
4. Comparar Depth 512x424 vs 640x480, manteniendo el resto fijo.
5. Solo después investigar el contrato de timestamps y compatibilidad de propiedades OpenNI con FaceShift.
6. Confirmar qué backend USB usa realmente libusb en runtime antes de tocar drivers USB.

## Estado

- Paquete de cuatro DLL identificado y preservado.
- Código de referencia v0.2.0 inspeccionado.
- Cuello de botella de sincronización IR+Depth+Color identificado como hipótesis prioritaria y comprobable.
- Causa exacta de 10 FPS: **todavía no confirmada**.
- No se ha compilado ni ejecutado un driver modificado; no se ha probado en FaceShift.
- Próximo paso útil: recuperar/adjuntar el código local exacto de `src/openni2` o realizar la prueba A/B del listener en una copia.


## Patch experimental preparada

Se agregó `revival/patches/0001-test-depth-color-without-ir.patch`. Es una prueba A/B mínima sobre la fuente de referencia v0.2.0: quita IR de la máscara del `SyncMultiFrameListener` y del bucle que procesa el lote, manteniendo Depth+Color sincronizados. No modifica los binarios ni se ha aplicado/compilado. Antes de aplicarla, comparar el `DeviceDriver.cpp` local con v0.2.0 y conservar las instrumentaciones locales.
