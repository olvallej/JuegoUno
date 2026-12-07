package modelo;

import java.util.List;

/**
 * Eventos que emite una Partida. La capa de red (hoy) o una interfaz gráfica (mañana)
 * se enteran de lo que ocurre implementando esta interfaz. Se invocan con el lock de la
 * partida tomado, así que las implementaciones no deben bloquearse.
 */
public interface PartidaListener {
    /** Privado: cartas que acaba de recibir un jugador. */
    void cartasRecibidas(String jugador, List<Carta> cartas);

    void cartaInicial(Carta carta);

    void cartaJugada(String jugador, Carta carta, Color colorActual);

    /** Público: cuántas cartas ha robado un jugador. */
    void jugadorRobo(String jugador, int cantidad);

    void turnoDe(String jugador);

    /** El jugador se ha quedado con una carta y NO ha dicho UNO: empieza el plazo de gracia. */
    void unoPendiente(String jugador, long episodio);

    /** El jugador ha dicho UNO a tiempo. */
    void unoDicho(String jugador);

    /** Venció el plazo sin decir UNO: el jugador roba 2 cartas. */
    void penalizacionUno(String jugador);

    void partidaTerminada(String ganador);
}