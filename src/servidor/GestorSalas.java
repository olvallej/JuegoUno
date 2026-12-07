package servidor;

import java.util.ArrayList;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ScheduledExecutorService;

import modelo.Partida;
import modelo.UnoException;
import persistencia.RepositorioPerfiles;
import protocolo.Protocolo;

/** Registro concurrente de salas. Sin lock global: solo operaciones atómicas de ConcurrentHashMap. */
public class GestorSalas {
    private final ConcurrentMap<String, Sala> salas = new ConcurrentHashMap<>();
    private final RepositorioPerfiles repositorio;
    private final ScheduledExecutorService planificador;

    public GestorSalas(RepositorioPerfiles repositorio, ScheduledExecutorService planificador) {
        this.repositorio = repositorio;
        this.planificador = planificador;
    }

    public Sala crearSala(String nombre, int maxJugadores, ManejadorCliente creador) throws UnoException {
        if (!Protocolo.nombreValido(nombre)) {
            throw new UnoException("Nombre de sala no válido (3-16 letras, números o '_')");
        }
        if (maxJugadores < Partida.MIN_JUGADORES || maxJugadores > Partida.MAX_JUGADORES) {
            throw new UnoException("El máximo de jugadores debe estar entre "
                    + Partida.MIN_JUGADORES + " y " + Partida.MAX_JUGADORES);
        }
        Sala sala = new Sala(nombre, maxJugadores, repositorio, planificador, this::eliminar, creador.getNombre());
        if (salas.putIfAbsent(nombre, sala) != null) {
            throw new UnoException("Ya existe una sala con ese nombre");
        }
        sala.agregarJugador(creador);
        return sala;
    }

    public Sala unirse(String nombre, ManejadorCliente cliente) throws UnoException {
        Sala sala = salas.get(nombre);
        if (sala == null) {
            throw new UnoException("No existe la sala " + nombre);
        }
        sala.agregarJugador(cliente);
        return sala;
    }

    public List<String> listar() {
        List<String> descripciones = new ArrayList<>();
        for (Sala sala : salas.values()) {
            descripciones.add(sala.describir());
        }
        return descripciones;
    }

    private void eliminar(Sala sala) {
        salas.remove(sala.getNombre(), sala);
    }
}
