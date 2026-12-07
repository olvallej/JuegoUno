package servidor;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;

import persistencia.RepositorioPerfilesXML;

/**
 * Se detiene escribiendo "salir" o con Ctrl+C (en ambos casos se vuelcan los perfiles pendientes).
 */
public class MainServidor {

    public static void main(String[] args) throws Exception {
        int puerto = args.length > 0 ? Integer.parseInt(args[0]) : 5555;
        Path perfiles = Path.of(args.length > 1 ? args[1] : "perfiles.xml");

        Servidor servidor = new Servidor(puerto, new RepositorioPerfilesXML(perfiles));
        Runtime.getRuntime().addShutdownHook(new Thread(servidor::detener, "uno-parada"));
        servidor.iniciar();
        System.out.println("Servidor Uno en el puerto " + puerto + ", perfiles en " + perfiles.toAbsolutePath()
                + ". Escribe 'salir' para detenerlo.");

        BufferedReader consola = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        String linea;
        while ((linea = consola.readLine()) != null) {
            if (linea.trim().equalsIgnoreCase("salir")) {
                servidor.detener();
                return;
            }
        }
        // Sin consola (p. ej. ejecutado en segundo plano): seguir hasta que llegue una señal de parada.
        new CountDownLatch(1).await();
    }
}
