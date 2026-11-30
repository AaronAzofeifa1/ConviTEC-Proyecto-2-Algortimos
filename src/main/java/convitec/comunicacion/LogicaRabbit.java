package convitec.comunicacion;

import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

public class LogicaRabbit {

    private static final String COLA_SAN_JOSE = "convitec.prueba.sanjose";

    public static void main(String[] args) throws Exception {
        if (args.length != 1 ||
                !(args[0].equals("sanjose") || args[0].equals("liberia"))) {
            System.out.println("Indicá la sede: sanjose o liberia.");
            return;
        }

        ConnectionFactory fabrica = new ConnectionFactory();
        fabrica.setHost("localhost");
        fabrica.setPort(5672);

        try (Connection conexion = fabrica.newConnection();
             Channel canal = conexion.createChannel()) {

            if (args[0].equals("sanjose")) {
                ejecutarSanJose(canal);
            } else {
                ejecutarLiberia(canal);
            }
        }
    }

    private static void ejecutarSanJose(Channel canal) throws Exception {
        // San José abre su buzón y espera el saludo de Liberia.
        canal.queueDeclare(COLA_SAN_JOSE, false, true, true, null);
        CompletableFuture<String> direccionParaResponder = new CompletableFuture<>();

        canal.basicConsume(COLA_SAN_JOSE, true, (etiqueta, mensaje) -> {
            String saludo = new String(mensaje.getBody(), StandardCharsets.UTF_8);
            System.out.println("San José recibió: " + saludo);
            direccionParaResponder.complete(mensaje.getProperties().getReplyTo());
        }, etiqueta -> direccionParaResponder.cancel(false));

        System.out.println("San José está esperando un mensaje...");

        // Liberia incluye en el mensaje la dirección de su buzón de respuesta.
        String colaDeLiberia = direccionParaResponder.get();
        String respuesta = "Saludo recibido en San José";
        canal.basicPublish("", colaDeLiberia, null,
                respuesta.getBytes(StandardCharsets.UTF_8));

        System.out.println("San José envió su respuesta.");
    }

    private static void ejecutarLiberia(Channel canal) throws Exception {
        // Liberia crea un buzón temporal para escuchar la respuesta.
        String colaDeRespuesta = canal.queueDeclare().getQueue();
        CompletableFuture<String> respuesta = new CompletableFuture<>();

        canal.basicConsume(colaDeRespuesta, true, (etiqueta, mensaje) -> {
            String texto = new String(mensaje.getBody(), StandardCharsets.UTF_8);
            respuesta.complete(texto);
        }, etiqueta -> respuesta.cancel(false));

        AMQP.BasicProperties propiedades = new AMQP.BasicProperties.Builder()
                .replyTo(colaDeRespuesta)
                .build();

        String saludo = "Hola desde Liberia";
        canal.basicPublish("", COLA_SAN_JOSE, propiedades,
                saludo.getBytes(StandardCharsets.UTF_8));

        System.out.println("Liberia envió: " + saludo);
        String textoRecibido = respuesta.get(15, TimeUnit.SECONDS);
        System.out.println("Liberia recibió: " + textoRecibido);
    }
}