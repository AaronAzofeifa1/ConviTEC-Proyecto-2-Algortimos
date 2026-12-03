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

    // Lee un parámetro del cuerpo que manda la página ("a=1&b=2"). Devuelve "" si no viene.
    static String leerParametro(String cuerpo, String nombre) throws IOException {
        String[] partes = cuerpo.split("&");
        for (int i = 0; i < partes.length; i++) {
            String[] par = partes[i].split("=", 2);
            if (par[0].equals(nombre) && par.length > 1) {
                return java.net.URLDecoder.decode(par[1], "UTF-8");
            }
        }
        return "";
    }

    // Fecha y hora actual con el mismo formato en todo el sistema
    static String ahora() {
        return java.time.LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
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
        int[]    pendientesNumero  = new int[100];   // número del pedido en el historial
        String[] pendientesLineas  = new String[100]; // "P004:2,P006:1" (código:cantidad)
        int[] totalPendientes = {0};

        // ========== HISTORIAL DE PEDIDOS - Paola ==========
        // Guarda TODOS los pedidos de la sede, sin importar su estado.
        // El pedido número N siempre queda en la posición N-1.
        int[]    histNumero  = new int[100];
        String[] histFecha   = new String[100];
        String[] histDestino = new String[100];
        String[] histDetalle = new String[100];
        int[]    histTotal   = new int[100];
        String[] histEstado  = new String[100];   // Pendiente, Entregado o Rechazado
        String[] histLineas  = new String[100];   // "P004:2,P006:1" (código:cantidad)
        int[] totalHistorial = {0};

        // ========== HISTORIAL DE VENTAS - Paola ==========
        // Una venta nace cuando un pedido se entrega
        int[]    ventaPedido  = new int[100];      // pedido que originó la venta
        String[] ventaFecha   = new String[100];
        String[] ventaDetalle = new String[100];   // productos, cantidades y precio unitario
        int[]    ventaTotal   = new int[100];
        int[]    ventaMinutos = new int[100];      // tiempo de traslado (lo llenará Dijkstra)
        String[] ventaLineas  = new String[100];   // "P004:2,P006:1": para el producto estrella
        int[] totalVentas = {0};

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

        // ========== RUTA: agregar unidades al inventario local - Paola ==========
        // Solo modifica la columna de ESTA sede: cada sede es dueña de su inventario.
        // (Avisar a las otras sedes por RabbitMQ le toca a la parte de mensajería.)
        server.createContext("/api/inventario/agregar", exchange -> {
            String cuerpo = new String(exchange.getRequestBody().readAllBytes(), "UTF-8");
            String codigo = leerParametro(cuerpo, "codigo");
            int cantidad;
            try {
                cantidad = Integer.parseInt(leerParametro(cuerpo, "cantidad"));
            } catch (NumberFormatException e) {   // caso borde: vacío o con letras
                responderJson(exchange, "{\"ok\":false,\"mensaje\":\"La cantidad debe ser un número entero.\"}");
                return;
            }
            if (cantidad <= 0) {                   // caso borde: cero o negativo
                responderJson(exchange, "{\"ok\":false,\"mensaje\":\"La cantidad debe ser mayor a 0.\"}");
                return;
            }

            // Búsqueda lineal del producto por código
            int idx = -1;
            for (int i = 0; i < codigos.length; i++) {
                if (codigos[i].equals(codigo)) idx = i;
            }
            if (idx == -1) {                       // caso borde: producto inexistente
                responderJson(exchange, "{\"ok\":false,\"mensaje\":\"No existe un producto con el código " + codigo + ".\"}");
                return;
            }

            existencias[idx][colSede] += cantidad;
            responderJson(exchange, "{\"ok\":true,\"mensaje\":\"Se agregaron " + cantidad + " unidades de "
                    + nombres[idx] + ". Ahora hay " + existencias[idx][colSede] + ".\"}");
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
            String destino = "", detalle = "", lineas = "";
            int totalPedido = 0;
            String[] partes = cuerpo.split("&");
            for (int i = 0; i < partes.length; i++) {
                String[] par = partes[i].split("=", 2);
                String valor = par.length > 1 ? java.net.URLDecoder.decode(par[1], "UTF-8") : "";
                if (par[0].equals("destino")) destino = valor;
                if (par[0].equals("detalle")) detalle = valor;
                if (par[0].equals("total"))   totalPedido = Integer.parseInt(valor);
                if (par[0].equals("lineas"))  lineas = valor;
            }

            String[] guanacaste = {"Liberia", "Cañas"};
            boolean destinoEnGuanacaste = false;
            for (int i = 0; i < guanacaste.length; i++) {
                if (guanacaste[i].equals(destino)) destinoEnGuanacaste = true;
            }
            boolean sedeEnGuanacaste = sede.equals("Liberia");
            boolean alcanzable = (destinoEnGuanacaste == sedeEnGuanacaste);

            // Caso borde: los arreglos están llenos
            if (totalHistorial[0] >= histNumero.length || totalPendientes[0] >= pendientesDestino.length) {
                responderJson(exchange, "{\"aceptado\":false,\"mensaje\":\"No se pueden registrar más pedidos.\"}");
                return;
            }

            // 1. TODO pedido entra al historial, aceptado o rechazado
            int h = totalHistorial[0];
            int numeroPedido = h + 1;
            histNumero[h]  = numeroPedido;
            histFecha[h]   = ahora();
            histDestino[h] = destino;
            histDetalle[h] = detalle;
            histTotal[h]   = totalPedido;
            histEstado[h]  = alcanzable ? "Pendiente" : "Rechazado";
            histLineas[h]  = lineas;
            totalHistorial[0]++;

            String json;
            if (!alcanzable) {
                json = "{\"aceptado\":false,\"mensaje\":\"Pedido rechazado: no existe ruta desde la sede "
                        + sede + " hasta " + destino + ". Guanacaste está aislado del resto de la red.\"}";
            } else {
                // 2. Si se acepta, además va a pendientes
                int n = totalPendientes[0];
                pendientesNumero[n]  = numeroPedido;
                pendientesDestino[n] = destino;
                pendientesDetalle[n] = detalle;
                pendientesTotal[n]   = totalPedido;
                pendientesFecha[n]   = histFecha[h];
                pendientesLineas[n]  = lineas;
                totalPendientes[0]++;
                json = "{\"aceptado\":true,\"mensaje\":\"Pedido #" + numeroPedido + " aceptado. Se entregará en " + destino + ".\"}";
            }
            responderJson(exchange, json);
        });

        // ========== RUTA: pedidos pendientes ==========
        server.createContext("/api/pendientes", exchange -> {
            StringBuilder json = new StringBuilder("[");
            for (int i = 0; i < totalPendientes[0]; i++) {
                if (i > 0) json.append(",");
                json.append("{\"numero\":").append(pendientesNumero[i])
                        .append(",\"fecha\":\"").append(pendientesFecha[i])
                        .append("\",\"destino\":\"").append(pendientesDestino[i])
                        .append("\",\"detalle\":\"").append(pendientesDetalle[i])
                        .append("\",\"total\":").append(pendientesTotal[i]).append("}");
            }
            json.append("]");
            responderJson(exchange, json.toString());
        });

        // ========== RUTA: entregar un pedido - Paola ==========
        // Temporal: se entrega con un botón. Cuando esté Dijkstra (Persona 3),
        // él elige qué pedido sigue y usa esta misma lógica.
        server.createContext("/api/entregar", exchange -> {
            String cuerpo = new String(exchange.getRequestBody().readAllBytes(), "UTF-8");
            int numero = -1, minutos = 0;
            try { numero = Integer.parseInt(leerParametro(cuerpo, "numero")); } catch (NumberFormatException e) { numero = -1; }
            try { minutos = Integer.parseInt(leerParametro(cuerpo, "minutos")); } catch (NumberFormatException e) { minutos = 0; }
            if (minutos < 0) minutos = 0;   // caso borde: tiempo negativo

            // 1. Buscar el pedido dentro de pendientes
            int pos = -1;
            for (int i = 0; i < totalPendientes[0]; i++) {
                if (pendientesNumero[i] == numero) pos = i;
            }
            if (pos == -1) {   // caso borde: no existe o ya se entregó
                responderJson(exchange, "{\"ok\":false,\"mensaje\":\"El pedido no está pendiente.\"}");
                return;
            }
            if (totalVentas[0] >= ventaPedido.length) {
                responderJson(exchange, "{\"ok\":false,\"mensaje\":\"No se pueden registrar más ventas.\"}");
                return;
            }

            // 2. Registrar la venta
            int v = totalVentas[0];
            ventaPedido[v]  = numero;
            ventaFecha[v]   = ahora();
            ventaDetalle[v] = pendientesDetalle[pos];
            ventaTotal[v]   = pendientesTotal[pos];
            ventaMinutos[v] = minutos;   // temporal: lo escribe el dependiente; luego lo dará Dijkstra
            ventaLineas[v]  = pendientesLineas[pos];
            totalVentas[0]++;

            // 3. Actualizar el estado en el historial (el pedido N está en la posición N-1)
            histEstado[numero - 1] = "Entregado";

            // 4. Sacarlo de pendientes: los que están después se corren una posición a la izquierda
            for (int i = pos; i < totalPendientes[0] - 1; i++) {
                pendientesNumero[i]  = pendientesNumero[i + 1];
                pendientesDestino[i] = pendientesDestino[i + 1];
                pendientesDetalle[i] = pendientesDetalle[i + 1];
                pendientesTotal[i]   = pendientesTotal[i + 1];
                pendientesFecha[i]   = pendientesFecha[i + 1];
                pendientesLineas[i]  = pendientesLineas[i + 1];
            }
            totalPendientes[0]--;

            responderJson(exchange, "{\"ok\":true,\"mensaje\":\"Pedido #" + numero + " entregado.\"}");
        });

        // ========== RUTA: historial de pedidos - Paola ==========
        server.createContext("/api/historial", exchange -> {
            StringBuilder json = new StringBuilder("[");
            for (int i = 0; i < totalHistorial[0]; i++) {
                if (i > 0) json.append(",");
                json.append("{\"numero\":").append(histNumero[i])
                        .append(",\"fecha\":\"").append(histFecha[i])
                        .append("\",\"destino\":\"").append(histDestino[i])
                        .append("\",\"detalle\":\"").append(histDetalle[i])
                        .append("\",\"total\":").append(histTotal[i])
                        .append(",\"estado\":\"").append(histEstado[i]).append("\"}");
            }
            json.append("]");
            responderJson(exchange, json.toString());
        });

        // ========== RUTA: historial de ventas - Paola ==========
        server.createContext("/api/ventas", exchange -> {
            StringBuilder json = new StringBuilder("[");
            for (int i = 0; i < totalVentas[0]; i++) {
                if (i > 0) json.append(",");
                json.append("{\"pedido\":").append(ventaPedido[i])
                        .append(",\"fecha\":\"").append(ventaFecha[i])
                        .append("\",\"detalle\":\"").append(ventaDetalle[i])
                        .append("\",\"total\":").append(ventaTotal[i])
                        .append(",\"minutos\":").append(ventaMinutos[i]).append("}");
            }
            json.append("]");
            responderJson(exchange, json.toString());
        });

        // ========== RUTA: estadísticas - Paola ==========
        // Producto estrella: el que más ingresos generó (unidades vendidas × precio unitario).
        // Peores pedidos: entregados con menor rendimiento = monto / minutos de traslado.
        server.createContext("/api/estadisticas", exchange -> {
            // ---- 1. Producto estrella ----
            // Un acumulador por producto: la posición i es el producto codigos[i]
            int[] ingresosPorProducto = new int[codigos.length];
            int[] unidadesPorProducto = new int[codigos.length];
            for (int v = 0; v < totalVentas[0]; v++) {
                if (ventaLineas[v] == null || ventaLineas[v].isEmpty()) continue;
                String[] lineas = ventaLineas[v].split(",");          // ["P004:2", "P006:1"]
                for (int l = 0; l < lineas.length; l++) {
                    String[] codCant = lineas[l].split(":");          // ["P004", "2"]
                    if (codCant.length != 2) continue;               // caso borde: línea mal formada
                    int idx = -1;                                     // búsqueda lineal del código
                    for (int p = 0; p < codigos.length; p++) {
                        if (codigos[p].equals(codCant[0])) idx = p;
                    }
                    if (idx == -1) continue;                         // caso borde: producto inexistente
                    int cantidad = Integer.parseInt(codCant[1]);
                    unidadesPorProducto[idx] += cantidad;
                    ingresosPorProducto[idx] += cantidad * precios[idx];
                }
            }
            int estrella = -1;                                        // -1 = todavía no hay ventas
            for (int p = 0; p < codigos.length; p++) {
                if (ingresosPorProducto[p] > 0 &&
                        (estrella == -1 || ingresosPorProducto[p] > ingresosPorProducto[estrella])) {
                    estrella = p;
                }
            }

            // ---- 2. Peores pedidos ----
            // Copiamos las posiciones de las ventas que ya tienen tiempo (> 0 min) y su rendimiento
            int[]    orden       = new int[totalVentas[0]];
            double[] rendimiento = new double[totalVentas[0]];
            int cuantos = 0;
            for (int v = 0; v < totalVentas[0]; v++) {
                if (ventaMinutos[v] > 0) {                            // caso borde: evitar dividir entre 0
                    orden[cuantos] = v;
                    rendimiento[cuantos] = (double) ventaTotal[v] / ventaMinutos[v];
                    cuantos++;
                }
            }
            // Ordenamiento por inserción hecho a mano (el profe prohíbe Sort):
            // de menor a mayor rendimiento, moviendo juntos "orden" y "rendimiento"
            for (int i = 1; i < cuantos; i++) {
                int    vActual = orden[i];
                double rActual = rendimiento[i];
                int j = i - 1;
                while (j >= 0 && rendimiento[j] > rActual) {
                    orden[j + 1] = orden[j];
                    rendimiento[j + 1] = rendimiento[j];
                    j--;
                }
                orden[j + 1] = vActual;
                rendimiento[j + 1] = rActual;
            }

            // ---- 3. Armar el JSON ----
            StringBuilder json = new StringBuilder("{\"estrella\":");
            if (estrella == -1) {
                json.append("null");
            } else {
                json.append("{\"codigo\":\"").append(codigos[estrella])
                        .append("\",\"nombre\":\"").append(nombres[estrella])
                        .append("\",\"unidades\":").append(unidadesPorProducto[estrella])
                        .append(",\"ingresos\":").append(ingresosPorProducto[estrella]).append("}");
            }
            json.append(",\"peores\":[");
            int limite = cuantos < 5 ? cuantos : 5;                   // mostramos los 5 peores
            for (int i = 0; i < limite; i++) {
                int v = orden[i];
                if (i > 0) json.append(",");
                json.append("{\"pedido\":").append(ventaPedido[v])
                        .append(",\"fecha\":\"").append(ventaFecha[v])
                        .append("\",\"total\":").append(ventaTotal[v])
                        .append(",\"minutos\":").append(ventaMinutos[v])
                        .append(",\"rendimiento\":").append(String.format(java.util.Locale.US, "%.2f", rendimiento[i]))
                        .append("}");
            }
            json.append("],\"sinTiempo\":").append(totalVentas[0] - cuantos).append("}");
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
