# Uno cliente-servidor en Java (solo JDK)

Requiere Java 17 o superior. Sin librerías externas ni base de datos (los perfiles se guardan en XML).



## Ejecutar
Servidor (puerto y fichero opcionales):
    java -cp out uno.servidor.MainServidor [5555] [perfiles.xml]
Cliente (uno por jugador, en terminales distintas):
    java -cp out uno.cliente.MainCliente [localhost] [5555] [--sin-color]
Para jugar desde otros equipos, sustituye `localhost` por la IP del servidor y abre el puerto.

## Cómo se juega (cliente de consola)
    /salas                    lista las salas
    /crear <sala> <2-6>       crea una sala (serás el anfitrión)
    /unir <sala>              te unes a una sala
    /iniciar                  empieza la partida (anfitrión, mínimo 2 jugadores)
    /jugar <n> [color] [uno]  juega la carta nº n de tu mano
                              color: solo con comodines (rojo, amarillo, verde, azul; vale r, v, am, az)
                              uno: obligatorio al quedarte con 1 carta, o robas 2 de castigo
    /robar, /pasar            robas una carta; si es jugable puedes jugarla o pasar
    /mano, /mesa, /perfil, /abandonar, /salir, /ayuda
    Texto sin '/'             chat de la sala

## Estructura
    modelo        reglas del juego sin red (Carta, Mazo, Partida, PartidaListener)
    protocolo     mensajes de texto compartidos por cliente y servidor
    servidor      Servidor, GestorSalas, Sala, ManejadorCliente, MainServidor
    cliente       ClienteUno (núcleo sin interfaz), ClienteListener, ClienteConsola, MainCliente
    persistencia  RepositorioPerfiles (interfaz), RepositorioPerfilesXML, AlmacenXML, PerfilJugador

## Hilos
Servidor: 1 hilo aceptador + por cliente 1 hilo lector (pool) y 1 hilo escritor con cola
(un cliente lento no bloquea a la sala) + 1 hilo de escritura XML. Cada sala tiene su propio
monitor, así que salas distintas juegan en paralelo.
Cliente: hilo lector de red + hilo de teclado + hilo principal esperando el cierre.

## Añadir una interfaz gráfica (opcional)
En caso de querer añadir una interfaz gráfica, crear una clase que implemente `ClienteListener` 

## Protocolo (una línea por mensaje, campos separados por ';')
Cliente -> Servidor: NOMBRE;alias | LISTAR | CREAR_SALA;sala;max | UNIRSE;sala | SALIR_SALA | INICIAR |
JUGAR;ROJO_CINCO[;COLOR|-][;UNO] | ROBAR | PASAR | MANO | CHAT;texto | PERFIL | SALIR
Servidor -> Cliente: OK;... | ERROR;msg | SALAS;... | JUGADOR_UNIDO | JUGADOR_SALIO | NUEVO_ANFITRION |
PARTIDA_INICIADA | CARTAS | MANO | CARTA_INICIAL | JUGADA | ROBO | TURNO | PENALIZACION_UNO | FIN | CHAT | PERFIL
Cartas: COLOR_VALOR (ROJO_CINCO, AZUL_MAS_DOS, NEGRO_MAS_CUATRO...).
