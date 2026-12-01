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
        try (Connection conexion = fabrica.newConnection();
             Channel canal = conexion.createChannel()) {
            canal.exchangeDeclare(EXCHANGE, "direct", true);
            if (servidor) {
                atender(canal, origen, Integer.parseInt(sedes.getProperty(origen).trim()));
            } else {
                enviar(canal, solicitud);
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

    private static void atender(Channel canal, String sede, int cantidadInicial) throws Exception {
        InventoryService inventario = new InventoryService();
        inventario.registerProduct(new Product(CAFE, "Café", "Paquete de café",
                "Alimentos", new BigDecimal("2500")), cantidadInicial);
        ServicioReservas servicio = new ServicioReservas(sede, inventario);
        // La cola exclusiva evita dos proveedores independientes para la misma prueba.
        String cola = canal.queueDeclare("convitec.prueba.inventario." + sede, false, true, true, null).getQueue();
        canal.queueBind(cola, EXCHANGE, "sede." + sede);
        canal.basicQos(1);
        CountDownLatch fin = new CountDownLatch(1);
        canal.addShutdownListener(causa -> fin.countDown());
        canal.basicConsume(cola, false, (etiqueta, entrega) -> {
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
            canal.basicPublish("", buzon, null, bytes(respuesta));
            canal.basicAck(tag, false);
            InventoryItem cafe = inventario.getItem(CAFE);
            System.out.printf("%s | %s | %s | café: existencias=%d, apartadas=%d, disponibles=%d%n",
                    sede, respuesta.idPedido, respuesta.payload.resultado, cafe.getQuantity(),
                    cafe.getReservedQuantity(), cafe.getAvailableQuantity());
        }, etiqueta -> fin.countDown());
        System.out.printf("%s lista. Existencias de café: %d. Ctrl+C para salir.%n", sede, cantidadInicial);
        fin.await();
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

    private static void enviar(Channel canal, Mensaje m) throws Exception {
        String ruta = "sede." + m.destino;
        String buzon = canal.queueDeclare().getQueue();
        CompletableFuture<String> recibida = new CompletableFuture<>();
        canal.basicConsume(buzon, true, (etiqueta, entrega) ->
                recibida.complete(new String(entrega.getBody(), StandardCharsets.UTF_8)),
                etiqueta -> recibida.cancel(false));
        canal.addReturnListener(retorno -> recibida.completeExceptionally(
                new IOException("No hay cola para " + ruta + ". Iniciá esa sede primero.")));
        AMQP.BasicProperties propiedades = new AMQP.BasicProperties.Builder()
                .replyTo(buzon).contentType("application/json").build();
        canal.basicPublish(EXCHANGE, ruta, true, propiedades, bytes(m));
        System.out.println(recibida.get(5, TimeUnit.SECONDS));
    }

    private static byte[] bytes(Mensaje m) {
        return JSON.toJson(m).getBytes(StandardCharsets.UTF_8);
    }
}
