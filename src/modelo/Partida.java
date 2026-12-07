package modelo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Lógica pura de una partida de Uno (reglas oficiales básicas, sin acumular +2/+4).
 * No sabe nada de red. Todos los métodos públicos son synchronized.
 *
 * Reglas implementadas:
 *  - 7 cartas por jugador; la carta inicial siempre es numérica.
 *  - Se juega carta del mismo color o valor; los comodines siempre, salvo el +4,
 *    que solo se puede jugar sin cartas del color actual.
 *  - Si no puedes jugar, robas una carta: si se puede jugar debes jugarla o pasar; si no, pasa el turno solo.
 *  - Salto, reversa (con 2 jugadores actúa como salto), +2 y +4 (el siguiente roba y pierde el turno).
 *  - Quedarse con una carta sin gritar UNO al jugarla penaliza con 2 cartas.
 */
public class Partida {
    public static final int MIN_JUGADORES = 2;
    public static final int MAX_JUGADORES = 6;
    public static final int CARTAS_INICIALES = 7;
    public static final int SEGUNDOS_PLAZO_UNO = 5;

    private final List<String> orden;
    private final Map<String, List<Carta>> manos = new HashMap<>();
    private final Mazo mazo = new Mazo(new Random());
    private final PartidaListener listener;

    private boolean iniciada;
    private boolean terminada;
    private int turno;
    private int sentido = 1;
    private Color colorActual;
    private Carta ultimaCarta;
    private Carta cartaRobada; // distinta de null si el jugador en turno ya robó
    private final Map<String, Long> unoPendiente = new HashMap<>(); // jugador -> episodio
    private long contadorEpisodios;

    public Partida(List<String> jugadores, PartidaListener listener) {
        if (jugadores.size() < MIN_JUGADORES || jugadores.size() > MAX_JUGADORES) {
            throw new IllegalArgumentException(
                    "Una partida admite entre " + MIN_JUGADORES + " y " + MAX_JUGADORES + " jugadores");
        }
        this.orden = new ArrayList<>(jugadores);
        this.listener = listener;
        for (String j : orden) {
            manos.put(j, new ArrayList<>());
        }
    }

    public synchronized void iniciar() {
        if (iniciada) {
            throw new IllegalStateException("La partida ya se inició");
        }
        iniciada = true;
        for (String jugador : orden) {
            darCartas(jugador, CARTAS_INICIALES);
        }
        Carta inicial;
        while (true) {
            inicial = mazo.robar();
            if (inicial.valor().esNumero()) {
                break;
            }
            mazo.devolverAlFondo(inicial);
        }
        mazo.descartar(inicial);
        ultimaCarta = inicial;
        colorActual = inicial.color();
        turno = 0;
        listener.cartaInicial(inicial);
        listener.turnoDe(orden.get(turno));
    }

    public synchronized void jugarCarta(String jugador, Carta carta, Color colorElegido, boolean gritoUno)
            throws UnoException {
        validarTurno(jugador);
        List<Carta> mano = manos.get(jugador);
        if (!mano.contains(carta)) {
            throw new UnoException("No tienes esa carta: " + carta);
        }
        if (cartaRobada != null && !carta.equals(cartaRobada)) {
            throw new UnoException("Tras robar solo puedes jugar la carta robada o pasar");
        }
        if (!esJugable(carta, mano)) {
            throw new UnoException("Esa carta no se puede jugar ahora");
        }
        if (carta.valor().esComodin() && (colorElegido == null || colorElegido == Color.NEGRO)) {
            throw new UnoException("Debes elegir un color: ROJO, AMARILLO, VERDE o AZUL");
        }

        mano.remove(carta);
        mazo.descartar(carta);
        ultimaCarta = carta;
        colorActual = carta.valor().esComodin() ? colorElegido : carta.color();
        listener.cartaJugada(jugador, carta, colorActual);

        if (mano.isEmpty()) {
            terminada = true;
            unoPendiente.clear();
            listener.partidaTerminada(jugador);
            return;
        }
        if (mano.size() == 1) {
            if (gritoUno) {
                listener.unoDicho(jugador);
            } else {
                long episodio = ++contadorEpisodios;
                unoPendiente.put(jugador, episodio);
                listener.unoPendiente(jugador, episodio);
            }
        }
        aplicarEfecto(carta);
    }

    public synchronized void robar(String jugador) throws UnoException {
        validarTurno(jugador);
        if (cartaRobada != null) {
            throw new UnoException("Ya has robado: juega esa carta o pasa");
        }
        List<Carta> robadas = darCartas(jugador, 1);
        if (robadas.isEmpty()) { // mazo agotado: se pasa turno automáticamente
            avanzar(1);
            return;
        }
        Carta carta = robadas.get(0);
        if (esJugable(carta, manos.get(jugador))) {
            cartaRobada = carta;
        } else {
            avanzar(1);
        }
    }

