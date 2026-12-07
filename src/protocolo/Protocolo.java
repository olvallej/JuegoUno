package protocolo;

import java.util.Collection;
import java.util.regex.Pattern;

/**
 * Protocolo de texto: un mensaje por línea, campos separados por ';'.
 * Está en su propio paquete para que el futuro cliente (consola o gráfico) lo reutilice tal cual.
 */
public final class Protocolo {
    public static final String SEP = ";";

    // ----- Cliente -> Servidor -----
    public static final String CMD_NOMBRE = "NOMBRE";           // NOMBRE;alias
    public static final String CMD_LISTAR = "LISTAR";           // LISTAR
    public static final String CMD_CREAR_SALA = "CREAR_SALA";   // CREAR_SALA;sala;maxJugadores
    public static final String CMD_UNIRSE = "UNIRSE";           // UNIRSE;sala
    public static final String CMD_SALIR_SALA = "SALIR_SALA";   // SALIR_SALA
    public static final String CMD_INICIAR = "INICIAR";         // INICIAR (solo anfitrión)
    public static final String CMD_JUGAR = "JUGAR";             // JUGAR;ROJO_CINCO[;COLOR|-][;UNO]
    public static final String CMD_ROBAR = "ROBAR";             // ROBAR
    public static final String CMD_PASAR = "PASAR";             // PASAR
    public static final String CMD_MANO = "MANO";               // MANO
    public static final String CMD_CHAT = "CHAT";               // CHAT;texto
    public static final String CMD_PERFIL = "PERFIL";           // PERFIL
    public static final String CMD_UNO = "UNO";                 // UNO (dentro del plazo tras quedarte con 1 carta)
    public static final String CMD_SALIR = "SALIR";             // SALIR

    // ----- Servidor -> Cliente -----
    public static final String OK = "OK";
    public static final String ERROR = "ERROR";
    public static final String ADIOS = "ADIOS";
    public static final String SALAS = "SALAS";
    public static final String PERFIL = "PERFIL";
    public static final String JUGADOR_UNIDO = "JUGADOR_UNIDO";
    public static final String JUGADOR_SALIO = "JUGADOR_SALIO";
    public static final String NUEVO_ANFITRION = "NUEVO_ANFITRION";
    public static final String PARTIDA_INICIADA = "PARTIDA_INICIADA";
    public static final String CARTAS = "CARTAS";
    public static final String MANO = "MANO";
    public static final String CARTA_INICIAL = "CARTA_INICIAL";
    public static final String JUGADA = "JUGADA";
    public static final String ROBO = "ROBO";
    public static final String TURNO = "TURNO";
    public static final String PENALIZACION_UNO = "PENALIZACION_UNO";
    public static final String UNO_PENDIENTE = "UNO_PENDIENTE"; // UNO_PENDIENTE;jugador;segundos
    public static final String UNO_DICHO = "UNO_DICHO";
    public static final String FIN = "FIN";
    public static final String CHAT = "CHAT";

    private static final Pattern NOMBRE_VALIDO = Pattern.compile("[A-Za-z0-9_]{3,16}");

    private Protocolo() {
    }

    /** Divide una línea en campos; el primero (el comando) se normaliza a mayúsculas. */
    public static String[] parsear(String linea) {
        String[] partes = linea.trim().split(SEP, -1);
        for (int i = 0; i < partes.length; i++) {
            partes[i] = partes[i].trim();
        }
        partes[0] = partes[0].toUpperCase();
        return partes;
    }

    public static String mensaje(String tipo, Object... campos) {
        StringBuilder sb = new StringBuilder(tipo);
        for (Object campo : campos) {
            sb.append(SEP).append(campo);
        }
        return sb.toString();
    }

    public static String unir(Collection<?> elementos) {
        StringBuilder sb = new StringBuilder();
        for (Object e : elementos) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(e);
        }
        return sb.toString();
    }

    public static boolean nombreValido(String nombre) {
        return nombre != null && NOMBRE_VALIDO.matcher(nombre).matches();
    }
}

