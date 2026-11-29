package modelo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Random;

/** Mazo de 108 cartas con pila de descarte. NO es thread-safe: lo protege Partida. */
public class Mazo {
    private final Deque<Carta> pilaRobo = new ArrayDeque<>();
    private final List<Carta> descarte = new ArrayList<>();
    private final Random random;

    public Mazo(Random random) {
        this.random = random;
        List<Carta> todas = new ArrayList<>(108);
        for (Color color : Color.values()) {
            if (color == Color.NEGRO) {
                continue;
            }
            for (Valor valor : Valor.values()) {
                if (valor.esComodin()) {
                    continue;
                }
                int copias = (valor == Valor.CERO) ? 1 : 2;
                for (int i = 0; i < copias; i++) {
                    todas.add(new Carta(color, valor));
                }
            }
        }
        for (int i = 0; i < 4; i++) {
            todas.add(new Carta(Color.NEGRO, Valor.COMODIN));
            todas.add(new Carta(Color.NEGRO, Valor.MAS_CUATRO));
        }
        Collections.shuffle(todas, random);
        pilaRobo.addAll(todas);
    }

    /** Roba la carta superior; recicla el descarte si hace falta. Devuelve null si no queda ninguna. */
    public Carta robar() {
        if (pilaRobo.isEmpty()) {
            reciclarDescarte();
        }
        return pilaRobo.pollFirst();
    }

    public void descartar(Carta carta) {
        descarte.add(carta);
    }

    public void devolverAlFondo(Carta carta) {
        pilaRobo.addLast(carta);
    }

    private void reciclarDescarte() {
        if (descarte.size() <= 1) {
            return;
        }
        Carta tope = descarte.remove(descarte.size() - 1);
        Collections.shuffle(descarte, random);
        pilaRobo.addAll(descarte);
        descarte.clear();
        descarte.add(tope);
    }
}
