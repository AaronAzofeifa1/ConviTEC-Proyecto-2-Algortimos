# ConviTEC Diseño de la comunicación entre sedes

**Versión integrada.** Este documento conserva la propuesta de diseño. La guía [PRUEBA.md](../PRUEBA.md) describe los comandos y archivos implementados, la versión por sede de los avisos completos y la recuperación de pedidos. La versión actual usa el grafo real y registra la venta en el pedido entregado. La guía distingue el diseño inicial del comportamiento implementado.

## 1. Objetivo

Las sedes de Liberia, Alajuela, San José y Limón administran sus propios inventarios, cuando una sede recibe un pedido y necesita productos de otra, las dos se comunican usando RabbitMQ, la sede que tiene el producto revisa sus existencias y decide si sí puede reservar las unidades que le piden.

En este documento, la **sede del pedido** es la que atiende al cliente y coordina la entrega. La **sede proveedora** es la que aporta unidades de un producto. Por ejemplo, si Liberia recibe un pedido y solicita dos paquetes de café a San José, Liberia administra el pedido y San José autoriza la reserva de esos dos paquetes.

## 2. Relación con el enunciado

| Referencia del proyecto | Requerimiento | Cómo se aplica en este diseño |
|---|---|---|
| Págs. 2–3 y pág. 7, requisitos 12–14 | Las cuatro sedes funcionan de manera independiente, se ejecutan en al menos dos computadoras y se comunican mediante mensajes. | Cada sede ejecuta su propio backend y envía o recibe mensajes mediante RabbitMQ. Solo la sede dueña modifica su inventario. |
| Pág. 4, Registrar un pedido| Un pedido puede necesitar productos de varias sedes. Se debe verificar la ruta y liberar las reservas si el pedido se cancela. | La sede del pedido registra qué proveedores participaron y les comunica si deben confirmar o liberar sus reservas. |
| Págs. 3 y 6 | Los empleados pueden consultar la disponibilidad de productos en las distintas sedes. | Cada sede comunica sus cambios de disponibilidad para actualizar la vista del inventario global. |
| Pág. 7, requisitos 18–19 | Se deben manejar errores de comunicación y probar situaciones normales y excepcionales. | Se contemplan mensajes repetidos, respuestas que tardan, existencias insuficientes y destinos inalcanzables. |

## 3. Diagrama de comunicación entre sedes

Se propone distribuir las cuatro sedes en dos computadoras y ejecutar RabbitMQ en la primera. Cada flecha representa una conexión que permite enviar y recibir mensajes.

```mermaid
flowchart TB
    subgraph PC1["Computadora 1"]
        LIB["Sede Liberia"]
        ALA["Sede Alajuela"]
        MQ["RabbitMQ"]
    end

    subgraph PC2["Computadora 2"]
        SJ["Sede San José"]
        LIM["Sede Limón"]
    end

    LIB <--> MQ
    ALA <--> MQ
    SJ <--> MQ
    LIM <--> MQ
```

Aunque Liberia esté aislada en el grafo de carreteras del ejemplo, puede comunicarse con las otras sedes y solicitarles productos. Para aceptar la entrega, se verifica que exista un camino desde la sede que recibió el pedido hasta el destino del cliente.

## 4. Organización de RabbitMQ

Se propone un punto de entrada común que se llama “convitec”, RabbitMQ recibe el nombre de “Exchange”,  cada sede tiene una “cola” que funciona como un buzón de entrada de mensajes, cuando una sede envía un mensaje también da una “clave de enrutamiento” (routing key), entonces RabbitMQ usa esa clave para determinar cuáles colas deben recibir el mensaje

El exchange es de tipo “direct” (o sea que rabbitmq emite una clave y así da una copia a cada cola que tenga la misma clave), además cada cola se vincula a dos claves independientes(o sea que puede recibir mensajes por cualquiera de las dos claves) una clave es de la sede (para cuando le solicitan un producto) y otra es compartida y sirve para los avisos de inventario(para actualizarle a todas las sedes algún cambio en el inventario de otra sede).

Garantías de entrega. Las colas son durables y los mensajes se marcan como persistentes, de modo que si una sede está apagada sus mensajes esperan en la cola hasta que vuelva a conectarse. Cada sede confirma un mensaje a RabbitMQ (ack) solo después de procesarlo y guardar el cambio en disco. Si el proceso se cae antes de confirmar, RabbitMQ vuelve a entregar el mensaje, y por eso cada mensaje lleva un idMensaje para detectar repetidos.

Los códigos y nombres de las sedes se cargarán desde un archivo de configuración. Cada instancia recibirá su propio código y construirá su cola y su clave directa con el patrón `sede.<codigo>`. Esto permite cambiar las sedes durante la defensa sin modificar las clases Java.

| Sede de ejemplo | Código configurable | Cola y clave directa | Clave compartida |
|---|---|---|---|
| Liberia | LIB | `sede.LIB` | `inventario.global` |
| Alajuela | ALA | `sede.ALA` | `inventario.global` |
| San José | SJO | `sede.SJO` | `inventario.global` |
| Limón | LIM | `sede.LIM` | `inventario.global` |

