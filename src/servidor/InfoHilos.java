package servidor;

import java.io.PrintWriter;
import java.net.Socket;
import java.util.*;

/**
 * ════════════════════════════════════════════════════════════════════
 *  InfoHilos — Estado compartido entre todos los hilos del servidor
 * ════════════════════════════════════════════════════════════════════
 *
 * Atributos requeridos por el enunciado:
 *  - int conexiones       → total histórico de conexiones
 *  - int actuales         → clientes conectados ahora mismo
 *  - int maximo           → límite máximo de clientes simultáneos
 *  - Socket tabla[]       → array de sockets (uno por cliente)
 *  - String mensajes      → acumulador de mensajes del chat
 *
 * Además gestiona:
 *  - Mapa nick → PrintWriter para broadcast eficiente
 *  - Canales y sus miembros
 *  - Historial de mensajes por canal
 *  - Mensajes privados punto a punto
 */
public class InfoHilos {

    // ── Atributos exigidos explícitamente por el enunciado ────────────────

    /**
     * Número máximo de clientes permitidos simultáneamente.
     * Recibe el valor de numMaxConexiones del servidor.
     */
    private final int maximo;

    /**
     * Total histórico de conexiones desde que arrancó el servidor.
     * Se incrementa en 1 cada vez que un cliente se conecta.
     * Se usa también como índice para rellenar tabla[].
     */
    private int conexiones = 0;

    /**
     * Número de clientes conectados en este momento.
     * Se incrementa al conectarse y se decrementa al desconectarse.
     */
    private int actuales = 0;

    /**
     * Array de sockets de los clientes conectados.
     * Permite tener el control de todos los clientes para poder
     * enviarles los mensajes del chat.
     * Tamaño fijo = maximo (numMaxConexiones).
     */
    private final Socket[] tabla;

    /**
     * Acumulador de todos los mensajes del chat general.
     * Cada nuevo mensaje se concatena aquí con un salto de línea.
     * Equivale al atributo "String mensajes" del enunciado.
     */
    private String mensajes = "";

    // ── Atributos adicionales para el protocolo avanzado ─────────────────

    // nick → canal de escritura hacia ese cliente
    private final Map<String, PrintWriter> clientes = new HashMap<>();

    // canal → conjunto de nicks suscritos (orden de inserción)
    private final Map<String, Set<String>> canales = new LinkedHashMap<>();

    // canal → historial de mensajes (máximo 200 por canal)
    private final Map<String, List<String>> historialCanales = new HashMap<>();

    // ─────────────────────────────────────────────────────────────────────

    /**
     * Constructor requerido por el enunciado.
     * Inicializa todos los atributos y crea el canal "general" por defecto.
     *
     * @param maximo Número máximo de clientes (numMaxConexiones)
     */
    public InfoHilos(int maximo) {
        this.maximo  = maximo;
        this.tabla   = new Socket[maximo];   // array de sockets del enunciado
        this.mensajes = "";                  // acumulador vacío al inicio

        // Canal general siempre disponible desde el arranque
        canales.put("general", new LinkedHashSet<>());
        historialCanales.put("general", new ArrayList<>());
    }

    // ════════════════════════════════════════════════════════════════════
    //  Métodos requeridos por el enunciado
    // ════════════════════════════════════════════════════════════════════

    /**
     * Almacena el socket del cliente en la posición indicada del array tabla[].
     * El índice es el valor actual de conexiones ANTES de incrementarlo.
     * Llamado desde el servidor tras aceptar cada nueva conexión.
     *
     * @param socket  Socket del cliente recién conectado
     * @param indice  Posición en tabla[] (= conexiones antes de ++)
     */
    public synchronized void anadirATabla(Socket socket, int indice) {
        if (indice >= 0 && indice < tabla.length) {
            tabla[indice] = socket;
        }
    }

    /**
     * Devuelve el acumulador completo de mensajes del chat.
     * Usado en HiloServidorChatUp para enviar el historial
     * al cliente recién conectado (txt = infoh.getMensajes()).
     */
    public synchronized String getMensajes() {
        return mensajes;
    }

    /**
     * Reemplaza el acumulador de mensajes.
     * Se llama con: infoh.setMensajes(infoh.getMensajes() + cadena + "\n")
     *
     * @param m Nuevo valor del acumulador
     */
    public synchronized void setMensajes(String m) {
        mensajes = m;
    }

    /**
     * Devuelve el número total histórico de conexiones.
     * Usado como índice al llamar a anadirATabla().
     */
    public synchronized int getConexiones() {
        return conexiones;
    }

