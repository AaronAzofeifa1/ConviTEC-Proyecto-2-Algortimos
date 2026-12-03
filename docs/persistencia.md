# ConviTEC Diseño de la persistencia local

**Versión integrada.** Este documento conserva la propuesta de diseño. La guía [PRUEBA.md](../PRUEBA.md) describe los comandos y archivos implementados, la versión por sede de los avisos completos y la recuperación de pedidos. La versión actual usa el grafo real y registra la venta en el pedido entregado. La guía distingue el diseño inicial del comportamiento implementado.

## 1. Objetivo

Cada sede guarda su información en archivos locales para que sus datos sobrevivan al cierre de la aplicación y para que, al reiniciar, pueda reconstruir sus estructuras de datos y continuar los pedidos que había dejado a medias. Este documento define qué se guarda, en qué archivo, con qué formato, en qué orden se escribe y cómo se recupera la sede al arrancar.

Una sede nunca lee ni escribe los archivos de otra. La información de otras sedes llega únicamente por mensajes, como se describe en `comunicacion.md`.

## 2. Relación con el enunciado

| Referencia del proyecto | Requerimiento | Cómo se aplica en este diseño |
|---|---|---|
| Pág. 3 y pág. 7, requisitos 15–16 | Cada sede mantiene su información en archivos locales, que se conserva al cerrar y reiniciar. Al iniciar se recuperan los datos y se reconstruyen las estructuras con integridad y consistencia. | Cada sede tiene su carpeta de datos con archivos JSON. Al arrancar se leen, se reconstruyen las estructuras y se validan (secciones 6 y 8). |
| Pág. 7, requisito 14 | Una sede no accede a los archivos ni a las estructuras de otra. | Cada instancia usa solo su propia carpeta. Los datos de otras sedes llegan por mensajes y se guardan como copia local. |
| Pág. 7, requisitos 6 y 17 | No se usan bases de datos ni colecciones nativas para administrar los datos. | Los archivos JSON solo se leen y escriben en una capa de persistencia. Lo leído se convierte de inmediato a las estructuras propias del equipo. |
| Págs. 4 y 6, ventas, pedidos y consultas | Se registran ventas y pedidos para consultar el historial de ventas, el historial de pedidos, los pedidos pendientes, el producto estrella y los peores pedidos. | `pedidos.json` y `ventas.jsonl` guardan todo lo necesario para esas consultas. |
| Pág. 6, operaciones disponibles | Las operaciones reflejan sus cambios en los pedidos, el inventario y las ventas. | Cada operación guarda en disco los archivos que modifica, en el orden de la sección 5. |
| Pág. 7, requisitos 11 y 19 | Se manejan casos especiales y se prueban casos normales y excepcionales. | La sección 8 lista los casos previstos. |

Los nombres de los archivos, los campos y los estados son decisiones propuestas por el equipo.

## 3. Qué se guarda y dónde

Cada sede tiene una carpeta `data/<codigo>/`, por ejemplo `data/LIB/`. El código sale del archivo de configuración, igual que en la mensajería.

| Archivo | Contenido | Cómo se escribe |
|---|---|---|
| `config.json` | Código y nombre de la sede, datos de conexión a RabbitMQ (servidor, puerto, vhost, usuario) y puerto del servidor. | Solo lectura. La contraseña no se guarda aquí: se lee de una variable de entorno. |
| `productos.json` | Catálogo de productos: código, nombre, descripción, categoría y precio. | Se reescribe completo. |
| `inventario.json` | Existencia, cantidad apartada y versión de cada producto, **y** las reservas que esta sede administra como proveedora (incluidas las de sus propios pedidos). | Se reescribe completo, de forma atómica. |
| `inventario_global.json` | Copia de la disponibilidad y la versión de los productos de las otras sedes, según sus avisos. | Se reescribe completo, de forma atómica. |
| `pedidos.json` | Todos los pedidos de la sede con su estado, su decisión, el detalle de sus líneas y el estado de cada reserva. | Se reescribe completo, de forma atómica. |
| `ventas.jsonl` | Una línea por venta realizada (pedido entregado). | Solo se añaden líneas al final. |
| `contadores.json` | Siguiente número de pedido y de venta, para que los identificadores no se repitan tras reiniciar. | Se reescribe completo, de forma atómica. |

