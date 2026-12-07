package servidor;

import java.io.BufferedReader;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.logging.Level;
import java.util.logging.Logger;

import modelo.Carta;
import modelo.Color;
import modelo.UnoException;
import persistencia.PerfilJugador;
import protocolo.Protocolo;

/**
 * Atiende a un cliente. Usa dos hilos:
 *  - el hilo del pool lee líneas (BufferedReader) y ejecuta los comandos;
 *  - un hilo escritor vacía una cola y escribe (PrintWriter).
 * Así, un cliente lento nunca bloquea a una sala.
 */
public class ManejadorCliente implements Runnable {
    private static final Logger LOG = Logger.getLogger(ManejadorCliente.class.getName());
    private static final String CIERRE = "\0__CIERRE__";

    private final Socket socket;
    private final Servidor servidor;
    private final BlockingQueue<String> salida = new LinkedBlockingQueue<>();

    private volatile String nombre;
    private volatile Sala sala;
    private volatile boolean activo = true;
    private volatile Thread escritor;

    public ManejadorCliente(Socket socket, Servidor servidor) {
        this.socket = socket;
        this.servidor = servidor;
    }

    public String getNombre() {
        return nombre;
    }

    /** No bloqueante: encola el mensaje para el hilo escritor. */
    public void enviar(String mensaje) {
        if (activo) {
            salida.offer(mensaje);
        }
    }

