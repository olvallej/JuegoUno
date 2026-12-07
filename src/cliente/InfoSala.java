package cliente;

/** Resumen de una sala tal y como la anuncia el servidor ("nombre,jugadores/max,ESTADO"). */
public record InfoSala(String nombre, int jugadores, int max, String estado) {

    public static InfoSala parsear(String texto) {
        String[] partes = texto.split(",");
        String[] cupo = partes[1].split("/");
        return new InfoSala(partes[0], Integer.parseInt(cupo[0]), Integer.parseInt(cupo[1]), partes[2]);
    }

    public boolean enJuego() {
        return "EN_JUEGO".equals(estado);
    }
}