Los archivos `inventario.json` y `pedidos.json` son los que sostienen la recuperación. `inventario_global.json` podría reconstruirse con `SolicitarInventario`, pero se guarda para que la consulta del catálogo global funcione al arrancar, antes de recibir respuestas.

El grafo de rutas (`rutas.json`) es un archivo compartido de solo lectura que carga el módulo de rutas. No pertenece a la persistencia de la sede.

**Por qué las reservas van dentro de `inventario.json`.** La existencia, la cantidad apartada y las reservas cambian siempre juntas. Si estuvieran en archivos distintos, un cierre entre dos escrituras dejaría un archivo con la reserva y otro sin el descuento. En un solo archivo, la escritura atómica las deja siempre consistentes.

**En el repositorio.** `data/<codigo>/` contiene los datos de ejecución de cada sede y no se sube a Git, salvo una carpeta de datos iniciales de ejemplo. Los archivos con contraseñas tampoco se versionan.

## 4. Formato de los archivos

Todos los archivos usan UTF-8. Los ejemplos corresponden a la sede San José (`SJO`), a un pedido de Liberia (`LIB`) y, en el caso de `inventario_global.json`, al archivo de Liberia.

### `inventario.json`

```json
{
  "sede": "SJO",
  "productos": [
    { "codigoProducto": "CAFE-01", "existencia": 5, "apartada": 2, "version": 8 }
  ],
  "reservas": [
    {
      "idReserva": "RES-LIB-104-01",
      "idPedido": "LIB-104",
      "sedeSolicitante": "LIB",
      "codigoProducto": "CAFE-01",
      "cantidad": 2,
      "estado": "APARTADA",
      "motivo": null
    },
    {
      "idReserva": "RES-ALA-031-01",
      "idPedido": "ALA-031",
      "sedeSolicitante": "ALA",
      "codigoProducto": null,
      "cantidad": null,
      "estado": "CANCELADA",
      "motivo": "Liberación recibida antes de la solicitud"
    }
  ]
}
```

- La **disponibilidad** no se guarda: se calcula como `existencia − apartada` (en el ejemplo, 3).
- `version` es la versión de disponibilidad de ese producto. Se incrementa en cada cambio y se guarda en la misma escritura que el cambio.
- Estados de una reserva: `APARTADA`, `CONFIRMADA`, `LIBERADA`, `RECHAZADA` y `CANCELADA`.
- La reserva `RES-ALA-031-01` es una cancelación registrada antes de que llegara la solicitud. Sin producto ni cantidad, solo conserva el identificador y el motivo.
- Las reservas rechazadas también se guardan, para responder lo mismo si la solicitud llega repetida.

### `inventario_global.json`

Ejemplo del archivo de Liberia con la disponibilidad informada por San José:

```json
{
  "sede": "LIB",
  "copias": [
    { "sedeDuena": "SJO", "codigoProducto": "CAFE-01", "disponible": 3, "version": 8 }
  ]
}
```

Solo contiene datos de otras sedes. Si llega un aviso con una versión menor o igual a la guardada, se descarta.

### `pedidos.json`

```json
{
  "sede": "LIB",
  "pedidos": [
    {
      "idPedido": "LIB-104",
      "fechaCreacion": "2026-11-30T10:15:30",
      "estado": "PENDIENTE_ENTREGA",
      "destino": "Cañas",
      "decision": "CONFIRMAR",
      "motivo": null,
      "lineas": [
        {
          "codigoProducto": "CAFE-01",
          "cantidad": 1,
          "precioUnitario": 2500,
          "sedeProveedora": "LIB",
          "idReserva": "RES-LIB-104-00",
          "estadoReserva": "CONFIRMADA"
        },
        {
          "codigoProducto": "CAFE-01",
          "cantidad": 2,
          "precioUnitario": 2500,
          "sedeProveedora": "SJO",
          "idReserva": "RES-LIB-104-01",
          "estadoReserva": "CONFIRMADA"
        }
      ]
    }
  ]
}
```

