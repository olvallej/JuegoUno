package persistencia;

import java.util.Collection;

/** Abstracción de la persistencia */
public interface RepositorioPerfiles {

    /** Copia del perfil del jugador (vacío si todavía no ha jugado). */
    PerfilJugador obtener(String nombre);

    /** Suma una partida a todos los participantes y una victoria al ganador. */
    void registrarPartida(String ganador, Collection<String> participantes);

    /** Termina las escrituras pendientes y libera recursos. */
    void cerrar();
}
