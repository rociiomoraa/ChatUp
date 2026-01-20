package servidor;

import java.io.*;
import java.net.Socket;

/**
 * HiloServidorChatUp
 *
 * Esta clase representa un hilo independiente que gestiona
 * la comunicación entre el servidor y un cliente concreto.
 *
 * Cada cliente conectado tiene su propia instancia de este hilo,
 * lo que permite que varios usuarios interactúen de forma simultánea.
 */
public class HiloServidorChatUp extends Thread {

    // Socket asociado al cliente
    private Socket socket;

    // Referencia al objeto compartido con la información global del servidor
    private InfoHilos infoh;

    // Referencia al servidor para poder escribir en el log visual
    private ServidorChatUp servidor;

    // Canales de entrada y salida del cliente
    private BufferedReader entrada;
    private PrintWriter salida;

    // Nombre del cliente conectado
    private String nombreCliente = "";

    /**
     * Constructor del hilo.
     * Inicializa el socket del cliente y prepara los streams
     * de entrada y salida para la comunicación.
     */
    public HiloServidorChatUp(Socket socket, InfoHilos infoh, ServidorChatUp servidor) {
        this.socket = socket;
        this.infoh = infoh;
        this.servidor = servidor;

        try {
            entrada = new BufferedReader(
                    new InputStreamReader(socket.getInputStream())
            );
            salida = new PrintWriter(
                    socket.getOutputStream(),
                    true // autoflush para enviar los mensajes inmediatamente
            );
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /**
     * Método principal del hilo.
     * Se ejecuta automáticamente al llamar a start().
     */
    @Override
    public void run() {
        try {
            /*
             * 1. El primer mensaje que envía el cliente es su nombre.
             *    Se recibe con el formato: NOMBRE:usuario
             */
            String linea = entrada.readLine();
            if (linea != null && linea.startsWith("NOMBRE:")) {

                // Extraemos y guardamos el nombre del cliente
                nombreCliente = linea.substring(7).trim();
                servidor.log("Cliente conectado: " + nombreCliente);

                /*
                 * 2. Se añade el cliente a la estructura compartida del servidor,
                 *    guardando su nombre y su canal de salida.
                 */
                infoh.addCliente(nombreCliente, salida);

                /*
                 * 3. Se envía al cliente recién conectado la lista completa
                 *    de usuarios que ya están conectados.
                 */
                salida.println("USERS:" + infoh.getUsuarios());

                /*
                 * 4. Se notifica al resto de clientes que este usuario
                 *    acaba de conectarse.
                 */
                infoh.broadcast("JOIN:" + nombreCliente);
            }

            /*
             * 5. Bucle principal de lectura de mensajes.
             *    El hilo permanece escuchando hasta que el cliente se desconecta.
             */
            while ((linea = entrada.readLine()) != null) {

                // Código especial para cerrar la conexión del cliente
                if (linea.equals("*****")) {
                    break;
                }

                /*
                 * Se reenvía el mensaje a todos los clientes conectados
                 * con el formato:
                 * MSG:usuario:mensaje
                 */
                infoh.broadcast("MSG:" + nombreCliente + ":" + linea);
            }

        } catch (IOException ignored) {
            // Excepción ignorada para evitar que el servidor caiga
        } finally {
            // Garantiza que la desconexión se gestione correctamente
            cerrarConexion();
        }
    }

    /**
     * Método encargado de cerrar correctamente la conexión del cliente
     * y actualizar el estado global del servidor.
     */
    private void cerrarConexion() {
        try {
            socket.close();
        } catch (IOException ignored) {}

        /*
         * Se elimina el cliente de la lista de conectados
         * y se avisa al resto de usuarios.
         */
        infoh.removeCliente(nombreCliente);
        infoh.broadcast("LEAVE:" + nombreCliente);

        // Se registra la desconexión en el log del servidor
        servidor.log(
                "Cliente desconectado: " + nombreCliente +
                        " | Actuales: " + infoh.getActuales()
        );
    }
}