- Estados del pedido: `RESERVANDO`, `PENDIENTE_ENTREGA`, `ENTREGADO` y `CANCELADO`.
- Decisión del pedido: `NINGUNA`, `CONFIRMAR` o `CANCELAR`. Se guarda antes de enviar cualquier confirmación o liberación (sección 5).
- `motivo` explica por qué se canceló un pedido (existencias insuficientes, destino inalcanzable, falta de respuesta).
- El `estadoReserva` de cada línea registra lo que respondió la proveedora, y por eso conserva a qué sedes participó el pedido y qué falta por confirmar.
- Los precios están en colones. El precio unitario se copia al pedido para que un cambio posterior del catálogo no altere pedidos ya hechos.
- Este archivo contiene todos los pedidos, sin importar su estado, porque el historial de pedidos debe mostrarlos todos. Los pedidos pendientes se obtienen filtrando por `PENDIENTE_ENTREGA`.

### `ventas.jsonl`

Cada línea es un objeto JSON completo. Ejemplo (en una sola línea en el archivo real):

```json
{"idVenta":"VEN-LIB-0042","idPedido":"LIB-104","sede":"LIB","fecha":"2026-11-30T14:05:00","lineas":[{"codigoProducto":"CAFE-01","cantidad":3,"precioUnitario":2500}],"montoTotal":7500,"tiempoTrasladoMin":65}
```

- Incluye los productos, cantidades, precio unitario, monto total, fecha y sede, como pide el enunciado.
- `tiempoTrasladoMin` permite calcular el rendimiento del pedido (monto entre tiempo de traslado). Qué tiempo se guarda (el del tramo o el acumulado del recorrido) se acuerda con quien implemente las rutas.
- Una venta nunca se modifica ni se borra. Una corrección sería una nueva línea.

### `contadores.json`

```json
{ "siguientePedido": 105, "siguienteVenta": 43 }
```

Con estos números se arman los identificadores como `LIB-105` o `VEN-LIB-0043`. Como el código de la sede va dentro del identificador, dos sedes nunca generan el mismo.

## 5. Reglas de escritura

### Escritura atómica

Los archivos que se reescriben completos se guardan primero en un archivo temporal y luego se renombran sobre el original. Si el programa se cierra a la mitad, queda el archivo anterior completo o el nuevo completo, nunca uno a medias.

```java
Path temporal = destino.resolveSibling(destino.getFileName() + ".tmp");
Files.writeString(temporal, contenido, StandardCharsets.UTF_8);
Files.move(temporal, destino, StandardCopyOption.ATOMIC_MOVE);
```

### Archivos de solo añadir

`ventas.jsonl` solo se abre para añadir una línea al final. Una venta ya guardada nunca se reescribe. Cada venta se escribe como una línea completa terminada en salto de línea.

Si el programa se cierra mientras escribe, la última línea puede quedar incompleta. Al arrancar, esa línea no se usa: su contenido se copia a un archivo `ventas_descartada.txt` para poder revisarlo, y `ventas.jsonl` se reescribe de forma atómica con las líneas válidas, de modo que la siguiente venta no quede pegada al fragmento dañado. Como la venta se guarda antes de marcar el pedido como entregado, ese pedido sigue en `PENDIENTE_ENTREGA` y su entrega se registra de nuevo.

Antes de añadir una venta se comprueba que el pedido no tenga ya una. **Solo puede haber una venta por `idPedido`**, porque dos ventas con distinto `idVenta` corresponderían a la misma entrega.

### Orden de escritura

La regla general es **guardar antes de actuar**: primero el cambio queda en disco y después se envía el mensaje o se confirma a RabbitMQ. Así, tras un cierre inesperado, el disco siempre dice hasta dónde se había llegado. Esto aplica lo descrito en la sección 7 de `comunicacion.md`.

