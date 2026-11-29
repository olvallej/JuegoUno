package modelo;

/** Error de regla de juego, de sala o de protocolo que debe comunicarse al jugador. */
public class UnoException extends Exception {
    private static final long serialVersionUID = 1L;

    public UnoException(String mensaje) {
        super(mensaje);
    }
}
