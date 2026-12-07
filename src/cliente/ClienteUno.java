package cliente;

import java.io.BufferedReader;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import modelo.Carta;
import modelo.Color;
import modelo.UnoException;
import modelo.Valor;
import protocolo.Protocolo;

/**
 * Núcleo del cliente, gestiona el socket, un hilo lector que interpreta
 * los mensajes del servidor, el estado de la partida visible para este jugador y los comandos
 * que se pueden enviar. Cualquier interfaz se construye encima implementando ClienteListener.
 *
 * Seguridad entre hilos: el estado se protege con el monitor de this; los listeners se invocan
 * siempre fuera de ese monitor para evitar interbloqueos.
 */
public class ClienteUno implements AutoCloseable {
    private final String host;
    private final int puerto;
    private final ClienteListener listener;
    private final AtomicBoolean cerrado = new AtomicBoolean();

    private Socket socket;
    private PrintWriter out;

    // ----- estado (protegido por this) -----
    private String nombre;
    private String sala;
    private final Set<String> jugadoresSala = new LinkedHashSet<>();
    private boolean enPartida;
    private final List<Carta> mano = new ArrayList<>();
    private final Map<String, Integer> cartasPorJugador = new LinkedHashMap<>();
    private Carta ultimaCarta;
    private Color colorActual;
    private String turno;

    public ClienteUno(String host, int puerto, ClienteListener listener) {
        this.host = host;
        this.puerto = puerto;
        this.listener = listener;
    }

    public void conectar() throws IOException {
        socket = new Socket(host, puerto);
        BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        Thread lector = new Thread(() -> bucleLectura(in), "uno-cliente-lector");
        lector.setDaemon(true);
        lector.start();
    }

    // ---------- comandos ----------

    public void enviarNombre(String alias) { enviar(Protocolo.mensaje(Protocolo.CMD_NOMBRE, alias)); }

    public void listarSalas() { enviar(Protocolo.CMD_LISTAR); }

    public void crearSala(String nombreSala, int max) {
        enviar(Protocolo.mensaje(Protocolo.CMD_CREAR_SALA, nombreSala, max));
    }

    public void unirse(String nombreSala) { enviar(Protocolo.mensaje(Protocolo.CMD_UNIRSE, nombreSala)); }

    public void abandonarSala() { enviar(Protocolo.CMD_SALIR_SALA); }

    public void iniciarPartida() { enviar(Protocolo.CMD_INICIAR); }

    /** color solo es obligatorio con comodines; uno = "gritar UNO" al quedarte con una carta. */
    public void jugar(Carta carta, Color color, boolean uno) {
        String c = color == null ? "-" : color.name();
        enviar(uno ? Protocolo.mensaje(Protocolo.CMD_JUGAR, carta, c, "UNO")
                   : Protocolo.mensaje(Protocolo.CMD_JUGAR, carta, c));
    }

    public void robar() { enviar(Protocolo.CMD_ROBAR); }

    public void pasar() { enviar(Protocolo.CMD_PASAR); }

    /** Dilo dentro del plazo (5 s) tras quedarte con una carta; si no, el servidor te penaliza con 2 cartas. */
    public void decirUno() { enviar(Protocolo.CMD_UNO); }

    public void pedirMano() { enviar(Protocolo.CMD_MANO); }

    public void chat(String texto) { enviar(Protocolo.mensaje(Protocolo.CMD_CHAT, texto)); }

    public void pedirPerfil() { enviar(Protocolo.CMD_PERFIL); }

    /** Pide al servidor cerrar la conexión (el cierre real llega como alDesconectar). */
    public void salir() {
        if (!cerrado.get()) {
            enviar(Protocolo.CMD_SALIR);
        }
    }

    @Override
    public void close() {
        desconectar();
    }

    private void enviar(String linea) {
        PrintWriter o = out;
        if (o == null || cerrado.get()) {
            listener.alError("No hay conexión con el servidor");
            return;
        }
        synchronized (o) {
            o.print(linea);
            o.print('\n');
            o.flush();
            if (o.checkError()) {
                desconectar();
            }
        }
    }

    // ---------- consulta del estado ----------

