# ConviTEC en una computadora

Con RabbitMQ activo y Java 11 o superior, extraé la carpeta completa y hacé doble clic en **Abrir-ConviTEC.cmd**. Mantené la consola abierta. Cuando las cuatro sedes hayan intercambiado sus catálogos se abrirá el navegador.

| Sede | Dirección |
|---|---|
| San José | http://localhost:8080 |
| Alajuela | http://localhost:8081 |
| Liberia | http://localhost:8082 |
| Limón | http://localhost:8083 |

Con los datos iniciales, en **Liberia → Realizar pedido** agregá seis cafés y confirmá **Cañas** como destino. En **Pedidos pendientes** abrí la salida de las **11:00** y confirmá la siguiente parada. En **Historial de ventas** verás ₡15 000. Para otra salida el mismo día podés usar las **15:00**. Cada salida conserva los pedidos que había cuando la abriste.

Usá Ctrl+C en la consola para apagar las cuatro sedes. La carpeta **data** conserva los inventarios, pedidos, recorridos y ventas al volver a abrir. Cerrá las versiones anteriores que ocupen los mismos puertos antes de iniciar.

## Compilar cambios de código

El proyecto incluye los fuentes Maven, la web y los JAR para la prueba local. Si modificás los fuentes ejecutá `mvn package` y volvé a abrir el lanzador. El lanzador da prioridad a `target/classes` cuando existe. Las claves de enrutamiento pertenecen al espacio `convitec.web.local`.

Las pruebas del backend en `pruebas/integracion.py` usan cuatro procesos y datos temporales. Python se utiliza únicamente para automatizar pruebas.