Por ejemplo, Liberia envía una solicitud de reserva con la clave “sede.SJO” eso significa que solo San José debe responder, si San José cambia la cantidad de café disponible, envía un aviso a todas las sedes con “inventario.global” y así las cuatro colas reciben una copia.

## 5. Formato y tipos de mensaje

Cada mensaje indica qué operación se solicita, quién lo envía y quién debe recibirlo, el campo “payload” van los datos específicos de la operación.

### Ejemplo de cómo se ve una solicitud

Liberia necesita que San José aparte dos paquetes de café para el pedido “LIB-104”.

```json
{
  "idMensaje": "MSG-LIB-001",
  "tipo": "SolicitarReserva",
  "origen": "LIB",
  "destino": "SJO",
  "idPedido": "LIB-104",
  "payload": {
    "idReserva": "RES-LIB-104-01",
    "codigoProducto": "CAFE-01",
    "cantidad": 2
  }
}
```

“idMensaje” nos permite reconocer si se recibió dos veces la misma solicitud de envío. “idPedido” es el identificador de esa compra. “idReserva” identifica las unidades del producto apartadas en una sede, un pedido puede incluir varias reservas. Los avisos generales de inventario pueden omitir “idPedido”.

### Mensajes propuestos

Cada solicitud de reserva se atiende completa o no se atiende, si la sede proveedora tiene la cantidad pedida, la aparta, si tiene menos, rechaza y no aparta nada, así la sede del pedido nunca queda con reservas incompletas.

| Mensaje | Quién lo envía y quién lo recibe | Datos principales | Acción esperada |
|---|---|---|---|
| “SolicitarReserva” | Sede del pedido → proveedora | Reserva, producto y cantidad | La proveedora revisa sus existencias. Si tiene la cantidad completa que se pidió, la aparta; si no, rechaza la solicitud y no aparta nada.|
| “ResponderReserva” | Proveedora → sede del pedido | Reserva, resultado (aceptada, rechazada o cancelada) y motivo(si aplica)| La sede del pedido registra el resultado de la reserva.`` |
| “ConfirmarReserva” | Sede del pedido → proveedora | Identificador de reserva | La proveedora convierte la reserva en un descuento definitivo y comunica su estado. |
| “LiberarReserva” | Sede del pedido → proveedora | Identificador de reserva | La proveedora devuelve las unidades apartadas a la disponibilidad y comunica su estado. |
| “InformarEstadoReserva” | Proveedora → sede del pedido | Reserva y estado final | La sede del pedido comprueba que la confirmación o liberación se aplicó. |
| “ActualizarDisponibilidad” | Sede dueña del producto → todas | Producto, cantidad disponible y versión | Cada sede actualiza su copia de la disponibilidad que informó la sede dueña. |
| “SolicitarInventario” | Sede que inicia o se reconecta → cada otra sede | Sede solicitante | La sede consultada prepara una copia de su inventario disponible. |
| “EnviarInventario” | Sede consultada → solicitante | Productos con su disponibilidad y versión | La solicitante recupera los cambios que pudo perder mientras estuvo apagada. |

## 6. Secuencia de un pedido

Liberia recibe un pedido por tres paquetes de café. Puede dar solo uno y necesita dos de San José. La consulta de ruta se realiza desde Liberia, porque ahí se registró el pedido y de ahí sale el vehículo.

```mermaid
sequenceDiagram
    participant L as Liberia
    participant S as San José
    participant R as Rutas de Liberia

    L->>L: Apartar un café local
    L->>S: Solicitar reserva de dos cafés
    S-->>L: Responder si aceptó o rechazó la reserva

    alt San José reservó los dos cafés
        L->>R: Consultar ruta desde Liberia al destino
        R-->>L: Indicar si el destino es alcanzable

        alt Existe una ruta
            L->>S: Confirmar reserva
            S-->>L: Reserva confirmada
            L->>L: Confirmar su café y registrar el pedido pendiente de entrega
        else Destino inalcanzable
            L->>S: Liberar reserva
            S-->>L: Reserva liberada
            L->>L: Liberar su café y cancelar el pedido con el motivo
        end

    else San José rechazó la reserva
        L->>L: Liberar su café y cancelar por falta de unidades
    end
```

Con las rutas de ejemplo del enunciado, Liberia puede entregar en Cañas. Si el cliente elige Cartago, Liberia cancela el pedido y explica que el destino es inalcanzable. Si participaron varios proveedores, Liberia solicita la liberación a cada sede que haya aceptado una reserva.

## 7. Tiempo de espera y recuperación

La sede del pedido espera inicialmente 5 segundos por una respuesta. Si vence ese plazo, reenvía el mensaje hasta 2 veces, conservando el mismo identificador de mensaje y de reserva. Si después del último reenvío sigue sin respuesta, la sede decide cancelar el pedido: guarda la decisión, envía LiberarReserva a cada proveedor involucrado y registra el pedido como cancelado por falta de respuesta. Mientras espera, la interfaz informa que se está verificando el pedido.

