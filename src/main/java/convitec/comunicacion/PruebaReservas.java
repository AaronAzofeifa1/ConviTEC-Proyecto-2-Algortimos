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
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public final class PruebaReservas {
    private static final Gson JSON = new Gson();
    private static final String EXCHANGE = "convitec";
    private static final String RUTA = "sede.SJO";
    private static final String CAFE = "CAFE-01";

    public static void main(String[] args) throws Exception {
        boolean servidor = args.length == 1 && args[0].equals("sanjose");
        if (!servidor && (args.length < 3 || args.length > 5 || !args[0].equals("liberia"))) {
            System.out.println("sanjose | liberia PEDIDO CANTIDAD [PRODUCTO [RESERVA]]"
                    + " | liberia PEDIDO confirmar/liberar [RESERVA]");
            return;
        }
        Mensaje solicitud = servidor ? null : solicitud(args);
        ConnectionFactory fabrica = new ConnectionFactory();
        fabrica.setHost("localhost");
        try (Connection conexion = fabrica.newConnection();
             Channel canal = conexion.createChannel()) {
            canal.exchangeDeclare(EXCHANGE, "direct", true);
            if (servidor) {
                atender(canal);
            } else {
                enviar(canal, solicitud);
            }
        }
    }

    private static void atender(Channel canal) throws Exception {
        InventoryService inventario = new InventoryService();
        inventario.registerProduct(new Product(CAFE, "Café", "Paquete de café",
                "Alimentos", new BigDecimal("2500")), 5);
        ServicioReservas servicio = new ServicioReservas("SJO", inventario);
        // La cola exclusiva evita dos proveedores independientes para la misma prueba.
        String cola = canal.queueDeclare("convitec.prueba.inventario.SJO", false, true, true, null).getQueue();
        canal.queueBind(cola, EXCHANGE, RUTA);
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
            System.out.printf("%s | %s | café: existencias=%d, apartadas=%d, disponibles=%d%n",
                    respuesta.idPedido, respuesta.payload.resultado, cafe.getQuantity(),
                    cafe.getReservedQuantity(), cafe.getAvailableQuantity());
        }, etiqueta -> fin.countDown());
        System.out.println("San José listo. Existencias de café: 5. Ctrl+C para salir.");
        fin.await();
    }

    private static Mensaje solicitud(String[] args) {
        Mensaje m = new Mensaje();
        m.origen = "LIB";
        m.destino = "SJO";
        m.idPedido = args[1];
        m.payload = new Mensaje.Datos();
        m.payload.idReserva = "RES-" + m.idPedido + "-01";
        if (args[2].equals("confirmar") || args[2].equals("liberar")) {
            if (args.length > 4) {
                throw new IllegalArgumentException("Usá liberia PEDIDO confirmar/liberar [RESERVA]");
            }
            m.tipo = args[2].equals("confirmar") ? "ConfirmarReserva" : "LiberarReserva";
            if (args.length == 4) {
                m.payload.idReserva = args[3];
            }
        } else {
            m.tipo = "SolicitarReserva";
            m.payload.cantidad = Integer.parseInt(args[2]);
            m.payload.codigoProducto = args.length >= 4 ? args[3] : CAFE;
            if (args.length == 5) {
                m.payload.idReserva = args[4];
            }
        }
        m.idMensaje = m.tipo + "-" + m.payload.idReserva;
        return m;
    }

    private static void enviar(Channel canal, Mensaje m) throws Exception {
        String buzon = canal.queueDeclare().getQueue();
        CompletableFuture<String> recibida = new CompletableFuture<>();
        canal.basicConsume(buzon, true, (etiqueta, entrega) ->
                recibida.complete(new String(entrega.getBody(), StandardCharsets.UTF_8)),
                etiqueta -> recibida.cancel(false));
        canal.addReturnListener(retorno -> recibida.completeExceptionally(
                new IOException("No hay cola para " + RUTA + ". Iniciá primero San José.")));
        AMQP.BasicProperties propiedades = new AMQP.BasicProperties.Builder()
                .replyTo(buzon).contentType("application/json").build();
        canal.basicPublish(EXCHANGE, RUTA, true, propiedades, bytes(m));
        System.out.println(recibida.get(5, TimeUnit.SECONDS));
    }

    private static byte[] bytes(Mensaje m) {
        return JSON.toJson(m).getBytes(StandardCharsets.UTF_8);
    }
}
