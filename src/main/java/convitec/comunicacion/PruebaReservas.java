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
    private static final String CAFE = "CAFE-01";

    public static void main(String[] args) throws Exception {
        Properties sedes = cargarSedes();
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
        if (!servidor && !cliente) {
            throw new IllegalArgumentException("Usá: sede CODIGO | enviar ORIGEN DESTINO PEDIDO "
                    + "CANTIDAD [PRODUCTO [RESERVA]] | enviar ORIGEN DESTINO PEDIDO confirmar/liberar [RESERVA]");
        }
        String origen = codigo(sedes, args[1]);
        Mensaje solicitud = servidor ? null : solicitud(origen, codigo(sedes, args[2]),
                Arrays.copyOfRange(args, 3, args.length));
        ConnectionFactory fabrica = new ConnectionFactory();
        String uri = System.getenv("CONVITEC_AMQP_URI");
        if (uri != null && !uri.isBlank()) {
            fabrica.setUri(uri);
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
            try (Connection conexion = fabrica.newConnection(); Channel canal = conexion.createChannel()) {
                canal.exchangeDeclare(EXCHANGE, "direct", true);
                atender(conexion, canal, origen, Integer.parseInt(sedes.getProperty(origen).trim()), carpeta);
            }
        }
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
                                Path carpeta) throws Exception {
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
        canal.basicQos(1);
        CountDownLatch fin = new CountDownLatch(1);
        canal.addShutdownListener(causa -> fin.countDown());
        AtomicReference<IOException> fallo = new AtomicReference<>();
        canal.basicConsume(cola, false, "", false, true, null, (etiqueta, entrega) -> {
            long tag = entrega.getEnvelope().getDeliveryTag();
            String buzon = entrega.getProperties().getReplyTo();
            if (buzon == null || buzon.isBlank()) {
                canal.basicReject(tag, false);
                return;
            }
            Mensaje respuesta;
            try {
                String texto = new String(entrega.getBody(), StandardCharsets.UTF_8);
                respuesta = servicio.procesar(JSON.fromJson(texto, Mensaje.class));
            } catch (JsonParseException | IllegalArgumentException ex) {
                System.err.println("Mensaje inválido: " + ex.getMessage());
                canal.basicReject(tag, false);
                return;
            }
            try {
                servicio.guardar(archivo);
                canal.basicPublish("", buzon, null, bytes(respuesta));
                canal.basicAck(tag, false);
            } catch (IOException ex) {
                // No admitir otra operación sobre cambios en memoria sin guardar.
                fallo.set(ex);
                fin.countDown();
                return;
            }
            InventoryItem cafe = inventario.getItem(CAFE);
            System.out.printf("%s | %s | %s | café: existencias=%d, apartadas=%d, disponibles=%d%n",
                    sede, respuesta.idPedido, respuesta.payload.resultado, cafe.getQuantity(),
                    cafe.getReservedQuantity(), cafe.getAvailableQuantity());
        }, etiqueta -> fin.countDown());
        InventoryItem inicial = inventario.getItem(CAFE);
        System.out.printf("%s lista. Existencias=%d, apartadas=%d, disponibles=%d. Archivo: %s%n",
                sede, inicial.getQuantity(), inicial.getReservedQuantity(), inicial.getAvailableQuantity(), archivo);
        do {
            if (fallo.get() != null) throw fallo.get();
            try {
                SalidaPendiente.tramitar(carpeta, null, m -> enviar(conexion, m));
            } catch (Exception ex) {
                System.err.println("Envío pendiente en " + sede + ": " + ex.getMessage());
            }
        } while (!fin.await(5, TimeUnit.SECONDS));
        if (fallo.get() != null) throw fallo.get();
    }

    private static Mensaje solicitud(String origen, String destino, String[] argumentos) {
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

    private static Mensaje enviar(Connection conexion, Mensaje m) throws Exception {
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
