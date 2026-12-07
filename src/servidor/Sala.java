package servidor;

import java.util.ArrayList;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import modelo.Carta;
import modelo.Color;
import modelo.Partida;
import modelo.PartidaListener;
import modelo.UnoException;
import persistencia.RepositorioPerfiles;
import protocolo.Protocolo;

/**
 * Una sala agrupa jugadores conectados y, cuando empieza, una Partida.
 * Cada sala tiene su propio lock (monitor), de modo que salas distintas funcionan en paralelo.
 * Traduce los eventos de la Partida a mensajes del protocolo.
 */
public class Sala implements PartidaListener {

    public enum Estado { ESPERANDO, EN_JUEGO }

    private final String nombre;
    private final int maxJugadores;
    private final RepositorioPerfiles repositorio;
    private final ScheduledExecutorService planificador;
    private final Consumer<Sala> alCerrarse;
    private final Map<String, ManejadorCliente> jugadores = new LinkedHashMap<>();

    private String anfitrion;
    private Estado estado = Estado.ESPERANDO;
    private Partida partida;
    private List<String> participantes = List.of();
    private boolean cerrada;

    public Sala(String nombre, int maxJugadores, RepositorioPerfiles repositorio,
                ScheduledExecutorService planificador, Consumer<Sala> alCerrarse, String anfitrion) {
        this.nombre = nombre;
        this.maxJugadores = maxJugadores;
        this.repositorio = repositorio;
        this.planificador = planificador;
        this.alCerrarse = alCerrarse;
        this.anfitrion = anfitrion;
    }

    public String getNombre() {
        return nombre;
    }

    // ---------- gestión de jugadores ----------

    public synchronized void agregarJugador(ManejadorCliente cliente) throws UnoException {
        if (cerrada) {
            throw new UnoException("La sala ya no existe");
        }
        if (estado != Estado.ESPERANDO) {
            throw new UnoException("La partida ya está en curso");
        }
        if (jugadores.size() >= maxJugadores) {
            throw new UnoException("La sala está llena");
        }
        jugadores.put(cliente.getNombre(), cliente);
        if (anfitrion == null) {
            anfitrion = cliente.getNombre();
        }
        broadcast(Protocolo.JUGADOR_UNIDO, cliente.getNombre(), jugadores.size() + "/" + maxJugadores);
    }

    public synchronized void quitarJugador(String jugador) {
        if (jugadores.remove(jugador) == null) {
            return;
        }
        if (partida != null) {
            partida.abandonar(jugador); // puede terminar la partida (partidaTerminada)
        }
        broadcast(Protocolo.JUGADOR_SALIO, jugador);
        if (jugadores.isEmpty()) {
            cerrada = true;
            partida = null;
            alCerrarse.accept(this);
        } else if (jugador.equals(anfitrion)) {
            anfitrion = jugadores.keySet().iterator().next();
            broadcast(Protocolo.NUEVO_ANFITRION, anfitrion);
        }
    }

    public synchronized List<String> getJugadores() {
        return new ArrayList<>(jugadores.keySet());
    }

    public synchronized String describir() {
        return nombre + "," + jugadores.size() + "/" + maxJugadores + "," + estado;
    }

    // ---------- acciones de juego (delegan en Partida bajo el lock de la sala) ----------

    public synchronized void iniciarPartida(String solicitante) throws UnoException {
        if (!solicitante.equals(anfitrion)) {
            throw new UnoException("Solo el anfitrión (" + anfitrion + ") puede iniciar la partida");
        }
        if (estado != Estado.ESPERANDO) {
            throw new UnoException("La partida ya está en curso");
        }
        if (jugadores.size() < Partida.MIN_JUGADORES) {
            throw new UnoException("Se necesitan al menos " + Partida.MIN_JUGADORES + " jugadores");
        }
        participantes = new ArrayList<>(jugadores.keySet());
        partida = new Partida(participantes, this);
        estado = Estado.EN_JUEGO;
        broadcast(Protocolo.PARTIDA_INICIADA, Protocolo.unir(participantes));
        partida.iniciar();
    }