    /**
     * Devuelve el número de clientes actualmente conectados.
     */
    public synchronized int getActuales() {
        return actuales;
    }

    /**
     * Devuelve el límite máximo de clientes configurado.
     */
    public synchronized int getMaximo() {
        return maximo;
    }

    // ════════════════════════════════════════════════════════════════════
    //  Control de capacidad
    // ════════════════════════════════════════════════════════════════════

    /**
     * Indica si el chat ha alcanzado el número máximo de clientes.
     * El servidor consulta esto antes de aceptar cada nueva conexión.
     *
     * @return true si clientes.size() >= maximo
     */
    public synchronized boolean chatLleno() {
        return clientes.size() >= maximo;
    }

    // ════════════════════════════════════════════════════════════════════
    //  Gestión de clientes
    // ════════════════════════════════════════════════════════════════════

    /**
     * Registra un nuevo cliente en el sistema.
     * Incrementa conexiones y actuales, guarda el PrintWriter
     * y suscribe al cliente al canal "general" automáticamente.
     *
     * @param nombre Nick del usuario
     * @param out    Canal de escritura hacia ese cliente
     */
    public synchronized void addCliente(String nombre, PrintWriter out) {
        clientes.put(nombre, out);
        conexiones++;   // total histórico (nunca baja)
        actuales++;     // activos ahora mismo
        // Todo usuario nuevo entra al canal general
        canales.get("general").add(nombre);
    }

    /**
     * Elimina un cliente del sistema y de todos sus canales.
     * Decrementa actuales (nunca por debajo de 0).
     *
     * @param nombre Nick del usuario a eliminar
     */
    public synchronized void removeCliente(String nombre) {
        clientes.remove(nombre);
        actuales = Math.max(0, actuales - 1);
        // Eliminar de todos los canales en los que participaba
        for (Set<String> miembros : canales.values()) {
            miembros.remove(nombre);
        }
    }

    /**
     * Comprueba si ya existe un usuario con ese nick.
     * Usado para evitar nicknames duplicados.
     *
     * @param nombre Nick a comprobar
     * @return true si el nick ya está en uso
     */
    public synchronized boolean nombreEnUso(String nombre) {
        return clientes.containsKey(nombre);
    }

    // ════════════════════════════════════════════════════════════════════
    //  Gestión de canales
    // ════════════════════════════════════════════════════════════════════

    /**
     * Crea un canal nuevo si no existía.
     * Notifica a todos los clientes con NEW_CHANNEL.
     *
     * @param nombreCanal Nombre del canal (sin #)
     * @param creador     Nick del usuario que lo crea
     * @return true si se creó, false si ya existía
     */
    public synchronized boolean crearCanal(String nombreCanal, String creador) {
        if (canales.containsKey(nombreCanal)) return false;
        canales.put(nombreCanal, new LinkedHashSet<>());
        historialCanales.put(nombreCanal, new ArrayList<>());
        broadcast("NEW_CHANNEL:" + nombreCanal + ":0");
        return true;
    }

    /**
     * Suscribe a un usuario a un canal.
     * Si el canal no existe, lo crea primero.
     * Envía el historial reciente (últimos 50 mensajes) al usuario.
     *
     * @param nombreCanal Canal al que unirse
     * @param usuario     Nick del usuario
     */
    public synchronized void unirseACanal(String nombreCanal, String usuario) {
        if (!canales.containsKey(nombreCanal)) {
            canales.put(nombreCanal, new LinkedHashSet<>());
            historialCanales.put(nombreCanal, new ArrayList<>());
            broadcast("NEW_CHANNEL:" + nombreCanal + ":0");
        }

        canales.get(nombreCanal).add(usuario);

        // Enviar historial reciente al usuario recién unido
        PrintWriter pw = clientes.get(usuario);
        if (pw != null) {
            List<String> hist = historialCanales.get(nombreCanal);
            int inicio = Math.max(0, hist.size() - 50);
            for (int i = inicio; i < hist.size(); i++) {
                pw.println(hist.get(i));
            }
        }

        int numMiembros = canales.get(nombreCanal).size();
        broadcastCanal(nombreCanal,
                "CHANNEL_JOIN:" + nombreCanal + ":" + usuario + ":" + numMiembros);
        broadcast("CHANNEL_STATS:" + nombreCanal + ":" + numMiembros);
    }

