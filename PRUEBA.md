# ConviTEC · Comunicación, inventario y pedidos

## Probar en Windows

1. Cerrá las instancias anteriores de las sedes con Ctrl+C. Mantené RabbitMQ en ejecución.
2. Abrí en VS Code la carpeta que contiene `pom.xml`. En la terminal ejecutá `mvn compile`. Usá un JDK 11 o superior.
3. Abrí cuatro terminales PowerShell en esa carpeta. Ejecutá una sola línea en cada terminal y esperá hasta que cada sede diga que está lista.

```powershell
mvn exec:java "-Dexec.mainClass=convitec.comunicacion.PruebaReservas" "-Dexec.args=sede LIB"
mvn exec:java "-Dexec.mainClass=convitec.comunicacion.PruebaReservas" "-Dexec.args=sede ALA"
mvn exec:java "-Dexec.mainClass=convitec.comunicacion.PruebaReservas" "-Dexec.args=sede SJO"
mvn exec:java "-Dexec.mainClass=convitec.comunicacion.PruebaReservas" "-Dexec.args=sede LIM"
```

4. Abrí una quinta terminal en la misma carpeta. Estas dos variables duran hasta que la cierres.

```powershell
$clase = "-Dexec.mainClass=convitec.comunicacion.PruebaReservas"
$env:CONVITEC_DESTINOS_PRUEBA = "Cañas"
```

5. Con datos nuevos, cada sede empieza con cinco cafés. Consultá desde Liberia y comprobá que las cuatro sedes ya figuren. Registrá un pedido de seis cafés y consultá los resultados.

```powershell
mvn exec:java $clase "-Dexec.args=catalogo LIB"
mvn exec:java $clase "-Dexec.args=pedido LIB Cañas CAFE-01 6"
mvn exec:java $clase "-Dexec.args=pendientes LIB"
mvn exec:java $clase "-Dexec.args=historial LIB"
```

El pedido queda en `PENDING_DELIVERY`, con cinco cafés de LIB y uno de ALA. Ambas reservas deben indicar `CONFIRMED`. Se prioriza la sede local, después la sede con más disponibilidad y, en caso de empate, el código en orden alfabético. Cada ejecución de `pedido` representa una compra nueva.

6. Probá un rechazo con `pedido LIB Cartago CAFE-01 1` y otro con `pedido LIB Cañas CAFE-01 100`. Aparecen en el historial como `CANCELLED` con el motivo, y las existencias se mantienen.

7. Para agregar un producto, reponerlo y pedir varios productos juntos, ejecutá lo siguiente.

```powershell
mvn exec:java $clase "-Dexec.args=alta LIM ALTA-01 PAN 7 Pan Bollos Alimentos 900"
mvn exec:java $clase "-Dexec.args=reponer LIM REP-01 PAN 2"
mvn exec:java $clase "-Dexec.args=catalogo LIB"
mvn exec:java $clase "-Dexec.args=pedido LIB Cañas PAN 2 CAFE-01 1"
```

En `alta` el orden es sede, identificador de operación, código, cantidad, nombre, descripción, categoría y precio en colones. En `reponer` se indica sede, identificador, código y cantidad. Repetir una entrada con el mismo identificador y datos aplica el cambio una vez. Usá un identificador nuevo para una entrada físicamente distinta.

## Recuperación

Cerrá la sede LIB y arrancala otra vez usando la misma carpeta. Consultá su historial. Conserva los pedidos y los números asignados. La carpeta por defecto es `data/<sede>`. Si querés usar datos de la versión de persistencia, cerrá sus procesos y apuntá `CONVITEC_DATOS` a la misma carpeta raíz en todas las terminales de esa computadora. Para probar con datos nuevos, elegí otra carpeta vacía.

El coordinador guarda cada pedido en `pedidos/<número>.json` antes de solicitar unidades y antes de confirmar o liberar. Si el proceso se interrumpe antes de decidir, la sede cancela al recuperarlo y solicita liberar cada reserva que pudo haberse aplicado. Si ya había decidido aceptar, reintenta las confirmaciones pendientes usando los identificadores originales. El proveedor guarda los resultados de las reservas junto con el inventario en `inventario.json`. La sede revisa periódicamente los pedidos mientras está encendida. Las reservas manuales de la versión anterior siguen usando `enviar` y `salida.json`.

Los avisos distribuyen una foto completa del catálogo local, con una versión por sede, después de guardar los cambios de disponibilidad. Las demás sedes conservan en `inventario_global.json` la copia más reciente por origen. Al iniciar, la sede publica su catálogo y solicita otra copia a las demás. Los pedidos siempre verifican el stock en la sede proveedora.

## Integrar con la web y con el grafo

El backend web se ejecuta en la computadora de la sede que recibe el pedido y usa la misma carpeta de datos. Construí `Pedidos(codigoSede, ubicacionEnElGrafo, verificadorDeRutas)`. La interfaz `RouteChecker` recibe origen y destino y devuelve un booleano. La fachada ofrece `registrarPedido(String[] productos, int[] cantidades, String destino)`, `listarPendientes()` y `listarHistorialPedidos()`. El resultado incluye el estado, el pedido cuando existe y el motivo de rechazo. La variable de destinos de prueba solo se usa en la consola. El grafo real y su integración con la pantalla quedan a cargo del equipo.

Para dos computadoras, arrancá las cuatro sedes repartidas entre ambos equipos y configurá en cada terminal `CONVITEC_AMQP_URI` con la dirección y credenciales del mismo RabbitMQ. Ejecutá los comandos de pedidos en el equipo de la sede de origen. Los códigos y cantidades iniciales provienen de `src/main/resources/sedes.properties`. Podés usar otro archivo mediante `CONVITEC_SEDES`.
