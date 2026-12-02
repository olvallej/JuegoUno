package persistencia;


public class PerfilJugador {
    private String nombre;
    private int partidasJugadas;
    private int partidasGanadas;

    public PerfilJugador() {
    }

    public PerfilJugador(String nombre) {
        this.nombre = nombre;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public int getPartidasJugadas() {
        return partidasJugadas;
    }

    public void setPartidasJugadas(int partidasJugadas) {
        this.partidasJugadas = partidasJugadas;
    }

    public int getPartidasGanadas() {
        return partidasGanadas;
    }

    public void setPartidasGanadas(int partidasGanadas) {
        this.partidasGanadas = partidasGanadas;
    }

    public PerfilJugador copia() {
        PerfilJugador p = new PerfilJugador(nombre);
        p.partidasJugadas = partidasJugadas;
        p.partidasGanadas = partidasGanadas;
        return p;
    }
}