    /**
     * Desuscribe a un usuario de un canal.
     * No se puede salir del canal "general".
     *
     * @param nombreCanal Canal del que salir
     * @param usuario     Nick del usuario
     */
    public synchronized void salirDeCanal(String nombreCanal, String usuario) {
        Set<String> m = canales.get(nombreCanal);
        if (m == null) return;
        m.remove(usuario);
        int numMiembros = m.size();
        broadcastCanal(nombreCanal,
                "CHANNEL_LEAVE:" + nombreCanal + ":" + usuario + ":" + numMiembros);
        broadcast("CHANNEL_STATS:" + nombreCanal + ":" + numMiembros);
    }

    /**
     * Devuelve la lista de nombres de todos los canales existentes.
     */
    public synchronized List<String> getCanales() {
        return new ArrayList<>(canales.keySet());
    }

    /**
     * Devuelve una cadena con los canales y su número de miembros.
     * Formato: "canal:n,canal:n,..."
     * Usada al enviar el estado inicial a un cliente nuevo.
     */
    public synchronized String getCanalesConStats() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Set<String>> e : canales.entrySet()) {
            if (sb.length() > 0) sb.append(",");
            sb.append(e.getKey()).append(":").append(e.getValue().size());
        }
        return sb.toString();
    }

    /**
     * Devuelve los nicks de los miembros de un canal, separados por coma.
     *
     * @param nombreCanal Canal a consultar
     * @return CSV de nicks, o cadena vacía si el canal no existe
     */
    public synchronized String getMiembrosCanal(String nombreCanal) {
        Set<String> m = canales.get(nombreCanal);
        return m == null ? "" : String.join(",", m);
    }

    /**
     * Comprueba si un usuario pertenece a un canal concreto.
     *
     * @param nombreCanal Canal a consultar
     * @param usuario     Nick a buscar
     * @return true si el usuario está suscrito a ese canal
     */
    public synchronized boolean esMiembroDeCanal(String nombreCanal, String usuario) {
        Set<String> m = canales.get(nombreCanal);
        return m != null && m.contains(usuario);
    }

    // ════════════════════════════════════════════════════════════════════
    //  Mensajería
    // ════════════════════════════════════════════════════════════════════

    /**
     * Envía un mensaje a TODOS los clientes conectados.
     * Usado para notificaciones globales (JOIN, LEAVE, NEW_CHANNEL, etc.).
     *
     * @param mensaje Cadena con el protocolo ya formateado
     */
    public synchronized void broadcast(String mensaje) {
        for (PrintWriter pw : clientes.values()) {
            pw.println(mensaje);
        }
    }

    /**
     * Envía un mensaje solo a los miembros de un canal concreto.
     * Guarda el mensaje en el historial del canal (máx. 200 entradas).
     *
     * @param nombreCanal Canal destinatario
     * @param mensaje     Mensaje formateado con el protocolo
     */
    public synchronized void broadcastCanal(String nombreCanal, String mensaje) {
        Set<String> miembros = canales.get(nombreCanal);
        if (miembros == null) return;

        // Guardar en historial (máx 200 mensajes por canal)
        List<String> hist = historialCanales.get(nombreCanal);
        if (hist != null) {
            hist.add(mensaje);
            if (hist.size() > 200) hist.remove(0);
        }

        for (String nick : miembros) {
            PrintWriter pw = clientes.get(nick);
            if (pw != null) pw.println(mensaje);
        }
    }

    /**
     * Envía un mensaje privado de remitente a destino.
     * Ambos reciben el mensaje (el remitente ve su propio envío).
     * Formato enviado: PRIV:<remitente>:<destino>:<texto>
     *
     * @param destino   Nick del destinatario
     * @param remitente Nick del que envía
     * @param texto     Contenido del mensaje
     * @return true si el destinatario existe y el mensaje se entregó
     */
    public synchronized boolean mensajePrivado(String destino,
                                               String remitente,
                                               String texto) {
        PrintWriter pwD = clientes.get(destino);
        PrintWriter pwR = clientes.get(remitente);

        if (pwD == null) {
            // Destinatario no encontrado → notificar al remitente
            if (pwR != null) {
                pwR.println("SYSTEM:El usuario '" + destino +
                        "' no está conectado.");
            }
            return false;
        }

        String payload = "PRIV:" + remitente + ":" + destino + ":" + texto;
        pwD.println(payload);
        if (pwR != null && !remitente.equals(destino)) {
            pwR.println(payload);
        }
        return true;
    }

    // ════════════════════════════════════════════════════════════════════
    //  Consultas de estado
    // ════════════════════════════════════════════════════════════════════

    /**
     * Devuelve los nicks de todos los usuarios conectados, separados por coma.
     * Se envía al cliente al conectarse para mostrar quién está en línea.
     */
    public synchronized String getUsuarios() {
        return String.join(",", clientes.keySet());
    }
}