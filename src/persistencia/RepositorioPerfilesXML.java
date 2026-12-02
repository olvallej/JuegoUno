package persistencia;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Perfiles en memoria + volcado a un único XML. Las lecturas/actualizaciones son en memoria;
 * la escritura a disco la hace un hilo propio, así las partidas nunca esperan al disco.
 * Las instantáneas se encolan dentro del lock, por lo que se escriben en orden.
 */
public class RepositorioPerfilesXML implements RepositorioPerfiles {
    private static final Logger LOG = Logger.getLogger(RepositorioPerfilesXML.class.getName());

    private final Path archivo;
    private final Map<String, PerfilJugador> perfiles = new HashMap<>();
    private final ExecutorService escritor =
            Executors.newSingleThreadExecutor(r -> new Thread(r, "uno-persistencia"));

    public RepositorioPerfilesXML(Path archivo) throws IOException {
        this.archivo = archivo;
        Object datos = AlmacenXML.cargar(archivo);
        if (datos instanceof List<?> lista) {
            for (Object o : lista) {
                if (o instanceof PerfilJugador p && p.getNombre() != null) {
                    perfiles.put(p.getNombre(), p);
                }
            }
        }
    }

    @Override
    public synchronized PerfilJugador obtener(String nombre) {
        PerfilJugador p = perfiles.get(nombre);
        return p == null ? new PerfilJugador(nombre) : p.copia();
    }

    @Override
    public synchronized void registrarPartida(String ganador, Collection<String> participantes) {
        for (String nombre : participantes) {
            PerfilJugador p = perfiles.computeIfAbsent(nombre, PerfilJugador::new);
            p.setPartidasJugadas(p.getPartidasJugadas() + 1);
            if (nombre.equals(ganador)) {
                p.setPartidasGanadas(p.getPartidasGanadas() + 1);
            }
        }
        List<PerfilJugador> instantanea = new ArrayList<>(perfiles.size());
        for (PerfilJugador p : perfiles.values()) {
            instantanea.add(p.copia());
        }
        try {
            escritor.execute(() -> volcar(instantanea));
        } catch (RejectedExecutionException e) {
            LOG.warning("Repositorio cerrado: no se persistió la última partida");
        }
    }

    private void volcar(List<PerfilJugador> instantanea) {
        try {
            AlmacenXML.guardar(archivo, instantanea);
        } catch (IOException e) {
            LOG.log(Level.SEVERE, "No se pudo guardar " + archivo, e);
        }
    }

    @Override
    public void cerrar() {
        escritor.shutdown();
        try {
            if (!escritor.awaitTermination(5, TimeUnit.SECONDS)) {
                escritor.shutdownNow();
            }
        } catch (InterruptedException e) {
            escritor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
