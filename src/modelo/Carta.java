package modelo;

import java.util.Objects;

/** Carta inmutable. Su representación en texto es COLOR_VALOR, p. ej. ROJO_CINCO o NEGRO_MAS_CUATRO. */
public record Carta(Color color, Valor valor) {

    public Carta {
        Objects.requireNonNull(color);
        Objects.requireNonNull(valor);
        if (valor.esComodin() != (color == Color.NEGRO)) {
            throw new IllegalArgumentException("Combinación inválida: " + color + " " + valor);
        }
    }

    public static Carta parsear(String texto) throws UnoException {
        if (texto == null) {
            throw new UnoException("Carta vacía");
        }
        String t = texto.trim().toUpperCase();
        int i = t.indexOf('_');
        if (i <= 0) {
            throw new UnoException("Formato de carta inválido: " + texto);
        }
        Color color = Color.parsear(t.substring(0, i));
        Valor valor;
        try {
            valor = Valor.valueOf(t.substring(i + 1));
        } catch (IllegalArgumentException e) {
            throw new UnoException("Valor de carta no válido: " + texto);
        }
        try {
            return new Carta(color, valor);
        } catch (IllegalArgumentException e) {
            throw new UnoException(e.getMessage());
        }
    }

    @Override
    public String toString() {
        return color + "_" + valor;
    }
}
