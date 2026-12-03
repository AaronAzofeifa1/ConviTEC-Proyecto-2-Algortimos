package convitec.comunicacion;

import com.convitec.model.InventoryItem;
import com.convitec.model.Product;
import com.convitec.service.InventoryService;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.atomic.AtomicReference;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.Properties;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public final class PruebaReservas {
    private static final Gson JSON = new Gson();
    private static final String EXCHANGE = "convitec";
    private static final String GLOBAL = "inventario.global";
    private static final String CAFE = "CAFE-01";

    public static void main(String[] args) throws Exception {
        Properties sedes = cargarSedes();
        if (args.length >= 2 && Pedidos.esComando(args[0])) {
            Pedidos.ejecutar(codigo(sedes, args[1]), args);
            return;
        }
        if (args.length >= 2 && (args[0].equals("alta") || args[0].equals("reponer"))) {
            String sede = codigo(sedes, args[1]);
            boolean alta = args[0].equals("alta");
            if (args.length != (alta ? 9 : 5))
                throw new IllegalArgumentException("alta SEDE ID CODIGO CANTIDAD NOMBRE DESCRIPCION CATEGORIA PRECIO | reponer SEDE ID CODIGO CANTIDAD");
            Mensaje m = mensaje(alta ? "AltaProducto" : "Reponer", sede, sede);
            m.idMensaje = "ENT-" + args[2];
            m.payload = new Mensaje.Datos();
            m.payload.codigoProducto = args[3];
            m.payload.cantidad = Integer.parseInt(args[4]);
            if (alta) {
                m.payload.nombre = args[5];
                m.payload.descripcion = args[6];
                m.payload.categoria = args[7];
                m.payload.precio = new BigDecimal(args[8]);
            }
            try (Connection conexion = fabrica().newConnection()) {
                System.out.println(json(enviar(conexion, m)));
            }
            return;
        }
        // Compatibilidad con los comandos de la primera práctica.
        if (args.length == 1 && args[0].equals("sanjose")) {
            args = new String[] {"sede", "SJO"};
        } else if (args.length >= 3 && args[0].equals("liberia")) {
            String[] comando = new String[args.length + 2];
            comando[0] = "enviar";
            comando[1] = "LIB";
            comando[2] = "SJO";
            System.arraycopy(args, 1, comando, 3, args.length - 1);
            args = comando;
        }

        boolean servidor = args.length == 2 && args[0].equals("sede");
        boolean cliente = args.length >= 5 && args.length <= 7 && args[0].equals("enviar");
        boolean consulta = args.length == 2 && args[0].equals("catalogo");
        if (!consulta && !servidor && !cliente) {
            throw new IllegalArgumentException("Usá: sede CODIGO | catalogo CODIGO | enviar ORIGEN DESTINO PEDIDO "
                    + "CANTIDAD [PRODUCTO [RESERVA]] | enviar ORIGEN DESTINO PEDIDO confirmar/liberar [RESERVA]");
        }
        String origen = codigo(sedes, args[1]);
        Mensaje solicitud = !cliente ? null : solicitud(origen, codigo(sedes, args[2]),
                Arrays.copyOfRange(args, 3, args.length));
        ConnectionFactory fabrica = fabrica();
        if (consulta) {
            try (Connection conexion = fabrica.newConnection()) {
                Mensaje r = enviar(conexion, mensaje("ConsultarCatalogo", origen, origen));
                for (InventarioGlobal.Vista v : r.catalogo) {
                    if (v.version == null) System.out.println(v.sede + " | sin información");
                    else if (v.productos.length == 0) System.out.println(v.sede + " | catálogo vacío");
                    else for (InventarioGlobal.Articulo a : v.productos)
                        System.out.printf("%s | %s | %s | %s CRC | disponibles=%d | versión=%d%n",
                                v.sede, a.codigo, a.nombre, a.precio.toPlainString(), a.disponible, v.version);
                }
            }
            return;
        }
        Path carpeta = ArchivoJson.carpeta(origen);
        if (!servidor) {
            SalidaPendiente.tramitar(carpeta, solicitud, m -> {
                try (Connection conexion = fabrica.newConnection()) {
                    return enviar(conexion, m);
                }
            });
            return;
        }
        try (FileChannel bloqueo = FileChannel.open(carpeta.resolve("inventario.lock"),
                     StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             FileLock turno = bloqueo.tryLock()) {
            if (turno == null) throw new IOException("Ya hay un servidor usando " + carpeta);
            fabrica.setAutomaticRecoveryEnabled(false);
            while (true) {
                Connection activa;
                try {
                    activa = fabrica.newConnection();
                } catch (java.net.ConnectException | java.util.concurrent.TimeoutException ex) {
                    System.err.println("Esperando la conexión a RabbitMQ en " + origen);
                    Thread.sleep(3000);
                    continue;
                }
                try (Connection conexion = activa; Channel canal = conexion.createChannel()) {
                    canal.exchangeDeclare(EXCHANGE, "direct", true);
                    atender(conexion, canal, origen, Integer.parseInt(sedes.getProperty(origen).trim()), carpeta, sedes);
                    if (conexion.isOpen()) throw new IOException("Se cerró el consumidor de " + origen);
                } catch (com.rabbitmq.client.ShutdownSignalException ex) {
                    if (!ex.isHardError()) throw ex;
                }
            }
        }
    }

    static ConnectionFactory fabrica() throws Exception {
        ConnectionFactory fabrica = new ConnectionFactory();
        String uri = System.getenv("CONVITEC_AMQP_URI");
        if (uri != null && !uri.isBlank()) {
            fabrica.setUri(uri);
        }
        return fabrica;
    }

    private static Properties cargarSedes() throws IOException {
        Properties sedes = new Properties();
        String archivo = System.getenv("CONVITEC_SEDES");
        try (InputStream entrada = archivo == null || archivo.isBlank()
                ? PruebaReservas.class.getResourceAsStream("/sedes.properties")
                : Files.newInputStream(Path.of(archivo))) {
            if (entrada == null) {
                throw new IOException("Falta sedes.properties en src/main/resources.");
            }
            sedes.load(entrada);
        }
        return sedes;
    }

    private static String codigo(Properties sedes, String valor) {
        String codigo = valor.trim().toUpperCase(Locale.ROOT);
        if (!sedes.containsKey(codigo)) {
            throw new IllegalArgumentException("Sede desconocida: " + codigo);
        }
        return codigo;
    }

    private static void atender(Connection conexion, Channel canal, String sede, int cantidadInicial,
                                Path carpeta, Properties sedes) throws Exception {
        Path archivo = carpeta.resolve("inventario.json");
        InventoryService inventario = new InventoryService();
        ServicioReservas servicio;
        if (Files.notExists(archivo)) {
            inventario.registerProduct(new Product(CAFE, "Café", "Paquete de café",
                    "Alimentos", new BigDecimal("2500")), cantidadInicial);
            servicio = new ServicioReservas(sede, inventario);
            servicio.guardar(archivo);
        } else {
            servicio = ServicioReservas.recuperar(archivo, sede, inventario);
        }
        // Un único consumidor por sede. La cola sobrevive a un cierre de la aplicación.
        String cola = canal.queueDeclare("convitec.persistencia." + sede, true, false, false, null).getQueue();
        canal.queueBind(cola, EXCHANGE, "sede." + sede);
        canal.queueBind(cola, EXCHANGE, GLOBAL);
        InventarioGlobal global = new InventarioGlobal(carpeta, sede, sedes);
        // Publicar después del bind: las respuestas quedan en la cola aunque aún no escuchemos.
        difundir(canal, "EnviarInventario", sede, GLOBAL, servicio.vistaLocal());
        difundir(canal, "SolicitarInventario", sede, GLOBAL, null);
        canal.basicQos(1);
        CountDownLatch fin = new CountDownLatch(1);
        canal.addShutdownListener(causa -> fin.countDown());
        AtomicReference<IOException> fallo = new AtomicReference<>();
        canal.basicConsume(cola, false, "", false, true, null, (etiqueta, entrega) -> {
            long tag = entrega.getEnvelope().getDeliveryTag();
            String buzon = entrega.getProperties().getReplyTo();
            try {
                Mensaje m = JSON.fromJson(new String(entrega.getBody(), StandardCharsets.UTF_8), Mensaje.class);
                if (m == null || m.tipo == null || m.origen == null || !sedes.containsKey(m.origen))
                    throw new IllegalArgumentException("Emisor o tipo inválido.");
                switch (m.tipo) {
                    case "AltaProducto":
                    case "Reponer": {
                        Mensaje respuesta;
                        try {
                            respuesta = servicio.entrada(m);
                        } catch (IllegalArgumentException | ArithmeticException ex) {
                            respuesta = mensaje("EntradaRechazada", sede, m.origen);
                            respuesta.payload = new Mensaje.Datos();
                            respuesta.payload.resultado = "rechazada";
                            respuesta.payload.motivo = ex.getMessage();
                        }
                        servicio.guardar(archivo);
                        difundir(canal, "ActualizarDisponibilidad", sede, GLOBAL, servicio.vistaLocal());
                        responder(canal, buzon, respuesta);
                        break;
                    }
                    case "ActualizarDisponibilidad":
                    case "EnviarInventario":
                        if (GLOBAL.equals(m.destino) || sede.equals(m.destino)) global.recibir(m.inventario, m.origen);
                        break;
                    case "SolicitarInventario":
                        if (!sede.equals(m.origen) && (GLOBAL.equals(m.destino) || sede.equals(m.destino)))
                            difundir(canal, "EnviarInventario", sede, m.origen, servicio.vistaLocal());
                        break;
                    case "ConsultarCatalogo": {
                        if (!sede.equals(m.destino)) throw new IllegalArgumentException("Destino inválido.");
                        Mensaje r = mensaje("CatalogoGlobal", sede, m.origen);
                        r.catalogo = global.consultar(servicio.vistaLocal());
                        responder(canal, buzon, r);
                        break;
                    }
                    default: {
                        if (buzon == null || buzon.isBlank()) throw new IllegalArgumentException("Falta replyTo.");
                        long anterior = servicio.version();
                        Mensaje respuesta = servicio.procesar(m);
                        servicio.guardar(archivo);
                        if (servicio.version() != anterior)
                            difundir(canal, "ActualizarDisponibilidad", sede, GLOBAL, servicio.vistaLocal());
                        responder(canal, buzon, respuesta);
                        InventoryItem cafe = inventario.getItem(CAFE);
                        System.out.printf("%s | %s | %s | café: existencias=%d, apartadas=%d, disponibles=%d%n",
                                sede, respuesta.idPedido, respuesta.payload.resultado, cafe.getQuantity(),
                                cafe.getReservedQuantity(), cafe.getAvailableQuantity());
                        break;
                    }
                }
                canal.basicAck(tag, false);
            } catch (JsonParseException | IllegalArgumentException ex) {
                System.err.println("Mensaje inválido: " + ex.getMessage());
                canal.basicReject(tag, false);
            } catch (IOException ex) {
                fallo.set(ex);
                fin.countDown();
            }
        }, etiqueta -> fin.countDown());
        InventoryItem inicial = inventario.getItem(CAFE);
        System.out.printf("%s lista. Existencias=%d, apartadas=%d, disponibles=%d. Archivo: %s%n",
                sede, inicial.getQuantity(), inicial.getReservedQuantity(), inicial.getAvailableQuantity(), archivo);
        do {
            if (fallo.get() != null) throw fallo.get();
            try {
                Pedidos.recuperar(conexion, sede, carpeta);
                SalidaPendiente.tramitar(carpeta, null, m -> enviar(conexion, m));
            } catch (Exception ex) {
                System.err.println("Envío pendiente en " + sede + ": " + ex.getMessage());
            }
        } while (!fin.await(5, TimeUnit.SECONDS));
        if (fallo.get() != null) throw fallo.get();
    }

    static Mensaje mensaje(String tipo, String origen, String destino) {
        Mensaje m = new Mensaje();
        m.tipo = tipo;
        m.idMensaje = java.util.UUID.randomUUID().toString();
        m.origen = origen;
        m.destino = destino;
        return m;
    }

    private static void responder(Channel canal, String buzon, Mensaje respuesta) throws IOException {
        if (buzon == null || buzon.isBlank()) throw new IllegalArgumentException("Falta replyTo.");
        canal.basicPublish("", buzon, null, bytes(respuesta));
    }

    private static void difundir(Channel canal, String tipo, String origen, String destino,
                                 InventarioGlobal.Vista vista) throws IOException {
        Mensaje m = mensaje(tipo, origen, destino);
        m.inventario = vista;
        String ruta = GLOBAL.equals(destino) ? GLOBAL : "sede." + destino;
        canal.basicPublish(EXCHANGE, ruta, new AMQP.BasicProperties.Builder()
                .deliveryMode(2).contentType("application/json").build(), bytes(m));
    }

    static Mensaje solicitud(String origen, String destino, String[] argumentos) {
        Mensaje m = new Mensaje();
        m.origen = origen;
        m.destino = destino;
        m.idPedido = argumentos[0];
        String operacion = argumentos[1];
        m.payload = new Mensaje.Datos();
        m.payload.idReserva = "RES-" + m.idPedido + "-01";
        if (operacion.equals("confirmar") || operacion.equals("liberar")) {
            if (argumentos.length > 3) {
                throw new IllegalArgumentException("Después de confirmar/liberar solo se admite el idReserva.");
            }
            m.tipo = operacion.equals("confirmar") ? "ConfirmarReserva" : "LiberarReserva";
            if (argumentos.length == 3) {
                m.payload.idReserva = argumentos[2];
            }
        } else {
            m.tipo = "SolicitarReserva";
            m.payload.cantidad = Integer.parseInt(operacion);
            m.payload.codigoProducto = argumentos.length >= 3 ? argumentos[2] : CAFE;
            if (argumentos.length == 4) {
                m.payload.idReserva = argumentos[3];
            }
        }
        m.idMensaje = m.tipo + "-" + m.payload.idReserva;
        return m;
    }

    static String json(Mensaje m) { return JSON.toJson(m); }

    static Mensaje enviar(Connection conexion, Mensaje m) throws Exception {
        try (Channel canal = conexion.createChannel()) {
            canal.exchangeDeclare(EXCHANGE, "direct", true);
            return intercambiar(canal, m);
        }
    }

    private static Mensaje intercambiar(Channel canal, Mensaje m) throws Exception {
        String ruta = "sede." + m.destino;
        String buzon = canal.queueDeclare().getQueue();
        CompletableFuture<String> recibida = new CompletableFuture<>();
        canal.basicConsume(buzon, true, (etiqueta, entrega) ->
                recibida.complete(new String(entrega.getBody(), StandardCharsets.UTF_8)),
                etiqueta -> recibida.cancel(false));
        canal.addReturnListener(retorno -> recibida.completeExceptionally(
                new IOException("No hay cola para " + ruta + ". Iniciá esa sede primero.")));
        AMQP.BasicProperties propiedades = new AMQP.BasicProperties.Builder()
                .deliveryMode(2).replyTo(buzon).contentType("application/json").build();
        canal.basicPublish(EXCHANGE, ruta, true, propiedades, bytes(m));
        return JSON.fromJson(recibida.get(5, TimeUnit.SECONDS), Mensaje.class);
    }

    private static byte[] bytes(Mensaje m) {
        return JSON.toJson(m).getBytes(StandardCharsets.UTF_8);
    }
}
