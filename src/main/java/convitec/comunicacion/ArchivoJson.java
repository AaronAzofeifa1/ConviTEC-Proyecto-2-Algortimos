package convitec.comunicacion;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.Strictness;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** El llamador conserva el bloqueo de escritor durante toda la operación. */
final class ArchivoJson {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting()
            .registerTypeAdapter(java.time.Instant.class, new com.google.gson.TypeAdapter<java.time.Instant>() {
                public void write(com.google.gson.stream.JsonWriter out, java.time.Instant value) throws IOException {
                    out.value(value.toString());
                }
                public java.time.Instant read(com.google.gson.stream.JsonReader in) throws IOException {
                    return java.time.Instant.parse(in.nextString());
                }
            }.nullSafe())
            .setStrictness(Strictness.STRICT).create();

    static Path carpeta(String sede) throws IOException {
        if (!sede.matches("[A-Za-z0-9_-]+")) throw new IOException("Código de sede inválido");
        String raiz = System.getenv("CONVITEC_DATOS");
        Path carpeta = Path.of(raiz == null || raiz.isBlank() ? "data" : raiz, sede);
        return Files.createDirectories(carpeta);
    }

    static <T> T leer(Path archivo, Class<T> tipo) throws IOException {
        try {
            T valor = JSON.fromJson(Files.readString(archivo), tipo);
            if (valor == null) throw new IllegalArgumentException("JSON vacío");
            return valor;
        } catch (RuntimeException ex) {
            throw new IOException("Archivo inválido: " + archivo, ex);
        }
    }

    static void guardar(Path archivo, Object valor) throws IOException {
        Path temporal = Files.createTempFile(archivo.getParent(), archivo.getFileName().toString(), ".tmp");
        try {
            ByteBuffer datos = StandardCharsets.UTF_8.encode(JSON.toJson(valor));
            try (FileChannel canal = FileChannel.open(temporal, StandardOpenOption.WRITE)) {
                while (datos.hasRemaining()) canal.write(datos);
                canal.force(true);
            }
            Files.move(temporal, archivo, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporal);
        }
    }
}