| Operación | Orden |
|---|---|
| Pedir una reserva a otra sede | 1. Guardar en `pedidos.json` la línea con su reserva y proveedor. 2. Enviar `SolicitarReserva`. |
| Atender una solicitud de reserva (proveedora) | 1. Guardar en `inventario.json` la reserva (aceptada, rechazada o cancelada) y la nueva cantidad apartada con su versión. 2. Enviar `ResponderReserva` y publicar el aviso de disponibilidad. 3. Confirmar el mensaje a RabbitMQ (`ack`). |
| Decidir un pedido | 1. Guardar la decisión (`CONFIRMAR` o `CANCELAR`) en `pedidos.json`. 2. Aplicar el cambio local en `inventario.json`. 3. Enviar `ConfirmarReserva` o `LiberarReserva` a cada proveedor. |
| Atender `ConfirmarReserva` o `LiberarReserva` como proveedora | 1. Buscar la reserva por `idReserva`. 2. Si sigue apartada, aplicar la operación y guardar el inventario y el estado de la reserva juntos en `inventario.json`. 3. Enviar `InformarEstadoReserva` y, si cambió la disponibilidad, publicar el aviso. 4. Confirmar el mensaje a RabbitMQ (`ack`). Si la operación ya se había aplicado, devolver el estado guardado sin descontar ni liberar otra vez. |
| Recibir `InformarEstadoReserva` | 1. Guardar el nuevo `estadoReserva` de la línea en `pedidos.json`. 2. Confirmar el mensaje (`ack`). |
| Entregar un pedido | 1. Añadir la venta a `ventas.jsonl`. 2. Marcar el pedido como `ENTREGADO` en `pedidos.json`. |
| Crear un pedido o una venta | Reservar el número en `contadores.json` antes de usarlo. |
| Reponer unidades | Guardar `inventario.json` con la nueva existencia y versión, y después publicar el aviso. |

La venta se guarda antes de marcar el pedido como entregado. Si el programa se cierra entre los dos pasos, la recuperación lo detecta y lo corrige (sección 6).

### Un solo responsable

Solo la capa de persistencia lee y escribe archivos. Las demás partes del sistema le piden guardar o cargar datos y nunca abren un archivo directamente. Las operaciones que modifican inventario y pedidos se ejecutan una a la vez, de modo que dos mensajes no escriben el mismo archivo al mismo tiempo.

## 6. Arranque y recuperación

1. **Leer la configuración.** Se lee `config.json` para conocer el código de la sede y la carpeta de datos.
2. **Limpiar temporales.** Si hay archivos `.tmp`, son restos de una escritura incompleta y se eliminan. El archivo original sigue completo.
3. **Cargar los archivos.** Si un archivo no existe y es la primera ejecución, se crea con los datos iniciales. Si un archivo existe pero no se puede leer (JSON dañado), la sede **no continúa ni lo reemplaza**: informa qué archivo falla y se detiene, para no perder datos por sobrescribirlos.
4. **Reconstruir las estructuras.** Con lo leído se arman las estructuras propias: catálogo, inventario, reservas, copia global, pedidos, pendientes y ventas.
5. **Validar la integridad.**
   - Ningún valor es negativo y `apartada` no supera a `existencia`.
   - La cantidad `apartada` de cada producto coincide con la suma de sus reservas en estado `APARTADA`.
   - Todo producto citado en una reserva, pedido o venta existe en el catálogo.
   - No hay identificadores de pedido, reserva o venta repetidos, y cada pedido tiene a lo sumo una venta.
   - Todo pedido `ENTREGADO` tiene su venta en `ventas.jsonl`. Si un pedido sigue `PENDIENTE_ENTREGA` pero su venta ya existe, el cierre ocurrió entre los dos pasos de la entrega y se marca como `ENTREGADO`.
   - Los números de `contadores.json` son mayores que los identificadores ya usados. Si no, se corrigen.
6. **Conectar con RabbitMQ.**
7. **Retomar los pedidos que quedaron a medias**, según lo que dice el disco:
   - Decisión `CONFIRMAR`: se completa la confirmación local si faltaba y se reenvían las confirmaciones pendientes.
   - Decisión `CANCELAR`: la sede comprueba si todavía tiene unidades locales apartadas para ese pedido y las libera. Después reenvía las liberaciones pendientes a las sedes proveedoras. Si una reserva ya estaba liberada, conserva ese estado.
   - Pedido en `RESERVANDO` sin decisión: se registra la decisión `CANCELAR` y se sigue el mismo procedimiento: liberar las unidades locales apartadas y enviar una liberación a cada proveedor al que se le pidió una reserva, aunque nunca haya respondido.
