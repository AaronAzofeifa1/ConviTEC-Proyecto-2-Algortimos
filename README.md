Proyecto 2 · CE1103 Algoritmos y Estructuras de Datos 1 · Instituto Tecnológico de Costa Rica

ConviTEC simula una cadena de tiendas de conveniencia con **cuatro sedes independientes**: Liberia, Alajuela, San José y Limón. Cada sede tiene su propio backend en Java, su página web y sus archivos locales. Las sedes se comunican **solo por mensajes** a través de RabbitMQ.

Cada sede permite:
- Consultar su inventario local y agregarle unidades.
- Consultar el catálogo global, con la disponibilidad en las cuatro sedes.
- Registrar pedidos con productos de cualquier sede. Las unidades se reservan por mensajes en la sede que las tiene y se valida que exista ruta hasta el destino.
- Ver los pedidos pendientes y el historial de pedidos.
- Planificar las entregas con Dijkstra (salidas de las 11:00 a.m. y 3:00 p.m.).
- Ver el historial de ventas, el producto estrella y los peores pedidos (rendimiento = monto ÷ minutos de traslado).

---

## 1. Requisitos

| Herramienta | Versión | Para qué |
|---|---|---|
| Java JDK | 11 o superior (probado con OpenJDK 26) | Compilar y ejecutar el backend |
| Apache Maven | 3.8 o superior | Compilar y descargar las dependencias |
| RabbitMQ | 3.x o superior (requiere Erlang) | Intercambiar mensajes entre las sedes |
| Navegador web | Chrome, Edge o Firefox | Usar la interfaz |

Dependencias de Maven (`pom.xml`):
- `com.rabbitmq:amqp-client`: cliente de RabbitMQ.
- `com.google.code.gson:gson`: lectura y escritura de JSON en los archivos y los mensajes.

> Las estructuras de datos (árbol AVL, listas, colas y grafo con matriz de adyacencia) y los algoritmos (Dijkstra y ordenamientos) están implementados por el grupo. No se usan colecciones de Java ni `sort()`.


## 2. Configuración

### 2.1 RabbitMQ
1. Instalar Erlang y después RabbitMQ (https://www.rabbitmq.com/docs/download).
2. Iniciar el servicio de RabbitMQ. En Windows queda como servicio. Para revisarlo: `rabbitmq-diagnostics status`.
3. Por defecto, cada sede se conecta a RabbitMQ en `localhost` con el usuario `guest`.

**Para usar dos computadoras:** RabbitMQ corre en una sola de ellas. En la otra computadora, antes de arrancar cada sede, se indica la dirección de esa máquina:

```powershell
$env:CONVITEC_AMQP_URI = "amqp://USUARIO:CLAVE@IP_DEL_SERVIDOR:5672"
```

> El usuario `guest` solo funciona desde `localhost`. Para conectarse desde otra computadora hay que crear un usuario en RabbitMQ, por ejemplo con `rabbitmqctl add_user convitec clave` y `rabbitmqctl set_permissions -p / convitec ".*" ".*" ".*"`.

### 2.2 Variables de entorno (opcionales)

| Variable | Valor por defecto | Uso |
|---|---|---|
| `CONVITEC_AMQP_URI` | RabbitMQ local | Dirección de RabbitMQ cuando está en otra computadora |
| `CONVITEC_DATOS` | `data` | Carpeta raíz de los archivos de cada sede (`data/<sede>/`) |
| `CONVITEC_SEDES` | `sedes.properties` | Archivo alternativo con las sedes y el inventario inicial |

### 2.3 Sedes
Cada sede tiene un código: `LIB` (Liberia), `ALA` (Alajuela), `SJO` (San José) y `LIM` (Limón). Están en `src/main/resources/sedes.properties`.

### 2.4 Grafo de distribución
Las rutas se cargan desde `rutas.json`, en la raíz del proyecto. Cada entrada tiene `origen`, `destino`, `ruta` y `tiempo_min`. Las sedes aparecen con el sufijo `(Sede)`, por ejemplo `"San José (Sede)"`. Guanacaste (Liberia y Cañas) forma un componente aislado: Liberia puede pedir productos a las otras sedes, pero solo entrega en destinos alcanzables desde Liberia.


## 3 Ejecutar

### 3.1 Las cuatro sedes
Cada sede es una instancia independiente con su propio puerto web y su propia carpeta de datos. Abrir una terminal por sede:

```powershell
mvn exec:java "-Dexec.mainClass=convitec.web.Servidor" "-Dexec.args=Liberia 8082"
mvn exec:java "-Dexec.mainClass=convitec.web.Servidor" "-Dexec.args=Alajuela 8081"
mvn exec:java "-Dexec.mainClass=convitec.web.Servidor" "-Dexec.args='San José' 8080"
mvn exec:java "-Dexec.mainClass=convitec.web.Servidor" "-Dexec.args=Limón 8083"
```

| Sede | Página web |
|---|---|
| San José | http://localhost:8080 |
| Alajuela | http://localhost:8081 |
| Liberia | http://localhost:8082 |
| Limón | http://localhost:8083 |


**En dos computadoras:** por ejemplo, Liberia y Alajuela en la computadora A (donde corre RabbitMQ), y San José y Limón en la computadora B, con `CONVITEC_AMQP_URI` apuntando a la computadora A. Las cuatro sedes participan en la comunicación, incluida Liberia, aunque esté aislada en el grafo de entregas.

Ramas: `main` (versión estable), `development` (integración) y una rama `feature/...` por integrante.
