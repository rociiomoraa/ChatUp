package servidor;

import java.io.PrintWriter;
import java.util.HashMap;
import java.util.Map;

/**
 * InfoHilos
 *
 * Clase encargada de gestionar la información compartida
 * entre todos los hilos del servidor.
 *
 * Centraliza la lista de clientes conectados, controla el
 * número máximo permitido y ofrece métodos seguros para
 * la comunicación entre usuarios.
 */
public class InfoHilos {

    // Número máximo de clientes permitidos en el chat
    private final int maximo;

    // Mapa que relaciona el nombre del usuario con su canal de salida
    private final Map<String, PrintWriter> clientes = new HashMap<>();

    /**
     * Constructor.
     * Inicializa la estructura con el número máximo de clientes.
     */
    public InfoHilos(int maximo) {
        this.maximo = maximo;
    }

    /**
     * Comprueba si el chat ha alcanzado el número máximo de usuarios.
     * Se sincroniza para evitar inconsistencias entre hilos.
     */
    public synchronized boolean chatLleno() {
        return clientes.size() >= maximo;
    }

    /**
     * Añade un nuevo cliente al mapa de usuarios conectados.
     *
     * @param nombre Nombre del usuario
     * @param out    Canal de salida asociado al cliente
     */
    public synchronized void addCliente(String nombre, PrintWriter out) {
        clientes.put(nombre, out);
    }

    /**
     * Elimina un cliente de la lista de usuarios conectados.
     *
     * @param nombre Nombre del usuario a eliminar
     */
    public synchronized void removeCliente(String nombre) {
        clientes.remove(nombre);
    }

    /**
     * Envía un mensaje a todos los clientes conectados.
     * Este método se utiliza tanto para mensajes normales
     * como para notificaciones de conexión y desconexión.
     *
     * @param mensaje Mensaje a difundir
     */
    public synchronized void broadcast(String mensaje) {
        for (PrintWriter pw : clientes.values()) {
            pw.println(mensaje);
        }
    }

    /**
     * Devuelve una cadena con los nombres de todos los usuarios
     * conectados, separados por comas.
     * Se utiliza para enviar la lista inicial al nuevo cliente.
     */
    public synchronized String getUsuarios() {
        return String.join(",", clientes.keySet());
    }

    /**
     * Devuelve el número actual de clientes conectados.
     */
    public synchronized int getActuales() {
        return clientes.size();
    }
}
