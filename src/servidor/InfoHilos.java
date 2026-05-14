package servidor;

import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.concurrent.*;

/**
 * InfoHilos — Clase compartida entre todos los hilos del servidor.
 * Todos los métodos son synchronized (seguridad en concurrencia).
 *
 * UD5 completo:
 *  [A1-A3] Login nick+password, SHA-256, fichero usuarios.txt
 *  [A5]    Roles ordinario / moderador
 *  [A6]    Pizarra común por canal (archivos compartidos)
 *  [A7]    Delegación temporal de permisos de moderador
 *  [A8]    Cifrado AES-256 de mensajes privados y archivos DM
 *  [A9]    Borrar mensaje/archivo propio ya enviado
 *  [Extra] Anti fuerza bruta: bloqueo por IP
 */
public class InfoHilos {

    // ── UD3 ───────────────────────────────────────────────────────────────
    private final int      maximo;
    private       int      conexiones = 0;
    private       int      actuales   = 0;
    private final Socket[] tabla;
    private       String   mensajes   = "";

    // ── Clientes y canales ────────────────────────────────────────────────
    private final Map<String, PrintWriter>  clientes         = new HashMap<>();
    private final Map<String, Set<String>>  canales          = new LinkedHashMap<>();
    private final Map<String, List<String>> historialCanales = new HashMap<>();

    // ── Seguridad ─────────────────────────────────────────────────────────
    private final Map<String, String[]>    datosUsuarios     = new HashMap<>();
    private final Map<String, String>      rolesConectados   = new HashMap<>();
    private final Map<String, Set<String>> baneadosPorCanal  = new HashMap<>();
    private final Map<String, String>      canalesSuspendidos= new HashMap<>();
    private final Map<String, Integer>     intentosFallidos  = new HashMap<>();
    private final Map<String, Long>        ipBloqueadas      = new HashMap<>();

    public  static final int  MAX_INTENTOS  = 3;
    private static final long BLOQUEO_MS    = 5 * 60 * 1000L;
    private static final String FICHERO_USUARIOS = "src/servidor/usuarios.txt";

    // ── [A6] Pizarra: canal -> lista de entradas ──────────────────────────
    // Formato de cada entrada: "PIZARRA_ID:<id>|NICK:<nick>|NOMBRE:<nombre>|DATOS:<base64>"
    private final Map<String, List<String>> pizarraPorCanal = new LinkedHashMap<>();
    private long contadorPizarra = 0;

    // ── [A7] Delegaciones temporales ─────────────────────────────────────
    // nick delegado -> rol original antes de la delegación ("ordinario")
    private final Map<String, String> delegacionesActivas = new HashMap<>();
    private final ScheduledExecutorService planificador =
            Executors.newScheduledThreadPool(2, r -> {
                Thread t = new Thread(r, "timer-delegacion");
                t.setDaemon(true);
                return t;
            });

    // ── [A8] Cifrado AES de sesión ────────────────────────────────────────
    private final CifradoAES cifrado = new CifradoAES();

    // ── [A9] Índice de mensajes: msgId -> "tipo|canal_o_dm|nick|textoOriginal"
    // tipo = "canal" o "dm"
    private final Map<String, String> indiceMensajes = new LinkedHashMap<>();
    private long contadorMsgId = 0;

    // ─────────────────────────────────────────────────────────────────────

    public InfoHilos(int maximo) {
        this.maximo = maximo;
        this.tabla  = new Socket[maximo];
        canales.put("general", new LinkedHashSet<>());
        historialCanales.put("general", new ArrayList<>());
        baneadosPorCanal.put("general", new HashSet<>());
        pizarraPorCanal.put("general", new ArrayList<>());
        cargarUsuarios();
    }

    // ════════════════════════════════════════════════════════════════════
    //  UD3 getters básicos
    // ════════════════════════════════════════════════════════════════════

    public synchronized void    anadirATabla(Socket s, int i) { if (i>=0&&i<tabla.length) tabla[i]=s; }
    public synchronized String  getMensajes()        { return mensajes;   }
    public synchronized void    setMensajes(String m){ mensajes = m;      }
    public synchronized int     getConexiones()      { return conexiones; }
    public synchronized int     getActuales()        { return actuales;   }
    public synchronized int     getMaximo()          { return maximo;     }
    public synchronized boolean chatLleno()          { return clientes.size() >= maximo; }

    // ════════════════════════════════════════════════════════════════════
    //  Carga del fichero de usuarios
    // ════════════════════════════════════════════════════════════════════

