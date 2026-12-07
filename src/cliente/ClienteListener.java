package cliente;

import java.util.List;
import modelo.Carta;
import modelo.Color;

/**
 * Eventos que el servidor comunica al cliente. 
 */
public interface ClienteListener {
    default void alRecibirBienvenida() { }

    default void alAceptarNombre(String nombre) { }

    default void alError(String mensaje) { }

    default void alListarSalas(List<InfoSala> salas) { }

    default void alEntrarEnSala(String sala, List<String> jugadores) { }

    default void alSalirDeSala() { }

    default void alUnirseJugador(String jugador, int jugadores, int max) { }

    default void alSalirJugador(String jugador) { }

    default void alNuevoAnfitrion(String jugador) { }

    default void alIniciarPartida(List<String> jugadores) { }

    default void alRecibirCartas(List<Carta> cartas) { }

    default void alRecibirMano(List<Carta> mano) { }

    default void alCartaInicial(Carta carta) { }

    default void alJugarCarta(String jugador, Carta carta, Color colorActual) { }

    default void alRobar(String jugador, int cantidad) { }

    default void alCambiarTurno(String jugador) { }

    default void alUnoPendiente(String jugador, int segundos) { }

    default void alUnoDicho(String jugador) { }

    default void alPenalizarUno(String jugador) { }

    default void alTerminarPartida(String ganador) { }

    default void alRecibirChat(String autor, String texto) { }

    default void alRecibirPerfil(String nombre, int jugadas, int ganadas) { }

    default void alDesconectar() { }
}