    public synchronized String getNombre() { return nombre; }

    public synchronized String getSala() { return sala; }

    public synchronized List<String> getJugadoresSala() { return new ArrayList<>(jugadoresSala); }

    public synchronized boolean isEnPartida() { return enPartida; }

    public synchronized List<Carta> getMano() { return new ArrayList<>(mano); }

    public synchronized Map<String, Integer> getCartasPorJugador() { return new LinkedHashMap<>(cartasPorJugador); }

    public synchronized Carta getUltimaCarta() { return ultimaCarta; }

    public synchronized Color getColorActual() { return colorActual; }

    public synchronized String getTurno() { return turno; }

    public synchronized boolean esMiTurno() { return nombre != null && nombre.equals(turno); }

    public boolean isConectado() { return !cerrado.get(); }

    /** Pista para la interfaz (el servidor es quien decide de verdad). */
    public synchronized boolean puedeJugar(Carta carta) {
        if (!enPartida || ultimaCarta == null || colorActual == null) {
            return false;
        }
        if (carta.valor() == Valor.MAS_CUATRO) {
            return mano.stream().noneMatch(c -> c.color() == colorActual);
        }
        if (carta.valor() == Valor.COMODIN) {
            return true;
        }
        return carta.color() == colorActual || carta.valor() == ultimaCarta.valor();
    }

    // ---------- recepción ----------

    private void bucleLectura(BufferedReader in) {
        try {
            String linea;
            while ((linea = in.readLine()) != null) {
                procesar(linea);
            }
        } catch (IOException e) {
            // conexión cerrada: se notifica en desconectar()
        } finally {
            desconectar();
        }
    }

    private void desconectar() {
        if (!cerrado.compareAndSet(false, true)) {
            return;
        }
        try {
            if (socket != null) {
                socket.close();
            }
        } catch (IOException ignorada) {
            // nada que hacer
        }
        listener.alDesconectar();
    }

    private static String campo(String[] p, int i) {
        return i < p.length ? p[i] : "";
    }

    private static List<String> lista(String texto) {
        return texto.isEmpty() ? List.of() : Arrays.asList(texto.split(","));
    }

    private static List<Carta> cartas(String texto) throws UnoException {
        List<Carta> resultado = new ArrayList<>();
        for (String c : lista(texto)) {
            resultado.add(Carta.parsear(c));
        }
        return resultado;
    }

