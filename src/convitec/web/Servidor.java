package convitec.web;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.io.OutputStream;

public class Servidor {
    public static void main(String[] args) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);

        server.createContext("/api/hola", exchange -> {
            String json = "{\"mensaje\":\"Hola desde ConviTEC\"}";
            byte[] bytes = json.getBytes("UTF-8");
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
            exchange.sendResponseHeaders(200, bytes.length);
            OutputStream os = exchange.getResponseBody();
            os.write(bytes);
            os.close();
        });
        server.createContext("/", exchange -> {
            String ruta = exchange.getRequestURI().getPath();
            if (ruta.equals("/")) ruta = "/index.html";
            java.io.File archivo = new java.io.File("web" + ruta);
            if (!archivo.exists()) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            byte[] bytes = java.nio.file.Files.readAllBytes(archivo.toPath());
            exchange.sendResponseHeaders(200, bytes.length);
            OutputStream os = exchange.getResponseBody();
            os.write(bytes);
            os.close();
        });

        server.start();
        System.out.println("Servidor en http://localhost:8080");
    }
}