    public synchronized void pasar(String jugador) throws UnoException {
        validarTurno(jugador);
        if (cartaRobada == null) {
            throw new UnoException("Debes robar antes de pasar");
        }
        avanzar(1);
    }

    /** El jugador dice UNO dentro del plazo. */
    public synchronized void decirUno(String jugador) throws UnoException {
        if (!iniciada || terminada) {
            throw new UnoException("La partida no está en curso");
        }
        if (unoPendiente.remove(jugador) == null) {
            throw new UnoException("No tienes que decir UNO ahora");
        }
        listener.unoDicho(jugador);
    }

    /**
     * Lo invoca el temporizador al vencer el plazo. Penaliza solo si ese mismo episodio sigue
     * pendiente y el jugador aún tiene exactamente una carta (si le han hecho robar, no hay castigo).
     * No depende del turno actual.
     */
    public synchronized void penalizarUnoSiPendiente(String jugador, long episodio) {
        Long actual = unoPendiente.get(jugador);
        if (terminada || actual == null || actual.longValue() != episodio) {
            return;
        }
        unoPendiente.remove(jugador);
        List<Carta> mano = manos.get(jugador);
        if (mano != null && mano.size() == 1) {
            listener.penalizacionUno(jugador);
            darCartas(jugador, 2);
        }
    }

    /** Un jugador abandona (o se desconecta) en mitad de la partida. */
    public synchronized void abandonar(String jugador) {
        int idx = orden.indexOf(jugador);
        if (idx < 0 || terminada) {
            return;
        }
        boolean eraSuTurno = iniciada && idx == turno;
        unoPendiente.remove(jugador);
        for (Carta c : manos.remove(jugador)) {
            mazo.devolverAlFondo(c);
        }
        orden.remove(idx);

        if (orden.size() < MIN_JUGADORES) {
            terminada = true;
            unoPendiente.clear();
            if (orden.size() == 1) {
                listener.partidaTerminada(orden.get(0));
            }
            return;
        }
        if (idx < turno) {
            turno--;
        } else if (eraSuTurno) {
            turno = (sentido == 1) ? idx % orden.size() : Math.floorMod(idx - 1, orden.size());
            cartaRobada = null;
            listener.turnoDe(orden.get(turno));
        }
    }

    // ---------- consultas ----------

    public synchronized List<Carta> getMano(String jugador) {
        List<Carta> mano = manos.get(jugador);
        return mano == null ? List.of() : List.copyOf(mano);
    }

    public synchronized String getJugadorActual() {
        return orden.get(turno);
    }

    public synchronized Color getColorActual() {
        return colorActual;
    }

    public synchronized Carta getUltimaCarta() {
        return ultimaCarta;
    }

    public synchronized boolean isTerminada() {
        return terminada;
    }

    // ---------- internos ----------

    private void validarTurno(String jugador) throws UnoException {
        if (!iniciada || terminada) {
            throw new UnoException("La partida no está en curso");
        }
        if (!orden.get(turno).equals(jugador)) {
            throw new UnoException("No es tu turno");
        }
    }

    private boolean esJugable(Carta carta, List<Carta> mano) {
        if (carta.valor() == Valor.MAS_CUATRO) {
            return mano.stream().noneMatch(c -> c.color() == colorActual);
        }
        if (carta.valor() == Valor.COMODIN) {
            return true;
        }
        return carta.color() == colorActual || carta.valor() == ultimaCarta.valor();
    }

    private List<Carta> darCartas(String jugador, int cantidad) {
        List<Carta> recibidas = new ArrayList<>(cantidad);
        for (int i = 0; i < cantidad; i++) {
            Carta c = mazo.robar();
            if (c == null) {
                break;
            }
            recibidas.add(c);
        }
        if (!recibidas.isEmpty()) {
            manos.get(jugador).addAll(recibidas);
            listener.jugadorRobo(jugador, recibidas.size());
            listener.cartasRecibidas(jugador, recibidas);
        }
        return recibidas;
    }

    private int siguiente(int pasos) {
        return Math.floorMod(turno + sentido * pasos, orden.size());
    }

    private void avanzar(int pasos) {
        turno = siguiente(pasos);
        cartaRobada = null;
        listener.turnoDe(orden.get(turno));
    }

    private void aplicarEfecto(Carta carta) {
        switch (carta.valor()) {
            case SALTO -> avanzar(2);
            case REVERSA -> {
                sentido = -sentido;
                avanzar(orden.size() == 2 ? 2 : 1);
            }
            case MAS_DOS -> {
                darCartas(orden.get(siguiente(1)), 2);
                avanzar(2);
            }
            case MAS_CUATRO -> {
                darCartas(orden.get(siguiente(1)), 4);
                avanzar(2);
            }
            default -> avanzar(1);
        }
    }
}