    public synchronized void jugar(String jugador, Carta carta, Color color, boolean uno) throws UnoException {
        partidaActiva().jugarCarta(jugador, carta, color, uno);
    }

    public synchronized void robar(String jugador) throws UnoException {
        partidaActiva().robar(jugador);
    }

    public synchronized void pasar(String jugador) throws UnoException {
        partidaActiva().pasar(jugador);
    }

    public synchronized void decirUno(String jugador) throws UnoException {
        partidaActiva().decirUno(jugador);
    }

    public synchronized void enviarMano(String jugador) throws UnoException {
        enviarA(jugador, Protocolo.mensaje(Protocolo.MANO, Protocolo.unir(partidaActiva().getMano(jugador))));
    }

    public synchronized void chat(String autor, String texto) {
        broadcast(Protocolo.CHAT, autor, texto);
    }

    private Partida partidaActiva() throws UnoException {
        if (partida == null) {
            throw new UnoException("No hay ninguna partida en curso");
        }
        return partida;
    }

    // ---------- mensajería ----------

    private void broadcast(String tipo, Object... campos) {
        String mensaje = Protocolo.mensaje(tipo, campos);
        for (ManejadorCliente c : jugadores.values()) {
            c.enviar(mensaje);
        }
    }

    private void enviarA(String jugador, String mensaje) {
        ManejadorCliente c = jugadores.get(jugador);
        if (c != null) {
            c.enviar(mensaje);
        }
    }

    // ---------- eventos de la partida (se ejecutan con el lock de la sala ya tomado) ----------

    @Override
    public void cartasRecibidas(String jugador, List<Carta> cartas) {
        enviarA(jugador, Protocolo.mensaje(Protocolo.CARTAS, Protocolo.unir(cartas)));
    }

    @Override
    public void cartaInicial(Carta carta) {
        broadcast(Protocolo.CARTA_INICIAL, carta);
    }

    @Override
    public void cartaJugada(String jugador, Carta carta, Color colorActual) {
        broadcast(Protocolo.JUGADA, jugador, carta, colorActual);
    }

    @Override
    public void jugadorRobo(String jugador, int cantidad) {
        broadcast(Protocolo.ROBO, jugador, cantidad);
    }

    @Override
    public void turnoDe(String jugador) {
        broadcast(Protocolo.TURNO, jugador);
    }

    @Override
    public void unoPendiente(String jugador, long episodio) {
        broadcast(Protocolo.UNO_PENDIENTE, jugador, Partida.SEGUNDOS_PLAZO_UNO);
        Partida actual = partida; // se captura para no castigar en una partida posterior de la misma sala
        try {
            planificador.schedule(() -> comprobarUno(actual, jugador, episodio),
                    Partida.SEGUNDOS_PLAZO_UNO, TimeUnit.SECONDS);
        } catch (RejectedExecutionException e) {
            // el servidor se está deteniendo: no hace falta castigar
        }
    }

    /** Se ejecuta en el hilo del planificador: toma el lock de la sala como cualquier otra acción. */
    private synchronized void comprobarUno(Partida esperada, String jugador, long episodio) {
        if (partida != null && partida == esperada) {
            partida.penalizarUnoSiPendiente(jugador, episodio);
        }
    }

    @Override
    public void unoDicho(String jugador) {
        broadcast(Protocolo.UNO_DICHO, jugador);
    }

    @Override
    public void penalizacionUno(String jugador) {
        broadcast(Protocolo.PENALIZACION_UNO, jugador);
    }

    @Override
    public void partidaTerminada(String ganador) {
        broadcast(Protocolo.FIN, ganador);
        repositorio.registrarPartida(ganador, participantes);
        partida = null;
        estado = Estado.ESPERANDO;
    }
}
