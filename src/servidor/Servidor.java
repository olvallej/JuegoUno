package servidor;

import java.io.IOException;

import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import persistencia.RepositorioPerfiles;

/**
 * Núcleo del servidor: acepta conexiones en un hilo propio y atiende a cada cliente en otro
 * hilo del pool. NO contiene main: quien lo use llama a iniciar() y detener().
 */
public class Servidor {
    private static final Logger LOG = Logger.getLogger(Servidor.class.getName());

    private final int puerto;
    private final RepositorioPerfiles repositorio;
    private final GestorSalas gestorSalas;
    private final ScheduledExecutorService planificador = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "uno-planificador");
        t.setDaemon(true);
        return t;
    });
    private final ConcurrentMap<String, ManejadorCliente> sesiones = new ConcurrentHashMap<>();

    private ExecutorService pool;
    private ServerSocket serverSocket;
    private Thread aceptador;
    private volatile boolean activo;

    public Servidor(int puerto, RepositorioPerfiles repositorio) {
        this.puerto = puerto;
        this.repositorio = repositorio;
        this.gestorSalas = new GestorSalas(repositorio, planificador);
    }

    /** Abre el puerto y arranca el hilo aceptador; vuelve inmediatamente. */
    public synchronized void iniciar() throws IOException {
        if (activo) {
            throw new IllegalStateException("El servidor ya está iniciado");
        }
        serverSocket = new ServerSocket(puerto);
        pool = Executors.newCachedThreadPool();
        activo = true;
        aceptador = new Thread(this::bucleAceptacion, "uno-aceptador");
        aceptador.start();
        LOG.info("Servidor Uno escuchando en el puerto " + serverSocket.getLocalPort());
    }

    public synchronized void detener() {
        if (!activo) {
            return;
        }
        activo = false;
        try {
            serverSocket.close();
        } catch (IOException e) {
            LOG.log(Level.FINE, "Error cerrando el ServerSocket", e);
        }
        for (ManejadorCliente m : new ArrayList<>(sesiones.values())) {
            m.cerrar();
        }
        pool.shutdown();
        try {
            if (!pool.awaitTermination(5, TimeUnit.SECONDS)) {
                pool.shutdownNow();
            }
        } catch (InterruptedException e) {
            pool.shutdownNow();
            Thread.currentThread().interrupt();
        }
        planificador.shutdownNow();
        repositorio.cerrar();
        LOG.info("Servidor Uno detenido");
    }

    public boolean estaActivo() {
        return activo;
    }

    /** Puerto real de escucha (útil si se creó con puerto 0). */
    public synchronized int getPuertoEscucha() {
        return serverSocket == null ? -1 : serverSocket.getLocalPort();
    }

    private void bucleAceptacion() {
        while (activo) {
            try {
                Socket socket = serverSocket.accept();
                pool.execute(new ManejadorCliente(socket, this));
            } catch (IOException e) {
                if (activo) {
                    LOG.log(Level.WARNING, "Error aceptando conexión", e);
                }
            } catch (RejectedExecutionException e) {
                return; // el servidor se está deteniendo
            }
        }
    }

    // ---------- servicios para los manejadores ----------

    public boolean registrarSesion(String nombre, ManejadorCliente manejador) {
        return sesiones.putIfAbsent(nombre, manejador) == null;
    }

    public void liberarSesion(String nombre, ManejadorCliente manejador) {
        if (nombre != null) {
            sesiones.remove(nombre, manejador);
        }
    }

    public GestorSalas getGestorSalas() {
        return gestorSalas;
    }

    public RepositorioPerfiles getRepositorio() {
        return repositorio;
    }
}