8. **Pedir el inventario actual** a las otras sedes con `SolicitarInventario`.
9. **Abrir el servidor** para atender a la interfaz web.

Los reenvíos del paso 7 son seguros porque cada mensaje lleva sus mismos identificadores y la proveedora responde lo que ya había guardado, sin apartar ni descontar dos veces.

## 7. Relación entre archivos y estructuras en memoria

Los archivos son la copia permanente. Mientras la sede funciona, se trabaja con las estructuras propias del equipo, y los archivos se actualizan al cambiar los datos.

| Datos | Archivo | Estructura propia sugerida (por confirmar) |
|---|---|---|
| Catálogo de productos | `productos.json` | La estructura jerárquica del catálogo local |
| Existencia, apartada y versión | `inventario.json` | Tabla indexada por código de producto |
| Reservas de la sede | `inventario.json` | Tabla indexada por `idReserva` |
| Copia del inventario global | `inventario_global.json` | Tabla indexada por sede y código de producto |
| Todos los pedidos | `pedidos.json` | Lista de pedidos, más una tabla por `idPedido` |
| Pedidos pendientes de entrega | `pedidos.json` | Estructura que conserve el orden de llegada |
| Ventas | `ventas.jsonl` | Lista de ventas |

La librería que lee y escribe JSON se usa **solo en esa capa**. Lo que lee se convierte de inmediato a las estructuras propias del equipo, y no se guardan listas ni mapas nativos. Para los resultados de estadísticas, como el producto estrella o los peores pedidos, el ordenamiento también es propio.

## 8. Casos especiales y pruebas previstas

| Caso | Resultado esperado |
|---|---|
| Primera ejecución, sin archivos de datos. | Se crean los archivos con los datos iniciales y la sede arranca con colecciones vacías. |
| Un archivo de datos tiene JSON dañado. | La sede informa qué archivo falla y se detiene. No lo sobrescribe. |
| Queda un archivo `.tmp` de un cierre anterior. | Se elimina. El archivo original sigue completo. |
| El programa se cierra entre guardar una decisión y enviar los mensajes. | Al reiniciar, la sede lee la decisión y reenvía lo que faltaba. |
| El programa se cierra después de guardar `CANCELAR` pero antes de liberar las unidades locales. | Al reiniciar, la sede libera sus unidades locales apartadas y reenvía las liberaciones pendientes a las proveedoras. |
| El programa se cierra entre añadir la venta y marcar el pedido como entregado. | Al reiniciar se detecta la venta y se marca el pedido como `ENTREGADO`. No se duplica la venta. |
| La última línea de `ventas.jsonl` está incompleta. | Se copia el fragmento a `ventas_descartada.txt`, se deja el archivo terminado en la última línea válida y se carga el resto del historial. La siguiente venta no queda pegada al fragmento dañado, y el pedido afectado sigue pendiente de entrega. |
| Ya existe una venta para un pedido y se intenta registrar otra con distinto `idVenta`. | No se añade. Solo puede haber una venta por `idPedido`. Si se detecta al arrancar, se informa qué ventas se repiten. |
| La cantidad apartada no coincide con la suma de reservas activas. | La inconsistencia se detecta al validar. Se informa y no se continúa hasta resolverla. |
| Un pedido o reserva cita un producto que no existe en el catálogo. | Se detecta al validar y se informa qué registro tiene el problema. |
| Hay pedidos o ventas repetidos (mismo identificador). | Se detecta al validar y no se cargan duplicados. |
| El catálogo, los pedidos o las ventas están vacíos. | La sede arranca normalmente y las consultas devuelven listas vacías. |
| Llega una reserva repetida o cancelada antes de la solicitud. | Se responde con el resultado guardado y no se aparta ni se descuenta otra vez. |
| Llega una confirmación o liberación repetida, o la proveedora se reinicia después de aplicarla. | Se busca la reserva, se ve que ya se aplicó y se devuelve el estado guardado sin descontar ni liberar otra vez. |
| La sede se reinicia con reservas apartadas de otras sedes. | Se recuperan de `inventario.json` y siguen apartadas hasta recibir su confirmación o liberación. |
| Se reinicia la sede y se crean pedidos nuevos. | Los números continúan desde `contadores.json` y no repiten identificadores. |