    private void cargarUsuarios() {
        try {
            Path path = Paths.get(FICHERO_USUARIOS);
            if (!Files.exists(path)) {
                System.err.println("Fichero no encontrado: " + FICHERO_USUARIOS);
                return;
            }
            for (String linea : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                linea = linea.trim();
                if (linea.isEmpty() || linea.startsWith("#")) continue;
                String[] p = linea.split(":");
                if (p.length != 3) continue;
                datosUsuarios.put(p[0].trim().toLowerCase(),
                        new String[]{p[1].trim(), p[2].trim().toLowerCase()});
            }
            System.out.println("Usuarios cargados: " + datosUsuarios.size());
        } catch (IOException e) {
            System.err.println("Error leyendo usuarios: " + e.getMessage());
        }
    }

    // ════════════════════════════════════════════════════════════════════
    //  SHA-256
    // ════════════════════════════════════════════════════════════════════

    public static String hashSHA256(String texto) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(texto.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 no disponible", e);
        }
    }

    // ════════════════════════════════════════════════════════════════════
    //  Autenticación
    // ════════════════════════════════════════════════════════════════════

    public enum ResultadoAuth {
        OK, NICK_NO_EXISTE, PASSWORD_INCORRECTA, IP_BLOQUEADA, YA_CONECTADO
    }

    public synchronized ResultadoAuth autenticar(String nick, String password, String ip) {
        if (ipEstaBloqueda(ip))           return ResultadoAuth.IP_BLOQUEADA;
        String[] datos = datosUsuarios.get(nick.toLowerCase());
        if (datos == null)                { registrarIntentoFallido(ip); return ResultadoAuth.NICK_NO_EXISTE; }
        if (clientes.containsKey(nick))   return ResultadoAuth.YA_CONECTADO;
        if (!hashSHA256(password).equals(datos[0])) { registrarIntentoFallido(ip); return ResultadoAuth.PASSWORD_INCORRECTA; }
        intentosFallidos.remove(ip);
        return ResultadoAuth.OK;
    }

    private boolean ipEstaBloqueda(String ip) {
        Long hasta = ipBloqueadas.get(ip);
        if (hasta == null) return false;
        if (System.currentTimeMillis() > hasta) { ipBloqueadas.remove(ip); intentosFallidos.remove(ip); return false; }
        return true;
    }

    private void registrarIntentoFallido(String ip) {
        int intentos = intentosFallidos.getOrDefault(ip, 0) + 1;
        intentosFallidos.put(ip, intentos);
        if (intentos >= MAX_INTENTOS) {
            ipBloqueadas.put(ip, System.currentTimeMillis() + BLOQUEO_MS);
            System.out.println("IP bloqueada: " + ip);
        }
    }

    public synchronized int    getIntentosFallidos(String ip) { return intentosFallidos.getOrDefault(ip, 0); }
    public synchronized String getRolFichero(String nick)     { String[] d = datosUsuarios.get(nick.toLowerCase()); return d != null ? d[1] : "ordinario"; }

    // ════════════════════════════════════════════════════════════════════
    //  Gestión de clientes
    // ════════════════════════════════════════════════════════════════════

    public synchronized void addCliente(String nombre, PrintWriter out) {
        clientes.put(nombre, out);
        conexiones++;
        actuales++;
        canales.get("general").add(nombre);
        rolesConectados.put(nombre, getRolFichero(nombre));
    }

    public synchronized void removeCliente(String nombre) {
        clientes.remove(nombre);
        rolesConectados.remove(nombre);
        actuales = Math.max(0, actuales - 1);
        for (Set<String> m : canales.values()) m.remove(nombre);
        // Si tenía delegación activa, limpiarla
        delegacionesActivas.remove(nombre);
    }

    public synchronized boolean nombreEnUso(String nombre) { return clientes.containsKey(nombre); }
    public synchronized String  getRol(String nick)        { return rolesConectados.getOrDefault(nick, "ordinario"); }
    public synchronized boolean esModerador(String nick)   { return "moderador".equals(rolesConectados.get(nick)); }

    /** Devuelve la clave AES de sesión en Base64 para enviar al cliente */
    public synchronized String getClaveAESBase64() { return cifrado.claveEnBase64(); }

    // ════════════════════════════════════════════════════════════════════
    //  Gestión de canales
    // ════════════════════════════════════════════════════════════════════

    public synchronized boolean crearCanal(String nombreCanal, String creador) {
        if (canales.containsKey(nombreCanal)) return false;
        canales.put(nombreCanal, new LinkedHashSet<>());
        historialCanales.put(nombreCanal, new ArrayList<>());
        baneadosPorCanal.put(nombreCanal, new HashSet<>());
        pizarraPorCanal.put(nombreCanal, new ArrayList<>());
        broadcast("NEW_CHANNEL:" + nombreCanal + ":0");
        return true;
    }

    public synchronized void unirseACanal(String nombreCanal, String usuario) {
        Set<String> baneados = baneadosPorCanal.get(nombreCanal);
        if (baneados != null && baneados.contains(usuario)) {
            enviar(usuario, "SYSTEM:Estás baneado del canal '" + nombreCanal + "'.");
            return;
        }
        if (canalesSuspendidos.containsKey(nombreCanal)) {
            enviar(usuario, "SYSTEM:El canal '" + nombreCanal + "' está suspendido.");
            return;
        }
        if (!canales.containsKey(nombreCanal)) {
            canales.put(nombreCanal, new LinkedHashSet<>());
            historialCanales.put(nombreCanal, new ArrayList<>());
            baneadosPorCanal.put(nombreCanal, new HashSet<>());
            pizarraPorCanal.put(nombreCanal, new ArrayList<>());
            broadcast("NEW_CHANNEL:" + nombreCanal + ":0");
        }
        canales.get(nombreCanal).add(usuario);

        // Reenviar historial (últimos 50 mensajes)
        List<String> hist = historialCanales.get(nombreCanal);
        int inicio = Math.max(0, hist.size() - 50);
        for (int i = inicio; i < hist.size(); i++) enviar(usuario, hist.get(i));

        // Enviar pizarra actual del canal
        for (String entrada : pizarraPorCanal.getOrDefault(nombreCanal, List.of()))
            enviar(usuario, "PIZARRA_ENTRY:" + nombreCanal + ":" + entrada);

        int n = canales.get(nombreCanal).size();
        broadcastCanal(nombreCanal, "CHANNEL_JOIN:" + nombreCanal + ":" + usuario + ":" + n);
        broadcast("CHANNEL_STATS:" + nombreCanal + ":" + n);
    }

    public synchronized void salirDeCanal(String nombreCanal, String usuario) {
        Set<String> m = canales.get(nombreCanal);
        if (m == null) return;
        m.remove(usuario);
        int n = m.size();
        broadcastCanal(nombreCanal, "CHANNEL_LEAVE:" + nombreCanal + ":" + usuario + ":" + n);
        broadcast("CHANNEL_STATS:" + nombreCanal + ":" + n);
    }

    public synchronized List<String> getCanales() { return new ArrayList<>(canales.keySet()); }

    public synchronized String getCanalesConStats() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Set<String>> e : canales.entrySet()) {
            if (sb.length() > 0) sb.append(",");
            sb.append(e.getKey()).append(":").append(e.getValue().size());
        }
        return sb.toString();
    }

    public synchronized String  getMiembrosCanal(String c)          { Set<String> m = canales.get(c); return m == null ? "" : String.join(",", m); }
    public synchronized boolean esMiembroDeCanal(String c, String u) { Set<String> m = canales.get(c); return m != null && m.contains(u); }
    public synchronized boolean canalSuspendido(String c)            { return canalesSuspendidos.containsKey(c); }

    // ════════════════════════════════════════════════════════════════════
    //  Moderación: ban y suspensión
    // ════════════════════════════════════════════════════════════════════

    public synchronized boolean banearUsuario(String canal, String mod, String objetivo) {
        if (!esModerador(mod)) return false;
        if (esModerador(objetivo)) { enviar(mod, "SYSTEM:No puedes banear a otro moderador."); return false; }
        baneadosPorCanal.computeIfAbsent(canal, k -> new HashSet<>()).add(objetivo);
        Set<String> miembros = canales.get(canal);
        if (miembros != null && miembros.contains(objetivo)) {
            miembros.remove(objetivo);
            enviar(objetivo, "BANNED:" + canal + ":" + mod);
            int n = miembros.size();
            broadcastCanal(canal, "CHANNEL_LEAVE:" + canal + ":" + objetivo + ":" + n);
            broadcast("CHANNEL_STATS:" + canal + ":" + n);
        }
        broadcastCanal(canal, "SYSTEM:" + mod + " ha baneado a " + objetivo + " de #" + canal);
        return true;
    }

    public synchronized boolean suspenderCanal(String canal, String mod) {
        if (!esModerador(mod)) return false;
        if (canal.equals("general")) { enviar(mod, "SYSTEM:No se puede suspender el canal general."); return false; }
        canalesSuspendidos.put(canal, mod);
        broadcastCanal(canal, "CHANNEL_SUSPENDED:" + canal + ":" + mod);
        broadcast("SYSTEM:El canal #" + canal + " ha sido suspendido por " + mod);
        return true;
    }

    public synchronized boolean reactivarCanal(String canal, String mod) {
        if (!esModerador(mod)) return false;
        canalesSuspendidos.remove(canal);
        broadcastCanal(canal, "CHANNEL_RESUMED:" + canal + ":" + mod);
        broadcast("SYSTEM:El canal #" + canal + " ha sido reactivado por " + mod);
        return true;
    }

    // ════════════════════════════════════════════════════════════════════
    //  [A6] Pizarra común de canal
    // ════════════════════════════════════════════════════════════════════

    /**
     * Añade un archivo a la pizarra de un canal.
     * Cualquier miembro del canal puede subir archivos.
     * Formato de entrada almacenada: "<id>|<nick>|<nombreArchivo>|<base64datos>"
     *
     * @param canal       Canal destino
     * @param nick        Nick del usuario que sube el archivo
     * @param nombreArch  Nombre original del archivo
     * @param base64datos Contenido del archivo cifrado con AES y codificado en Base64
     * @return El ID asignado al archivo, o null si el canal no existe o está suspendido
     */
    public synchronized String subirAPizarra(String canal, String nick,
                                             String nombreArch, String base64datos) {
        if (!canales.containsKey(canal))          return null;
        if (canalesSuspendidos.containsKey(canal)) return null;
        if (!esMiembroDeCanal(canal, nick))        return null;

        String id = "PZ" + (++contadorPizarra);
        String entrada = id + "|" + nick + "|" + nombreArch + "|" + base64datos;
        pizarraPorCanal.computeIfAbsent(canal, k -> new ArrayList<>()).add(entrada);

        // Notificar a todos los miembros del canal
        broadcastCanal(canal, "PIZARRA_ENTRY:" + canal + ":" + entrada);
        return id;
    }

    /**
     * Elimina un archivo de la pizarra.
     * Solo el moderador del canal puede eliminar archivos.
     *
     * @param canal Canal donde está el archivo
     * @param mod   Nick del moderador que solicita el borrado
     * @param id    ID del archivo a eliminar (ej. "PZ3")
     * @return true si se eliminó correctamente
     */
    public synchronized boolean eliminarDePizarra(String canal, String mod, String id) {
        if (!esModerador(mod)) {
            enviar(mod, "SYSTEM:Solo el moderador puede eliminar archivos de la pizarra.");
            return false;
        }
        List<String> pizarra = pizarraPorCanal.get(canal);
        if (pizarra == null) return false;

        boolean eliminado = pizarra.removeIf(e -> e.startsWith(id + "|"));
        if (eliminado) {
            broadcastCanal(canal, "PIZARRA_DELETE:" + canal + ":" + id);
            return true;
        }
        enviar(mod, "SYSTEM:No se encontró el archivo con ID " + id + " en la pizarra.");
        return false;
    }

    // ════════════════════════════════════════════════════════════════════
    //  [A7] Delegación temporal de permisos de moderador
    // ════════════════════════════════════════════════════════════════════

    /**
     * Delega temporalmente los permisos de moderador a un usuario ordinario.
     * Al expirar el tiempo T, el rol se revoca automáticamente mediante
     * un ScheduledExecutorService (hilo daemon).
     *
     * @param mod      Nick del moderador que delega
     * @param objetivo Nick del usuario ordinario que recibe los permisos
     * @param minutos  Duración de la delegación en minutos
     * @return true si la delegación se realizó correctamente
     */
    public synchronized boolean delegarPermisos(String mod, String objetivo, int minutos) {
        if (!esModerador(mod)) {
            enviar(mod, "SYSTEM:Solo un moderador puede delegar permisos.");
            return false;
        }
        if (!clientes.containsKey(objetivo)) {
            enviar(mod, "SYSTEM:El usuario '" + objetivo + "' no está conectado.");
            return false;
        }
        if (esModerador(objetivo)) {
            enviar(mod, "SYSTEM:" + objetivo + " ya es moderador.");
            return false;
        }
        if (delegacionesActivas.containsKey(objetivo)) {
            enviar(mod, "SYSTEM:" + objetivo + " ya tiene una delegación activa.");
            return false;
        }

        // Guardar rol original y elevar temporalmente
        delegacionesActivas.put(objetivo, rolesConectados.getOrDefault(objetivo, "ordinario"));
        rolesConectados.put(objetivo, "moderador");

        // Notificar
        enviar(objetivo, "SYSTEM:El moderador " + mod
                + " te ha concedido permisos de moderador durante " + minutos + " minuto(s).");
        broadcast("ROLE:" + objetivo + ":moderador");
        broadcast("SYSTEM:" + mod + " ha delegado permisos de moderador a "
                + objetivo + " durante " + minutos + " minuto(s).");

        // Programar la revocación automática
        planificador.schedule(() -> revocarDelegacion(objetivo, mod),
                minutos, TimeUnit.MINUTES);

        return true;
    }

    /**
     * Revoca la delegación temporal de un usuario.
     * Se llama automáticamente al expirar el tiempo, o manualmente con /revocar.
     */
    public synchronized void revocarDelegacion(String objetivo, String quien) {
        if (!delegacionesActivas.containsKey(objetivo)) return;
        String rolOriginal = delegacionesActivas.remove(objetivo);
        rolesConectados.put(objetivo, rolOriginal);

        enviar(objetivo, "SYSTEM:Tus permisos de moderador han expirado. Vuelves a ser " + rolOriginal + ".");
        broadcast("ROLE:" + objetivo + ":" + rolOriginal);
        broadcast("SYSTEM:Los permisos de moderador de " + objetivo + " han sido revocados.");
    }

    // ════════════════════════════════════════════════════════════════════
    //  [A8] Mensajes privados cifrados con AES
    // ════════════════════════════════════════════════════════════════════

    /**
     * Envía un mensaje privado cifrado entre dos usuarios.
     * El texto viaja cifrado con AES-256 por el socket.
     * Se registra en indiceMensajes para permitir el borrado (A9).
     *
     * @return true si el destinatario existe y se envió
     */
    public synchronized boolean mensajePrivado(String destino, String remitente, String texto) {
        PrintWriter pwD = clientes.get(destino);
        PrintWriter pwR = clientes.get(remitente);
        if (pwD == null) {
            if (pwR != null) pwR.println("SYSTEM:El usuario '" + destino + "' no está conectado.");
            return false;
        }

        // Cifrar el texto con AES
        String textoCifrado = cifrado.cifrar(texto);

        // Generar ID de mensaje para permitir borrado (A9)
        String msgId = "MSG" + (++contadorMsgId);

        // Registrar en el índice: tipo|interlocutores|nick_emisor|textoCifrado
        indiceMensajes.put(msgId, "dm|" + remitente + "-" + destino + "|" + remitente + "|" + textoCifrado);

        // Protocolo: PRIV:<remitente>:<destino>:<msgId>:<textoCifrado>
        String payload = "PRIV:" + remitente + ":" + destino + ":" + msgId + ":" + textoCifrado;
        pwD.println(payload);
        if (pwR != null && !remitente.equals(destino)) pwR.println(payload);
        return true;
    }

    /**
     * Envía un archivo cifrado por DM.
     * El contenido ya llega cifrado con AES desde el cliente (base64).
     *
     * @param destino      Nick del destinatario
     * @param remitente    Nick del emisor
     * @param nombreArch   Nombre del archivo
     * @param base64cifrado Contenido cifrado en Base64
     * @return ID del mensaje, o null si falla
     */
    public synchronized String archivoPrivado(String destino, String remitente,
                                              String nombreArch, String base64cifrado) {
        PrintWriter pwD = clientes.get(destino);
        PrintWriter pwR = clientes.get(remitente);
        if (pwD == null) {
            if (pwR != null) pwR.println("SYSTEM:El usuario '" + destino + "' no está conectado.");
            return null;
        }

        String msgId = "ARCH" + (++contadorMsgId);
        indiceMensajes.put(msgId, "dm_arch|" + remitente + "-" + destino + "|" + remitente + "|" + nombreArch);

        // PRIV_FILE:<remitente>:<destino>:<msgId>:<nombreArch>:<base64cifrado>
        String payload = "PRIV_FILE:" + remitente + ":" + destino + ":"
                + msgId + ":" + nombreArch + ":" + base64cifrado;
        pwD.println(payload);
        if (pwR != null) pwR.println(payload);
        return msgId;
    }

    // ════════════════════════════════════════════════════════════════════
    //  [A9] Borrar mensaje/archivo propio ya enviado
    // ════════════════════════════════════════════════════════════════════

    /**
     * Borra un mensaje o archivo ya enviado si el solicitante es el emisor.
     * Notifica a los afectados para que lo eliminen de su UI.
     *
     * @param msgId     ID del mensaje a borrar (ej. "MSG5" o "ARCH3")
     * @param solicitante Nick del usuario que pide el borrado
     * @return true si se borró correctamente
     */
    public synchronized boolean borrarMensaje(String msgId, String solicitante) {
        String entrada = indiceMensajes.get(msgId);
        if (entrada == null) {
            enviar(solicitante, "SYSTEM:Mensaje no encontrado o ya fue borrado.");
            return false;
        }

        // Formato: "tipo|contexto|emisor|contenido"
        String[] partes = entrada.split("\\|", 4);
        if (partes.length < 3) return false;

        String tipo    = partes[0]; // "canal", "dm", "dm_arch"
        String contexto = partes[1]; // canal o "remitente-destino"
        String emisor  = partes[2]; // nick del que envió

        if (!emisor.equals(solicitante)) {
            enviar(solicitante, "SYSTEM:Solo puedes borrar tus propios mensajes.");
            return false;
        }

        indiceMensajes.remove(msgId);

        if (tipo.equals("canal")) {
            // Borrar del historial del canal
            List<String> hist = historialCanales.get(contexto);
            if (hist != null) hist.removeIf(m -> m.contains(msgId));
            // Notificar a todos los miembros del canal
            broadcastCanal(contexto, "DELETE_MSG:" + msgId);

        } else {
            // DM: notificar a remitente y destinatario
            String[] partesDM = contexto.split("-", 2);
            if (partesDM.length == 2) {
                enviar(partesDM[0], "DELETE_MSG:" + msgId);
                enviar(partesDM[1], "DELETE_MSG:" + msgId);
            }
        }
        return true;
    }

    // ════════════════════════════════════════════════════════════════════
    //  Mensajería de canal (con registro de msgId para A9)
    // ════════════════════════════════════════════════════════════════════

    /**
     * Envía un mensaje a un canal y lo registra en indiceMensajes.
     * Versión mejorada de broadcastCanal que asigna ID al mensaje.
     *
     * @return ID del mensaje asignado
     */
    public synchronized String mensajeCanal(String canal, String nick, String texto) {
        if (!esMiembroDeCanal(canal, nick)) return null;
        if (canalSuspendido(canal)) {
            enviar(nick, "SYSTEM:El canal '" + canal + "' está suspendido.");
            return null;
        }

        String msgId = "MSG" + (++contadorMsgId);
        indiceMensajes.put(msgId, "canal|" + canal + "|" + nick + "|" + texto);

        // MSG:<canal>:<nick>:<msgId>:<texto>
        String payload = "MSG:" + canal + ":" + nick + ":" + msgId + ":" + texto;

        List<String> hist = historialCanales.get(canal);
        if (hist != null) {
            hist.add(payload);
            if (hist.size() > 200) hist.remove(0);
        }

        Set<String> miembros = canales.get(canal);
        if (miembros != null)
            for (String m : miembros) enviar(m, payload);

        return msgId;
    }

    // ════════════════════════════════════════════════════════════════════
    //  Mensajería básica (broadcast)
    // ════════════════════════════════════════════════════════════════════

    public synchronized void broadcast(String mensaje) {
        for (PrintWriter pw : clientes.values()) pw.println(mensaje);
    }

    public synchronized void broadcastCanal(String canal, String mensaje) {
        Set<String> miembros = canales.get(canal);
        if (miembros == null) return;
        List<String> hist = historialCanales.get(canal);
        if (hist != null) { hist.add(mensaje); if (hist.size() > 200) hist.remove(0); }
        for (String nick : miembros) enviar(nick, mensaje);
    }

    /** Envía un mensaje a un único usuario */
    public synchronized void enviar(String nick, String mensaje) {
        PrintWriter pw = clientes.get(nick);
        if (pw != null) pw.println(mensaje);
    }

    public synchronized boolean mensajePrivadoSimple(String destino, String remitente, String texto) {
        return mensajePrivado(destino, remitente, texto);
    }

    public synchronized String getUsuarios() { return String.join(",", clientes.keySet()); }
}