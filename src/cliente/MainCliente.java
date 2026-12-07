package cliente;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

public class MainCliente {

    public static void main(String[] args) throws Exception {
        String host = "localhost";
        int puerto = 5555;
        boolean colores = true;
        int posicional = 0;
        for (String arg : args) {
            if (arg.equals("--sin-color")) {
                colores = false;
            } else if (posicional == 0) {
                host = arg;
                posicional++;
            } else {
                puerto = Integer.parseInt(arg);
            }
        }
        BufferedReader teclado = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        PrintStream pantalla = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        new ClienteConsola(host, puerto, teclado, pantalla, colores).ejecutar();
    }
}
