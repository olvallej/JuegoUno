package modelo;

public enum Color {
    ROJO, AMARILLO, VERDE, AZUL, NEGRO;

    public static Color parsear(String texto) throws UnoException {
        if (texto == null) {
            throw new UnoException("Color vacío");
        }
        try {
            return valueOf(texto.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new UnoException("Color no válido: " + texto);
        }
    }
}