Estas pruebas se ejecutan reiniciando la sede en cada punto de la tabla: con los archivos preparados, o cerrando el proceso a la mitad de una operación.

## 9. Alternativas consideradas

| Criterio | A. JSON por entidad y `.jsonl` para ventas (elegida) | B. Serialización binaria nativa de Java | C. Un único archivo con todo |
|---|---|---|---|
| Se puede abrir y revisar a mano | Sí | No | Sí |
| Riesgo de corrupción | Bajo: escritura atómica y ventas que solo se añaden | Bajo con escritura atómica, pero un cambio en las clases puede dejar los archivos ilegibles | Bajo si se escribe de forma atómica |
| Cuánto se reescribe en cada cambio | Solo el archivo que cambió; cada venta solo añade una línea | Variable | Todo el estado, incluido el historial de ventas, en cada cambio |
| Consistencia entre inventario y reservas | Alta, por guardarlas juntas | Media | Alta |
| Recuperación de operaciones que tocan varios archivos | Requiere reconciliar, por ejemplo una venta guardada sin marcar el pedido como entregado (sección 6) | Depende de cómo se guarde | No hay nada que reconciliar: todo cambia en una sola escritura |
| Facilidad para probar | Alta: se arma un archivo a mano | Baja | Media |
| Dependencia de la plataforma | Ninguna | Atada a Java | Ninguna |

**Selección:** A. Un único archivo también puede escribirse de forma atómica y evitaría reconciliar archivos tras un cierre inesperado. Se elige A porque el historial de ventas crece con el tiempo: con un solo archivo, cada cambio reescribiría todo el estado, mientras que en A cada venta solo añade una línea. El costo de A son unas pocas reglas de recuperación entre archivos, que están en la sección 6. Además, permite revisar los datos al depurar y probar casos especiales preparando archivos.

Consideraciones del diseño:

- **Seguridad:** la contraseña de RabbitMQ no se guarda en archivos, cada sede usa solo su carpeta y un archivo dañado detiene la sede en lugar de sobrescribirse.
- **Costo y recursos:** no se usan bases de datos, solo archivos en las mismas computadoras del grupo.
- **Ambiental:** solo se reescribe el archivo que cambió, y las ventas solo añaden una línea.
- **Salud y seguridad pública, culturales y sociales:** no aplican de forma directa a la persistencia local.

## 10. Integración con el resto del proyecto

- **Inventario y catálogo:** el equipo acordará cómo se entregan los datos de las estructuras a la capa de persistencia (por ejemplo, recorriéndolas para guardarlas) y cómo se cargan al arrancar.
- **Comunicación:** cada mensaje de `comunicacion.md` sigue el orden de escritura de la sección 5. Los reenvíos del arranque usan los mismos identificadores.
- **Rutas:** la ubicación actual del vehículo y el tiempo acumulado del recorrido las maneja quien implemente las rutas. Si se necesita conservarlas tras un reinicio, se guardan en un archivo `recorrido.json` y se añaden a este documento.
- **Servidor e interfaz:** las consultas (pedidos pendientes, historial de pedidos, historial de ventas, inventario local y catálogo global) leen las estructuras en memoria. No leen los archivos directamente.

## 11. Puntos por acordar con el equipo

1. Cómo entregan Persona 2 y Persona 3 sus datos a la capa de persistencia, y quién implementa la carga al arrancar de sus estructuras.
2. Qué tiempo de traslado se guarda en cada venta: el del tramo hasta ese destino o el acumulado del recorrido.
3. Si se guarda el recorrido en curso (ubicación y tiempo acumulado) para retomarlo tras un reinicio.
4. Con el profesor: si se permite usar una librería para leer y escribir JSON, siempre que los datos se conviertan enseguida a estructuras propias.