    @Override
    public void run() {
        try (BufferedReader in = new BufferedReader(
                new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {
            PrintWriter out = new PrintWriter(
                    new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            Thread t = new Thread(() -> bucleEscritura(out), "uno-escritor-" + socket.getRemoteSocketAddress());
            t.setDaemon(true);
            escritor = t;
            t.start();

            enviar(Protocolo.mensaje(Protocolo.OK, "BIENVENIDO"));
            String linea;
            while (activo && (linea = in.readLine()) != null) {
                procesar(linea);
            }
        } catch (IOException e) {
            if (activo) {
                LOG.log(Level.FINE, "Conexión perdida con " + nombre, e);
            }
        } finally {
            cerrar();
        }
    }

    /** Idempotente: saca al jugador de su sala, libera el nombre y cierra la conexión. */
    public void cerrar() {
        synchronized (this) {
            if (!activo) {
                return;
            }
            activo = false;
        }
        Sala s = sala;
        String n = nombre;
        if (s != null && n != null) {
            s.quitarJugador(n);
        }
        servidor.liberarSesion(n, this);
        salida.offer(CIERRE);
        if (escritor == null) {
            cerrarSocket();
        }
    }

    private void bucleEscritura(PrintWriter out) {
        try {
            while (true) {
                String mensaje = salida.take();
                if (mensaje.equals(CIERRE)) {
                    break;
                }
                out.print(mensaje);
                out.print('\n'); // salto fijo, independiente del sistema operativo
                out.flush();
                if (out.checkError()) {
                    break;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            cerrarSocket(); // desbloquea también al hilo lector
        }
    }

    private void cerrarSocket() {
        try {
            socket.close();
        } catch (IOException e) {
            LOG.log(Level.FINE, "Error cerrando socket", e);
        }
    }

    // ---------- interpretación de comandos ----------

    private void procesar(String linea) {
        String[] a = Protocolo.parsear(linea);
        if (a[0].isEmpty()) {
            return;
        }
        try {
            if (a[0].equals(Protocolo.CMD_NOMBRE)) {
                cmdNombre(a);
                return;
            }
            if (a[0].equals(Protocolo.CMD_SALIR)) {
                enviar(Protocolo.mensaje(Protocolo.ADIOS));
                cerrar();
                return;
            }
            exigirNombre();
            switch (a[0]) {
                case Protocolo.CMD_LISTAR -> cmdListar();
                case Protocolo.CMD_CREAR_SALA -> cmdCrearSala(a);
                case Protocolo.CMD_UNIRSE -> cmdUnirse(a);
                case Protocolo.CMD_SALIR_SALA -> cmdSalirSala();
                case Protocolo.CMD_INICIAR -> exigirSala().iniciarPartida(nombre);
                case Protocolo.CMD_JUGAR -> cmdJugar(a);
                case Protocolo.CMD_ROBAR -> exigirSala().robar(nombre);
                case Protocolo.CMD_PASAR -> exigirSala().pasar(nombre);
                case Protocolo.CMD_MANO -> exigirSala().enviarMano(nombre);
                case Protocolo.CMD_UNO -> exigirSala().decirUno(nombre);
                case Protocolo.CMD_CHAT -> cmdChat(a);
                case Protocolo.CMD_PERFIL -> cmdPerfil();
                default -> throw new UnoException("Comando desconocido: " + a[0]);
            }
        } catch (UnoException e) {
            enviar(Protocolo.mensaje(Protocolo.ERROR, e.getMessage()));
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "Error inesperado procesando: " + linea, e);
            enviar(Protocolo.mensaje(Protocolo.ERROR, "Error interno del servidor"));
        }
    }

    private void cmdNombre(String[] a) throws UnoException {
        exigirArgumentos(a, 2);
        if (nombre != null) {
            throw new UnoException("Ya te has identificado como " + nombre);
        }
        if (!Protocolo.nombreValido(a[1])) {
            throw new UnoException("Nombre no válido (3-16 letras, números o '_')");
        }
        if (!servidor.registrarSesion(a[1], this)) {
            throw new UnoException("El nombre " + a[1] + " ya está en uso");
        }
        nombre = a[1];
        enviar(Protocolo.mensaje(Protocolo.OK, Protocolo.CMD_NOMBRE, nombre));
    }

    private void cmdListar() {
        String[] salas = servidor.getGestorSalas().listar().toArray(new String[0]);
        enviar(Protocolo.mensaje(Protocolo.SALAS, (Object[]) salas));
    }

    private void cmdCrearSala(String[] a) throws UnoException {
        exigirArgumentos(a, 3);
        exigirFueraDeSala();
        int max;
        try {
            max = Integer.parseInt(a[2]);
        } catch (NumberFormatException e) {
            throw new UnoException("El máximo de jugadores debe ser un número");
        }
        sala = servidor.getGestorSalas().crearSala(a[1], max, this);
        confirmarSala();
    }

    private void cmdUnirse(String[] a) throws UnoException {
        exigirArgumentos(a, 2);
        exigirFueraDeSala();
        sala = servidor.getGestorSalas().unirse(a[1], this);
        confirmarSala();
    }

    private void confirmarSala() {
        Sala s = sala;
        enviar(Protocolo.mensaje(Protocolo.OK, "SALA", s.getNombre(), Protocolo.unir(s.getJugadores())));
    }

    private void cmdSalirSala() throws UnoException {
        Sala s = exigirSala();
        s.quitarJugador(nombre);
        sala = null;
        enviar(Protocolo.mensaje(Protocolo.OK, Protocolo.CMD_SALIR_SALA));
    }

    private void cmdJugar(String[] a) throws UnoException {
        exigirArgumentos(a, 2);
        Carta carta = Carta.parsear(a[1]);
        Color color = (a.length > 2 && !a[2].isEmpty() && !a[2].equals("-")) ? Color.parsear(a[2]) : null;
        boolean uno = a.length > 3 && a[3].equalsIgnoreCase("UNO");
        exigirSala().jugar(nombre, carta, color, uno);
    }

    private void cmdChat(String[] a) throws UnoException {
        exigirArgumentos(a, 2);
        String texto = String.join(Protocolo.SEP, Arrays.copyOfRange(a, 1, a.length));
        exigirSala().chat(nombre, texto);
    }

    private void cmdPerfil() {
        PerfilJugador p = servidor.getRepositorio().obtener(nombre);
        enviar(Protocolo.mensaje(Protocolo.PERFIL, p.getNombre(), p.getPartidasJugadas(), p.getPartidasGanadas()));
    }

    // ---------- validaciones ----------

    private void exigirNombre() throws UnoException {
        if (nombre == null) {
            throw new UnoException("Primero identifícate con NOMBRE;alias");
        }
    }

    private Sala exigirSala() throws UnoException {
        Sala s = sala;
        if (s == null) {
            throw new UnoException("No estás en ninguna sala");
        }
        return s;
    }

    private void exigirFueraDeSala() throws UnoException {
        if (sala != null) {
            throw new UnoException("Ya estás en la sala " + sala.getNombre());
        }
    }

    private static void exigirArgumentos(String[] a, int minimo) throws UnoException {
        if (a.length < minimo || a[minimo - 1].isEmpty()) {
            throw new UnoException("Faltan argumentos para " + a[0]);
        }
    }
}
