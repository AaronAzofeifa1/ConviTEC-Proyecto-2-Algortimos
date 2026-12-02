package convitec.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;

public class Servidor {

    // Manda una respuesta JSON a la página (antes se repetía en cada ruta)
    static void responderJson(HttpExchange exchange, String json) throws IOException {
        byte[] bytes = json.getBytes("UTF-8");
        exchange.getResponseHeaders().add("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(200, bytes.length);
        OutputStream os = exchange.getResponseBody();
        os.write(bytes);
        os.close();
    }

    public static void main(String[] args) throws Exception {
        // ========== CONFIGURACIÓN DE LA SEDE ==========
        String sede = args.length > 0 ? args[0] : "San José";
        int puerto  = args.length > 1 ? Integer.parseInt(args[1]) : 8080;
        HttpServer server = HttpServer.create(new InetSocketAddress(puerto), 0);

        // ========== DATOS DE PRUEBA (compartidos por todas las rutas) - Paola ==========
        String[] nombresSedes = {"Liberia", "Alajuela", "San José", "Limón"};
        String[] codigos    = {"P001","P002","P003","P004","P005","P006","P007","P008","P009","P010","P011","P012"};
        String[] nombres    = {"Onigiri de atún mayo","Onigiri de salmón","Tamago sando","Karaage",
                "Bento de pollo teriyaki","Ramen instantáneo","Té verde embotellado","Bubble Tea",
                "Pocky de fresa","Mochi de matcha","Melon pan","Pudding de caramelo"};
        String[] categorias = {"Comida lista","Comida lista","Comida lista","Comida caliente",
                "Comida lista","Instantáneos","Bebidas","Bebidas",
                "Snacks","Postres","Panadería","Postres"};
        String[] descripciones = {"Triángulo de arroz con alga nori","Arroz con salmón a la parrilla",
                "Sándwich de huevo cremoso","Pollo frito japonés, 5 piezas","Caja con arroz, pollo y vegetales",
                "Fideos sabor tonkotsu","Té verde frío sin azúcar, 500 ml","Té con bolitas de tapioca",
                "Palitos de galleta con cobertura","Pastelito de arroz relleno","Pan dulce con costra crujiente",
                "Flan japonés estilo pudin"};
        int[] precios = {1200,1400,1800,2200,3500,1500,900,1300,1100,1000,1200,1400};
        // fila = producto, columna = sede (Liberia, Alajuela, San José, Limón)
        int[][] existencias = {
                {10, 5,24, 0}, { 8, 0,15, 6}, { 0,12, 9, 4}, { 5, 7, 0,10},
                { 3, 0, 8, 2}, {20,15,30,18}, {25,10,40,12}, { 0, 6,14, 0},
                {12, 9,20, 7}, { 4, 0,11, 5}, { 9, 8, 0, 3}, { 6, 4,10, 0}
        };

        // Buscar en qué columna está esta sede
        int indiceSede = 2; // por defecto San José
        for (int s = 0; s < nombresSedes.length; s++) {
            if (nombresSedes[s].equals(sede)) indiceSede = s;
        }
        final int colSede = indiceSede;

        // ========== PEDIDOS PENDIENTES (datos de prueba) - Paola ==========
        // Arreglos nativos paralelos (el profe no permite ArrayList):
        // la posición i es el mismo pedido en todos los arreglos
        String[] pendientesDestino = new String[100];
        String[] pendientesDetalle = new String[100];
        int[]    pendientesTotal   = new int[100];
        String[] pendientesFecha   = new String[100];
        int[] totalPendientes = {0};

        // ========== RUTA: prueba ==========
        server.createContext("/api/hola", exchange -> {
            responderJson(exchange, "{\"mensaje\":\"Hola desde ConviTEC\"}");
        });

        // ========== RUTA: datos de la sede ==========
        server.createContext("/api/sede", exchange -> {
            responderJson(exchange, "{\"nombre\":\"" + sede + "\"}");
        });

        // ========== RUTA: inventario local (solo esta sede) ==========
        server.createContext("/api/inventario", exchange -> {
            StringBuilder json = new StringBuilder("[");
            for (int i = 0; i < codigos.length; i++) {
                if (i > 0) json.append(",");
                json.append("{\"codigo\":\"").append(codigos[i])
                        .append("\",\"nombre\":\"").append(nombres[i])
                        .append("\",\"precio\":").append(precios[i])
                        .append(",\"cantidad\":").append(existencias[i][colSede]).append("}");
            }
            json.append("]");
            responderJson(exchange, json.toString());
        });

        // ========== RUTA: catálogo global (las 4 sedes) ==========
        server.createContext("/api/catalogo", exchange -> {
            StringBuilder json = new StringBuilder("[");
            for (int i = 0; i < codigos.length; i++) {
                if (i > 0) json.append(",");
                json.append("{\"codigo\":\"").append(codigos[i])
                        .append("\",\"nombre\":\"").append(nombres[i])
                        .append("\",\"descripcion\":\"").append(descripciones[i])
                        .append("\",\"categoria\":\"").append(categorias[i])
                        .append("\",\"precio\":").append(precios[i])
                        .append(",\"sedes\":[");
                for (int s = 0; s < 4; s++) {
                    if (s > 0) json.append(",");
                    json.append(existencias[i][s]);
                }
                json.append("]}");
            }
            json.append("]");
            responderJson(exchange, json.toString());
        });

        // ========== RUTA: registrar pedido ==========
        // Simulación: reemplazar por Dijkstra de la Persona 3
        server.createContext("/api/pedidos", exchange -> {
            String cuerpo = new String(exchange.getRequestBody().readAllBytes(), "UTF-8");

            // Leer destino, detalle y total que manda la página
            String destino = "", detalle = "";
            int totalPedido = 0;
            String[] partes = cuerpo.split("&");
            for (int i = 0; i < partes.length; i++) {
                String[] par = partes[i].split("=", 2);
                String valor = par.length > 1 ? java.net.URLDecoder.decode(par[1], "UTF-8") : "";
                if (par[0].equals("destino")) destino = valor;
                if (par[0].equals("detalle")) detalle = valor;
                if (par[0].equals("total"))   totalPedido = Integer.parseInt(valor);
            }

            String[] guanacaste = {"Liberia", "Cañas"};
            boolean destinoEnGuanacaste = false;
            for (int i = 0; i < guanacaste.length; i++) {
                if (guanacaste[i].equals(destino)) destinoEnGuanacaste = true;
            }
            boolean sedeEnGuanacaste = sede.equals("Liberia");
            boolean alcanzable = (destinoEnGuanacaste == sedeEnGuanacaste);

            String json;
            if (!alcanzable) {
                json = "{\"aceptado\":false,\"mensaje\":\"Pedido rechazado: no existe ruta desde la sede "
                        + sede + " hasta " + destino + ". Guanacaste está aislado del resto de la red.\"}";
            } else if (totalPendientes[0] >= pendientesDestino.length) {
                // Caso borde: la libreta está llena
                json = "{\"aceptado\":false,\"mensaje\":\"No se pueden registrar más pedidos pendientes.\"}";
            } else {
                // Guardar el pedido aceptado en pendientes
                int n = totalPendientes[0];
                pendientesDestino[n] = destino;
                pendientesDetalle[n] = detalle;
                pendientesTotal[n]   = totalPedido;
                pendientesFecha[n]   = java.time.LocalDateTime.now()
                        .format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
                totalPendientes[0]++;
                json = "{\"aceptado\":true,\"mensaje\":\"Pedido aceptado. Se entregará en " + destino + ".\"}";
            }
            responderJson(exchange, json);
        });

        // ========== RUTA: pedidos pendientes ==========
        server.createContext("/api/pendientes", exchange -> {
            StringBuilder json = new StringBuilder("[");
            for (int i = 0; i < totalPendientes[0]; i++) {
                if (i > 0) json.append(",");
                json.append("{\"numero\":").append(i + 1)
                        .append(",\"fecha\":\"").append(pendientesFecha[i])
                        .append("\",\"destino\":\"").append(pendientesDestino[i])
                        .append("\",\"detalle\":\"").append(pendientesDetalle[i])
                        .append("\",\"total\":").append(pendientesTotal[i]).append("}");
            }
            json.append("]");
            responderJson(exchange, json.toString());
        });

        // ========== RUTA: archivos de la página ==========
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
        System.out.println("Sede " + sede + " en http://localhost:" + puerto);
    }
}
