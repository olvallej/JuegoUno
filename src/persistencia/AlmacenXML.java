package persistencia;

import java.beans.XMLDecoder;
import java.beans.XMLEncoder;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Serialización/deserialización XML.
 * Escribe a un fichero temporal y lo renombra, para no dejar el XML a medias si el servidor cae.
 */
public final class AlmacenXML {

    private AlmacenXML() {
    }

    public static void guardar(Path destino, Object objeto) throws IOException {
        Path padre = destino.toAbsolutePath().getParent();
        if (padre != null) {
            Files.createDirectories(padre);
        }
        Path temporal = destino.resolveSibling(destino.getFileName() + ".tmp");
        List<Exception> errores = new ArrayList<>();
        try (XMLEncoder encoder = new XMLEncoder(new BufferedOutputStream(Files.newOutputStream(temporal)))) {
            encoder.setExceptionListener(errores::add);
            encoder.writeObject(objeto);
        }
        if (!errores.isEmpty()) {
            Files.deleteIfExists(temporal);
            throw new IOException("Error serializando a XML", errores.get(0));
        }
        try {
            Files.move(temporal, destino, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temporal, destino, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Devuelve el objeto deserializado, o null si el fichero no existe. */
    public static Object cargar(Path origen) throws IOException {
        if (!Files.exists(origen)) {
            return null;
        }
        try (XMLDecoder decoder = new XMLDecoder(new BufferedInputStream(Files.newInputStream(origen)))) {
            return decoder.readObject();
        } catch (RuntimeException e) {
            throw new IOException("XML corrupto o ilegible: " + origen, e);
        }
    }
}
