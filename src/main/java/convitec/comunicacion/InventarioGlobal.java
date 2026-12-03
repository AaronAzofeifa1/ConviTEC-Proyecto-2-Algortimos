package convitec.comunicacion;

import com.convitec.model.InventoryItem;
import com.convitec.model.Product;
import com.convitec.structures.AvlTree;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Última copia publicada por cada sede. Una versión describe un catálogo local completo. */
public final class InventarioGlobal {
    public static final class Articulo {
        public String codigo, nombre, descripcion, categoria;
        public BigDecimal precio;
        public Integer disponible;

        Articulo(InventoryItem item) {
            Product producto = item.getProduct();
            codigo = producto.getCode();
            nombre = producto.getName();
            descripcion = producto.getDescription();
            categoria = producto.getCategory();
            precio = producto.getSalePrice();
            disponible = item.getAvailableQuantity();
        }
    }

    public static final class Vista {
        public String sede;
        public Long version;
        public Articulo[] productos;
    }

    private final AvlTree<String, Vista> remotas = new AvlTree<>();
    private final Path archivo;
    private final Properties sedes;
    private final String local;

    InventarioGlobal(Path carpeta, String local, Properties sedes) throws IOException {
        this.archivo = carpeta.resolve("inventario_global.json");
        this.local = local;
        this.sedes = sedes;
        if (Files.notExists(archivo)) {
            ArchivoJson.guardar(archivo, new Vista[0]);
        } else {
            for (Vista v : ArchivoJson.leer(archivo, Vista[].class)) {
                validar(v);
                if (sedes.containsKey(v.sede) && !local.equals(v.sede)) remotas.insert(v.sede, v);
            }
        }
    }

    private static void validar(Vista v) {
        if (v == null || v.sede == null || v.version == null || v.version < 1 || v.productos == null)
            throw new IllegalArgumentException("Copia de inventario incompleta.");
        AvlTree<String, Articulo> unicos = new AvlTree<>();
        for (Articulo a : v.productos) {
            if (a == null || a.codigo == null || a.codigo.isBlank() || a.disponible == null
                    || a.disponible < 0 || a.precio == null || !unicos.insert(a.codigo, a))
                throw new IllegalArgumentException("Producto inválido en la copia.");
        }
    }

    void recibir(Vista v, String origen) throws IOException {
        validar(v);
        if (!v.sede.equals(origen) || !sedes.containsKey(origen))
            throw new IllegalArgumentException("Origen de inventario desconocido.");
        if (local.equals(origen)) return;
        Vista anterior = remotas.find(origen);
        if (anterior != null && anterior.version >= v.version) return;
        remotas.remove(origen);
        remotas.insert(origen, v);
        Vista[] registros = new Vista[remotas.size()];
        int[] i = {0};
        remotas.forEachInOrder(copia -> registros[i[0]++] = copia);
        ArchivoJson.guardar(archivo, registros);
    }

    Vista[] consultar(Vista propia) {
        Vista[] resultado = new Vista[sedes.size()];
        int i = 0;
        for (String codigo : sedes.stringPropertyNames()) {
            Vista v = local.equals(codigo) ? propia : remotas.find(codigo);
            if (v == null) {
                v = new Vista();
                v.sede = codigo; // versión ausente = todavía sin información.
            }
            resultado[i++] = v;
        }
        return resultado;
    }
}
