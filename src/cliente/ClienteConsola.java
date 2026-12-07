package cliente;

import java.io.BufferedReader;

import java.io.IOException;
import java.io.PrintStream;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import modelo.Carta;
import modelo.Color;
import modelo.UnoException;
import modelo.Valor;

/**
 * Interfaz de consola sobre ClienteUno. Dos hilos: uno lee el teclado (daemon) y otro, el lector de
 * red de ClienteUno, imprime los eventos del servidor según llegan. El hilo principal espera a que
 * termine la conexión.
 */
public final class ClienteConsola implements ClienteListener {
    private static final String RESET = "\u001B[0m";

    private final ClienteUno cliente;
    private final BufferedReader entrada;
    private final PrintStream salida;
    private final boolean colores;
    private final CountDownLatch fin = new CountDownLatch(1);
    private final BlockingQueue<Boolean> resultadoNombre = new LinkedBlockingQueue<>();

    public ClienteConsola(String host, int puerto, BufferedReader entrada, PrintStream salida, boolean colores) {
        this.cliente = new ClienteUno(host, puerto, this);
        this.entrada = entrada;
        this.salida = salida;
        this.colores = colores;
    }

    /** Bloquea hasta que se cierra la conexión. */
    public void ejecutar() throws InterruptedException {
        try {
            cliente.conectar();
        } catch (IOException e) {
            imprimir("No se pudo conectar con el servidor: " + e.getMessage());
            return;
        }
        Thread teclado = new Thread(this::bucleEntrada, "uno-consola-teclado");
        teclado.setDaemon(true);
        teclado.start();
        fin.await();
        imprimir("Hasta pronto.");
    }

    // ---------- entrada del usuario ----------