Antes de enviar una solicitud, la sede guarda qué reserva va a pedir y a qué proveedor. Antes de confirmar o cancelar, guarda la decisión del pedido completo. Así puede continuar aunque se cierre entre guardar la decisión y enviar el mensaje.

Al reiniciar, la sede revisa sus pedidos pendientes. Si ya había decidido confirmar, reenvía las confirmaciones que faltan. Si había decidido cancelar, reenvía las liberaciones pendientes. Si el pedido quedó incompleto y todavía no había una decisión, registra su cancelación y envía una liberación a cada proveedor al que solicitó unidades, incluso si nunca recibió su respuesta.

La proveedora registra la cancelación por identificador de reserva. Si recibe una liberación antes que la solicitud original, conserva ese identificador como cancelado. Si la solicitud llega después, responde que la reserva está cancelada. Así se evita apartar unidades para un pedido que ya terminó.

Las reservas no vencen solas: se liberan únicamente con LiberarReserva o se aplican con ConfirmarReserva. Si la sede del pedido queda apagada, sus reservas siguen apartadas en las proveedoras hasta que vuelva a conectarse y retome esos pedidos.

## 8. Sincronización del inventario global

Supongamos que San José tiene cinco cafés y aparta dos. En ese momento informa que quedan “tres disponibles”. Si confirma la reserva, quedan tres cafés en existencia y los tres siguen disponibles. Si libera la reserva, vuelven a estar disponibles los cinco.

Para que un aviso atrasado no sobrescriba información más reciente, cada sede numera los cambios de disponibilidad de cada producto. Ese número es la “versión” Si Liberia ya aplicó la versión 8 del café de San José y después recibe la versión 7, conserva la versión 8.

Cuando una sede se reconecta, solicita una copia completa del inventario disponible de las demás. Esa copia se conoce como “snapshot”. Mientras los mensajes viajan, una pantalla puede mostrar una cantidad anterior. Por eso la sede proveedora siempre verifica sus existencias locales antes de aceptar una reserva.

La sede dueña guarda en disco la versión de disponibilidad junto con el estado del producto. Si San José publicó la versión 8 antes de cerrar, al reiniciar recupera ese número y el siguiente cambio utiliza la versión 9.

Como la clave `inventario.global` entrega una copia a las cuatro colas, la sede emisora también recibe su propio aviso. Cada sede compara el campo `origen` con su código local. Si coinciden, omite el aviso porque el cambio ya está registrado en su inventario.

## 9. Casos especiales y pruebas previstas

| Caso | Resultado esperado |
|---|---|
| San José tiene cinco unidades y Liberia solicita dos. | San José acepta, registra la reserva y comunica que quedan tres disponibles. |
| Liberia solicita dos unidades y San José solo tiene una. | San José rechaza esa solicitud, informa el motivo y su unidad sigue disponible. |
| Dos sedes solicitan las últimas unidades al mismo tiempo. | La sede proveedora comprueba y aparta las unidades antes de atender otra solicitud del mismo producto. Así evita asignarlas a dos pedidos. |
| Llega dos veces la misma solicitud o confirmación. | Si la sede recibe el mismo mensaje dos veces, devuelve el resultado que ya guardó y evita reservar o descontar las unidades dos veces|
| Una sede tarda en responder. | espera 5 segundos y reenvía hasta 2 veces con el mismo identificador, si sigue sin respuesta, cancela el pedido y libera las reservas |
| Se cancela un pedido con reservas en varias sedes. | Se registra el motivo y se comprueba la liberación de cada reserva aceptada, incluidas las unidades locales. |
| Una sede se apaga y vuelve a conectarse. | Recupera sus reservas locales y solicita a las otras sedes la disponibilidad actual. |
| La liberación llega antes que la solicitud de reserva. | La proveedora guarda el identificador como cancelado. Cuando llega la solicitud, responde que la reserva está cancelada y no aparta unidades. |
| La sede del pedido se cierra a mitad de un pedido. | Al reiniciar, reenvía las confirmaciones o liberaciones según la decisión que había guardado. Si aún no había decisión, cancela el pedido y envía una liberación a cada proveedor. |
## 10. Integración con el resto del proyecto

La interfaz web llamará a un método local que contenga (productos, cantidades, destino). Ese método coordinará el pedido y devolverá el resultado y en caso de rechazo dice el motivo.

- **Inventario:** el inventario local ofrece operaciones para reservar, confirmar y liberar unidades de un producto, y para actualizar la copia del inventario de otra sede cuando llega un aviso.
- **Rutas:** el servicio de pedidos consulta existeRuta(sede, destino), que indica si el destino es alcanzable desde la sede (nombre provisional, hasta acordarlo con el equipo).
- **Comunicación:** si el producto pertenece a otra sede, se enviarán los mensajes definidos en este documento.
- **Persistencia:** cada sede guardará las reservas, sus resultados y las operaciones pendientes para que pueda continuar después de reiniciar. El detalle se describe en “persistencia.md”.