    private void procesar(String linea) {
        String[] p = linea.split(Protocolo.SEP, -1);
        try {
            switch (p[0]) {
                case Protocolo.OK -> procesarOk(p);
                case Protocolo.ERROR -> listener.alError(campo(p, 1));
                case Protocolo.SALAS -> {
                    List<InfoSala> salas = new ArrayList<>();
                    for (int i = 1; i < p.length; i++) {
                        if (!p[i].isEmpty()) {
                            salas.add(InfoSala.parsear(p[i]));
                        }
                    }
                    listener.alListarSalas(salas);
                }
                case Protocolo.PERFIL -> listener.alRecibirPerfil(
                        campo(p, 1), Integer.parseInt(campo(p, 2)), Integer.parseInt(campo(p, 3)));
                case Protocolo.JUGADOR_UNIDO -> {
                    synchronized (this) {
                        jugadoresSala.add(campo(p, 1));
                    }
                    String[] cupo = campo(p, 2).split("/");
                    listener.alUnirseJugador(campo(p, 1), Integer.parseInt(cupo[0]), Integer.parseInt(cupo[1]));
                }
                case Protocolo.JUGADOR_SALIO -> {
                    synchronized (this) {
                        jugadoresSala.remove(campo(p, 1));
                        cartasPorJugador.remove(campo(p, 1));
                    }
                    listener.alSalirJugador(campo(p, 1));
                }
                case Protocolo.NUEVO_ANFITRION -> listener.alNuevoAnfitrion(campo(p, 1));
                case Protocolo.PARTIDA_INICIADA -> {
                    List<String> jugadores = lista(campo(p, 1));
                    synchronized (this) {
                        enPartida = true;
                        mano.clear();
                        cartasPorJugador.clear();
                        for (String j : jugadores) {
                            cartasPorJugador.put(j, 0);
                        }
                        ultimaCarta = null;
                        colorActual = null;
                        turno = null;
                    }
                    listener.alIniciarPartida(jugadores);
                }
                case Protocolo.CARTAS -> {
                    List<Carta> nuevas = cartas(campo(p, 1));
                    synchronized (this) {
                        mano.addAll(nuevas);
                    }
                    listener.alRecibirCartas(nuevas);
                }
                case Protocolo.MANO -> {
                    List<Carta> actual = cartas(campo(p, 1));
                    synchronized (this) {
                        mano.clear();
                        mano.addAll(actual);
                    }
                    listener.alRecibirMano(actual);
                }
                case Protocolo.CARTA_INICIAL -> {
                    Carta carta = Carta.parsear(campo(p, 1));
                    synchronized (this) {
                        ultimaCarta = carta;
                        colorActual = carta.color();
                    }
                    listener.alCartaInicial(carta);
                }
                case Protocolo.JUGADA -> {
                    String jugador = campo(p, 1);
                    Carta carta = Carta.parsear(campo(p, 2));
                    Color color = Color.parsear(campo(p, 3));
                    synchronized (this) {
                        cartasPorJugador.merge(jugador, -1, Integer::sum);
                        ultimaCarta = carta;
                        colorActual = color;
                        if (jugador.equals(nombre)) {
                            mano.remove(carta);
                        }
                    }
                    listener.alJugarCarta(jugador, carta, color);
                }
                case Protocolo.ROBO -> {
                    int cantidad = Integer.parseInt(campo(p, 2));
                    synchronized (this) {
                        cartasPorJugador.merge(campo(p, 1), cantidad, Integer::sum);
                    }
                    listener.alRobar(campo(p, 1), cantidad);
                }
                case Protocolo.TURNO -> {
                    synchronized (this) {
                        turno = campo(p, 1);
                    }
                    listener.alCambiarTurno(campo(p, 1));
                }
                case Protocolo.UNO_PENDIENTE -> listener.alUnoPendiente(campo(p, 1), Integer.parseInt(campo(p, 2)));
                case Protocolo.UNO_DICHO -> listener.alUnoDicho(campo(p, 1));
                case Protocolo.PENALIZACION_UNO -> listener.alPenalizarUno(campo(p, 1));
                case Protocolo.FIN -> {
                    synchronized (this) {
                        enPartida = false;
                        turno = null;
                        mano.clear();
                    }
                    listener.alTerminarPartida(campo(p, 1));
                }
                case Protocolo.CHAT -> listener.alRecibirChat(campo(p, 1),
                        String.join(Protocolo.SEP, Arrays.copyOfRange(p, Math.min(2, p.length), p.length)));
                case Protocolo.ADIOS -> { /* el cierre llega enseguida como alDesconectar */ }
                default -> { /* mensaje desconocido: se ignora para tolerar servidores más nuevos */ }
            }
        } catch (UnoException | RuntimeException e) {
            listener.alError("Mensaje no válido del servidor: " + linea);
        }
    }

    private void procesarOk(String[] p) {
        switch (campo(p, 1)) {
            case "BIENVENIDO" -> listener.alRecibirBienvenida();
            case Protocolo.CMD_NOMBRE -> {
                synchronized (this) {
                    nombre = campo(p, 2);
                }
                listener.alAceptarNombre(campo(p, 2));
            }
            case "SALA" -> {
                List<String> jugadores = lista(campo(p, 3));
                synchronized (this) {
                    sala = campo(p, 2);
                    jugadoresSala.clear();
                    jugadoresSala.addAll(jugadores);
                }
                listener.alEntrarEnSala(campo(p, 2), jugadores);
            }
            case Protocolo.CMD_SALIR_SALA -> {
                synchronized (this) {
                    sala = null;
                    jugadoresSala.clear();
                    enPartida = false;
                    turno = null;
                    mano.clear();
                    cartasPorJugador.clear();
                }
                listener.alSalirDeSala();
            }
            default -> { /* confirmación desconocida */ }
        }
    }
}