    private void bucleEntrada() {
        try {
            if (!pedirNombre()) {
                cliente.salir();
                return;
            }
            imprimir("Escribe /ayuda para ver los comandos. Empieza con /salas, /crear o /unir.");
            String linea;
            while ((linea = entrada.readLine()) != null) {
                procesar(linea.trim());
            }
            cliente.salir(); // fin de la entrada estándar
        } catch (IOException e) {
            cliente.salir();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private boolean pedirNombre() throws IOException, InterruptedException {
        while (true) {
            salida.print("Tu nombre (3-16 letras, números o _): ");
            salida.flush();
            String nombre = entrada.readLine();
            if (nombre == null) {
                return false;
            }
            nombre = nombre.trim();
            if (nombre.isEmpty()) {
                continue;
            }
            cliente.enviarNombre(nombre);
            Boolean aceptado = resultadoNombre.poll(10, TimeUnit.SECONDS);
            if (aceptado == null) {
                imprimir("El servidor no responde.");
                return false;
            }
            if (aceptado) {
                return true;
            }
        }
    }

    private void procesar(String linea) {
        if (linea.isEmpty()) {
            return;
        }
        if (!linea.startsWith("/")) {
            if (cliente.getSala() == null) {
                imprimir("No estás en una sala. Escribe /ayuda.");
            } else {
                cliente.chat(linea);
            }
            return;
        }
        String[] a = linea.substring(1).split("\\s+");
        try {
            switch (a[0].toLowerCase()) {
                case "ayuda", "?" -> ayuda();
                case "salas" -> cliente.listarSalas();
                case "crear" -> {
                    exigir(a, 3, "/crear <sala> <maxJugadores 2-6>");
                    cliente.crearSala(a[1], numero(a[2]));
                }
                case "unir" -> {
                    exigir(a, 2, "/unir <sala>");
                    cliente.unirse(a[1]);
                }
                case "abandonar" -> cliente.abandonarSala();
                case "iniciar" -> cliente.iniciarPartida();
                case "jugar" -> jugar(a);
                case "uno" -> cliente.decirUno();
                case "robar" -> cliente.robar();
                case "pasar" -> cliente.pasar();
                case "mano" -> mostrarMano();
                case "mesa" -> mostrarMesa();
                case "perfil" -> cliente.pedirPerfil();
                case "salir" -> cliente.salir();
                default -> imprimir("Comando desconocido. Escribe /ayuda.");
            }
        } catch (UnoException e) {
            imprimir(rojo("Error: " + e.getMessage()));
        }
    }

    private void jugar(String[] a) throws UnoException {
        exigir(a, 2, "/jugar <nº carta> [color] [uno]");
        List<Carta> mano = cliente.getMano();
        int n = numero(a[1]);
        if (n < 1 || n > mano.size()) {
            throw new UnoException("Elige un número entre 1 y " + mano.size());
        }
        Carta carta = mano.get(n - 1);
        Color color = null;
        boolean uno = false;
        for (int i = 2; i < a.length; i++) {
            if (a[i].equalsIgnoreCase("uno")) {
                uno = true;
            } else {
                color = resolverColor(a[i]);
            }
        }
        if (carta.valor().esComodin() && color == null) {
            throw new UnoException("Con un comodín indica el color: /jugar " + n + " rojo|amarillo|verde|azul");
        }
        cliente.jugar(carta, color, uno);
    }

    private static void exigir(String[] a, int minimo, String uso) throws UnoException {
        if (a.length < minimo) {
            throw new UnoException("Uso: " + uso);
        }
    }

    private static int numero(String texto) throws UnoException {
        try {
            return Integer.parseInt(texto);
        } catch (NumberFormatException e) {
            throw new UnoException("'" + texto + "' no es un número");
        }
    }

    /** Admite nombre completo o prefijo no ambiguo (r, v, am, az...). */
    private static Color resolverColor(String texto) throws UnoException {
        String t = texto.toUpperCase();
        Color encontrado = null;
        for (Color c : Color.values()) {
            if (c != Color.NEGRO && c.name().startsWith(t)) {
                if (encontrado != null) {
                    throw new UnoException("Color ambiguo: '" + texto + "' (usa am o az)");
                }
                encontrado = c;
            }
        }
        if (encontrado == null) {
            throw new UnoException("Color no válido: " + texto);
        }
        return encontrado;
    }

    private void ayuda() {
        imprimir("""
                Comandos:
                  /salas                  lista las salas
                  /crear <sala> <2-6>     crea una sala y entras en ella
                  /unir <sala>            te unes a una sala
                  /iniciar                empieza la partida (solo el anfitrión)
                  /jugar <n> [color]      juega la carta nº n de tu mano (color: solo con comodines)
                  /uno                    díselo al servidor en los 5 s siguientes a quedarte con
                                          1 carta, o robarás 2 de castigo (también vale /jugar n uno)
                  /robar  /pasar          roba una carta / pasa tras robar
                  /mano  /mesa            muestra tu mano / el estado de la mesa
                  /perfil                 tus estadísticas
                  /abandonar              sales de la sala
                  /salir                  cierras el programa
                Cualquier texto sin '/' se envía como chat a tu sala.""");
    }

    // ---------- presentación ----------

    private void imprimir(String texto) {
        salida.println(texto);
    }

    private String ansi(Color color) {
        return switch (color) {
            case ROJO -> "\u001B[31m";
            case AMARILLO -> "\u001B[33m";
            case VERDE -> "\u001B[32m";
            case AZUL -> "\u001B[34m";
            case NEGRO -> "\u001B[1;35m";
        };
    }

    private String pintar(Color color, String texto) {
        return colores ? ansi(color) + texto + RESET : texto;
    }

    private String rojo(String texto) {
        return pintar(Color.ROJO, texto);
    }

    private static String nombreColor(Color c) {
        String n = c.name();
        return n.charAt(0) + n.substring(1).toLowerCase();
    }

    private static String textoValor(Valor v) {
        if (v.esNumero()) {
            return String.valueOf(v.ordinal());
        }
        return switch (v) {
            case SALTO -> "Salto";
            case REVERSA -> "Reversa";
            case MAS_DOS -> "+2";
            case COMODIN -> "Comodin";
            default -> "+4";
        };
    }

    private String formatear(Carta c) {
        String texto = c.color() == Color.NEGRO
                ? "[" + textoValor(c.valor()) + "]"
                : "[" + nombreColor(c.color()) + " " + textoValor(c.valor()) + "]";
        return pintar(c.color(), texto);
    }

    private String formatear(List<Carta> cartas) {
        StringBuilder sb = new StringBuilder();
        for (Carta c : cartas) {
            sb.append(formatear(c)).append(' ');
        }
        return sb.toString().trim();
    }

    private void mostrarMano() {
        List<Carta> mano = cliente.getMano();
        if (mano.isEmpty()) {
            imprimir("(no tienes cartas)");
            return;
        }
        imprimir("Tu mano (* = jugable ahora):");
        for (int i = 0; i < mano.size(); i++) {
            Carta c = mano.get(i);
            imprimir(String.format("  %2d) %s%s", i + 1, formatear(c), cliente.puedeJugar(c) ? " *" : ""));
        }
    }

    private void mostrarMesa() {
        Carta ultima = cliente.getUltimaCarta();
        if (ultima == null) {
            imprimir("No hay partida en curso.");
            return;
        }
        Color color = cliente.getColorActual();
        imprimir("Mesa: " + formatear(ultima) + "   Color actual: " + pintar(color, nombreColor(color)));
        StringBuilder sb = new StringBuilder("Cartas: ");
        for (Map.Entry<String, Integer> e : cliente.getCartasPorJugador().entrySet()) {
            sb.append(e.getKey()).append('=').append(e.getValue()).append("  ");
        }
        imprimir(sb.toString().trim());
    }

    // ---------- eventos del servidor (hilo lector de red) ----------

    @Override
    public void alAceptarNombre(String nombre) {
        resultadoNombre.offer(true);
        imprimir("Conectado como " + nombre + ".");
    }

    @Override
    public void alError(String mensaje) {
        if (cliente.getNombre() == null) {
            resultadoNombre.offer(false);
        }
        imprimir(rojo("Error: " + mensaje));
    }

    @Override
    public void alListarSalas(List<InfoSala> salas) {
        if (salas.isEmpty()) {
            imprimir("No hay salas. Crea una con /crear <sala> <2-6>.");
            return;
        }
        imprimir("Salas:");
        for (InfoSala s : salas) {
            imprimir(String.format("  %-16s %d/%d  %s", s.nombre(), s.jugadores(), s.max(),
                    s.enJuego() ? "en juego" : "esperando"));
        }
    }

    @Override
    public void alEntrarEnSala(String sala, List<String> jugadores) {
        imprimir("Estás en la sala " + sala + " con: " + String.join(", ", jugadores)
                + ". El anfitrión inicia con /iniciar.");
    }

    @Override
    public void alSalirDeSala() {
        imprimir("Has salido de la sala.");
    }

    @Override
    public void alUnirseJugador(String jugador, int jugadores, int max) {
        imprimir(jugador + " se une a la sala (" + jugadores + "/" + max + ").");
    }

    @Override
    public void alSalirJugador(String jugador) {
        imprimir(jugador + " ha salido de la sala.");
    }

    @Override
    public void alNuevoAnfitrion(String jugador) {
        imprimir(jugador + " es ahora el anfitrión.");
    }

    @Override
    public void alIniciarPartida(List<String> jugadores) {
        imprimir("\n=== ¡Empieza la partida! Orden: " + String.join(" -> ", jugadores) + " ===");
    }

    @Override
    public void alRecibirCartas(List<Carta> cartas) {
        if (cliente.getUltimaCarta() == null) {
            return; // reparto inicial: la mano se muestra al llegar tu turno
        }
        imprimir("Recibes: " + formatear(cartas));
        if (cliente.esMiTurno()) {
            mostrarMano();
            imprimir("Puedes jugar una carta marcada con * o /pasar.");
        }
    }

    @Override
    public void alRecibirMano(List<Carta> mano) {
        mostrarMano();
    }

    @Override
    public void alCartaInicial(Carta carta) {
        imprimir("Carta inicial: " + formatear(carta));
    }

    @Override
    public void alJugarCarta(String jugador, Carta carta, Color colorActual) {
        boolean yo = jugador.equals(cliente.getNombre());
        String extra = carta.valor().esComodin() ? " y elige " + pintar(colorActual, nombreColor(colorActual)) : "";
        imprimir((yo ? "Juegas " : jugador + " juega ") + formatear(carta) + extra);
    }

    @Override
    public void alRobar(String jugador, int cantidad) {
        if (cliente.getUltimaCarta() == null) {
            return; // reparto inicial
        }
        if (!jugador.equals(cliente.getNombre())) {
            imprimir(jugador + " roba " + cantidad + (cantidad == 1 ? " carta." : " cartas."));
        }
    }

    @Override
    public void alCambiarTurno(String jugador) {
        if (jugador.equals(cliente.getNombre())) {
            imprimir("\n=== ¡ES TU TURNO! ===");
            mostrarMesa();
            mostrarMano();
            imprimir("Usa /jugar <n> [color], /robar o /pasar.");
        } else {
            imprimir("Turno de " + jugador + ".");
        }
    }

    @Override
    public void alUnoPendiente(String jugador, int segundos) {
        if (jugador.equals(cliente.getNombre())) {
            imprimir(rojo("¡Te queda UNA carta! Escribe /uno en " + segundos + " segundos o robarás 2."));
        } else {
            imprimir(jugador + " se queda con una carta (tiene " + segundos + " s para decir UNO).");
        }
    }

    @Override
    public void alUnoDicho(String jugador) {
        imprimir(jugador.equals(cliente.getNombre()) ? "¡Dices UNO!" : jugador + " dice: ¡UNO!");
    }

    @Override
    public void alPenalizarUno(String jugador) {
        imprimir(jugador + " no dijo UNO a tiempo: ¡roba 2 cartas de castigo!");
    }

    @Override
    public void alTerminarPartida(String ganador) {
        boolean yo = ganador.equals(cliente.getNombre());
        imprimir("\n=== FIN DE LA PARTIDA: " + (yo ? "¡HAS GANADO!" : "gana " + ganador) + " ===");
        imprimir("El anfitrión puede escribir /iniciar para jugar otra, o /abandonar para salir de la sala.");
    }

    @Override
    public void alRecibirChat(String autor, String texto) {
        imprimir("[" + autor + "] " + texto);
    }

    @Override
    public void alRecibirPerfil(String nombre, int jugadas, int ganadas) {
        imprimir("Perfil de " + nombre + ": " + jugadas + " partidas jugadas, " + ganadas + " ganadas.");
    }

    @Override
    public void alDesconectar() {
        imprimir("Conexión cerrada.");
        fin.countDown();
    }
}
