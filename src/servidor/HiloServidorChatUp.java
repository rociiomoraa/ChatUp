package servidor;

import java.io.*;
import java.net.Socket;
import java.util.Base64;

/**
 * HiloServidorChatUp — Un hilo por cliente conectado.
 *
 * Protocolo cliente -> servidor (novedades UD5):
 *   LOGIN:<nick>:<password>
 *   MSG:<canal>:<texto>
 *   @<destino> <texto>
 *   FILE_DM:<destino>:<nombreArch>:<base64cifrado>
 *   FILE_CANAL:<canal>:<nombreArch>:<base64cifrado>
 *   PIZARRA_DEL:<canal>:<id>
 *   /ban <canal> <usuario>
 *   /suspender <canal>
 *   /reactivar <canal>
 *   /delegar <usuario> <minutos>
 *   /revocar <usuario>
 *   DELETE:<msgId>
 *   JOIN_CHANNEL:<canal>
 *   LEAVE_CHANNEL:<canal>
 *   CREATE_CHANNEL:<canal>
 *   *****  (logout)
 *
 * Protocolo servidor -> cliente (novedades UD5):
 *   SESSION_KEY:<base64clave>
 *   AUTH_OK:<rol>
 *   AUTH_FAIL:<motivo>
 *   AUTH_BLOCKED:<motivo>
 *   MSG:<canal>:<nick>:<msgId>:<texto>
 *   PRIV:<remitente>:<destino>:<msgId>:<textoCifrado>
 *   PRIV_FILE:<remitente>:<destino>:<msgId>:<nombreArch>:<base64cifrado>
 *   PIZARRA_ENTRY:<canal>:<id>|<nick>|<nombre>|<base64>
 *   PIZARRA_DELETE:<canal>:<id>
 *   DELETE_MSG:<msgId>
 *   BANNED:<canal>:<mod>
 *   CHANNEL_SUSPENDED:<canal>:<mod>
 *   CHANNEL_RESUMED:<canal>:<mod>
 *   ROLE:<nick>:<rol>
 */
public class HiloServidorChatUp extends Thread {

    private final Socket          socket;
    private final InfoHilos       infoh;
    private final ServidorChatUp  servidor;
    private       BufferedReader  entrada;
    private       PrintWriter     salida;
    private       String          nombreCliente = "";
    private final String          ipCliente;

    public HiloServidorChatUp(Socket socket, InfoHilos infoh, ServidorChatUp servidor) {
        this.socket    = socket;
        this.infoh     = infoh;
        this.servidor  = servidor;
        this.ipCliente = socket.getInetAddress().getHostAddress();
        try {
            entrada = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            salida  = new PrintWriter(socket.getOutputStream(), true);
        } catch (IOException e) {
            servidor.log("WARN", "Error creando flujos para cliente nuevo");
        }
    }

    @Override
    public void run() {
        try {
            // ── 1. Autenticación ─────────────────────────────────────────
            String linea = entrada.readLine();
            if (linea == null || !linea.startsWith("LOGIN:")) {
                salida.println("AUTH_FAIL:formato_incorrecto");
                socket.close(); return;
            }

            String contenido = linea.substring(6);
            int sep = contenido.indexOf(':');
            if (sep == -1) { salida.println("AUTH_FAIL:formato_incorrecto"); socket.close(); return; }

            nombreCliente = contenido.substring(0, sep).trim();
            String password = contenido.substring(sep + 1).trim();

            String errorNick = validarNick(nombreCliente);
            if (errorNick != null) {
                salida.println("AUTH_FAIL:" + errorNick);
                servidor.log("WARN", "Nick inválido: " + nombreCliente);
                nombreCliente = ""; socket.close(); return;
            }

            InfoHilos.ResultadoAuth resultado = infoh.autenticar(nombreCliente, password, ipCliente);
            switch (resultado) {
                case IP_BLOQUEADA -> {
                    salida.println("AUTH_BLOCKED:IP bloqueada por exceso de intentos. Espere 5 minutos.");
                    servidor.log("WARN", "IP bloqueada: " + ipCliente);
                    nombreCliente = ""; socket.close(); return;
                }
                case NICK_NO_EXISTE -> {
                    salida.println("AUTH_FAIL:Nick no registrado. Intentos: "
                            + infoh.getIntentosFallidos(ipCliente) + "/" + InfoHilos.MAX_INTENTOS);
                    servidor.log("WARN", "Nick no existe: " + nombreCliente);
                    nombreCliente = ""; socket.close(); return;
                }
                case PASSWORD_INCORRECTA -> {
                    salida.println("AUTH_FAIL:Password incorrecta. Intentos: "
                            + infoh.getIntentosFallidos(ipCliente) + "/" + InfoHilos.MAX_INTENTOS);
                    servidor.log("WARN", "Password incorrecta: " + nombreCliente);
                    nombreCliente = ""; socket.close(); return;
                }
                case YA_CONECTADO -> {
                    salida.println("AUTH_FAIL:Ese nick ya tiene sesión activa.");
                    servidor.log("WARN", "Nick duplicado: " + nombreCliente);
                    nombreCliente = ""; socket.close(); return;
                }
                case OK -> { /* continuar */ }
            }

            // ── 2. Registro ──────────────────────────────────────────────
            infoh.addCliente(nombreCliente, salida);
            String rol = infoh.getRol(nombreCliente);
            servidor.log("OK", "Conectado: " + nombreCliente + " | rol: " + rol + " | IP: " + ipCliente);

            // ── 3. Estado inicial: clave AES + datos del servidor ─────────
            // [A8] Enviar la clave AES de sesión ANTES que cualquier otro dato
            salida.println("SESSION_KEY:" + infoh.getClaveAESBase64());
            salida.println("AUTH_OK:" + rol);
            salida.println("USERS:" + infoh.getUsuarios());
            salida.println("CHANNELS:" + infoh.getCanalesConStats());
            salida.println("CHANNEL_MEMBERS:general:" + infoh.getMiembrosCanal("general"));

            // ── 4. Notificar al resto ─────────────────────────────────────
            infoh.broadcast("JOIN:" + nombreCliente);
            infoh.broadcast("ROLE:" + nombreCliente + ":" + rol);
            int nGeneral = infoh.getMiembrosCanal("general").split(",").length;
            infoh.broadcast("CHANNEL_STATS:general:" + nGeneral);
            servidor.log("INFO", "En línea: " + infoh.getActuales() + "/" + infoh.getMaximo());

            // ── 5. Bucle de mensajes ─────────────────────────────────────
            while ((linea = entrada.readLine()) != null) {
                if (linea.equals("*****")) { servidor.log("INFO", "Salida voluntaria: " + nombreCliente); break; }
                linea = sanitizarEntrada(linea);

                if      (linea.startsWith("MSG:"))           procesarMensajeCanal(linea);
                else if (linea.startsWith("@"))              procesarPrivado(linea);
                else if (linea.startsWith("FILE_DM:"))       procesarArchivoDM(linea);
                else if (linea.startsWith("FILE_CANAL:"))    procesarArchivoCanal(linea);
                else if (linea.startsWith("PIZARRA_DEL:"))   procesarBorrarPizarra(linea);
                else if (linea.startsWith("DELETE:"))        procesarBorrarMensaje(linea);
                else if (linea.startsWith("JOIN_CHANNEL:"))  procesarJoinCanal(linea);
                else if (linea.startsWith("LEAVE_CHANNEL:")) procesarLeaveCanal(linea);
                else if (linea.startsWith("CREATE_CHANNEL:"))procesarCrearCanal(linea);
                else if (linea.startsWith("/ban "))          procesarBan(linea);
                else if (linea.startsWith("/suspender "))    procesarSuspender(linea);
                else if (linea.startsWith("/reactivar "))    procesarReactivar(linea);
                else if (linea.startsWith("/delegar "))      procesarDelegar(linea);
                else if (linea.startsWith("/revocar "))      procesarRevocar(linea);
            }
        } catch (IOException ignored) {
        } finally {
            cerrarConexion();
        }
    }

    // ════════════════════════════════════════════════════════════════════
    //  Procesado de mensajes
    // ════════════════════════════════════════════════════════════════════

    // MSG:<canal>:<texto>
    private void procesarMensajeCanal(String linea) {
        String contenido = linea.substring(4);
        int sep = contenido.indexOf(':');
        if (sep == -1) return;
        String canal = contenido.substring(0, sep).trim();
        String texto = contenido.substring(sep + 1).trim();
        String msgId = infoh.mensajeCanal(canal, nombreCliente, texto);
        if (msgId != null) servidor.log("INFO", "[#" + canal + "] " + nombreCliente + ": " + texto);
    }

    // @destino texto
    private void procesarPrivado(String linea) {
        String sinAt = linea.substring(1);
        int sp = sinAt.indexOf(' ');
        if (sp == -1) { salida.println("SYSTEM:Formato: @usuario mensaje"); return; }
        String destino = sinAt.substring(0, sp).trim();
        String texto   = sinAt.substring(sp + 1).trim();
        if (texto.isEmpty()) { salida.println("SYSTEM:El mensaje no puede estar vacío."); return; }
        // [A8] El cifrado se hace en InfoHilos.mensajePrivado
        boolean ok = infoh.mensajePrivado(destino, nombreCliente, texto);
        if (ok) servidor.log("INFO", "Privado cifrado: " + nombreCliente + " -> " + destino);
    }

    // [A8] FILE_DM:<destino>:<nombreArch>:<base64cifrado>
    private void procesarArchivoDM(String linea) {
        // El cliente envía el archivo ya cifrado con AES
        String[] p = linea.substring(8).split(":", 3);
        if (p.length < 3) { salida.println("SYSTEM:Formato: FILE_DM:<destino>:<nombre>:<base64>"); return; }
        String destino  = p[0].trim();
        String nombre   = p[1].trim();
        String base64   = p[2].trim();
        String id = infoh.archivoPrivado(destino, nombreCliente, nombre, base64);
        if (id != null) servidor.log("INFO", "Archivo DM cifrado: " + nombreCliente + " -> " + destino + " [" + nombre + "]");
    }

    // [A6] FILE_CANAL:<canal>:<nombreArch>:<base64cifrado>
    private void procesarArchivoCanal(String linea) {
        String[] p = linea.substring(11).split(":", 3);
        if (p.length < 3) { salida.println("SYSTEM:Formato: FILE_CANAL:<canal>:<nombre>:<base64>"); return; }
        String canal  = p[0].trim();
        String nombre = p[1].trim();
        String base64 = p[2].trim();
        String id = infoh.subirAPizarra(canal, nombreCliente, nombre, base64);
        if (id != null) servidor.log("INFO", "[#" + canal + "] Pizarra: " + nombreCliente + " subió " + nombre + " [" + id + "]");
        else salida.println("SYSTEM:No se pudo subir el archivo a la pizarra.");
    }

    // [A6] PIZARRA_DEL:<canal>:<id>  — solo moderador
    private void procesarBorrarPizarra(String linea) {
        String[] p = linea.substring(12).split(":", 2);
        if (p.length < 2) return;
        String canal = p[0].trim();
        String id    = p[1].trim();
        boolean ok = infoh.eliminarDePizarra(canal, nombreCliente, id);
        if (ok) servidor.log("WARN", nombreCliente + " eliminó archivo " + id + " de pizarra #" + canal);
    }

    // [A9] DELETE:<msgId>
    private void procesarBorrarMensaje(String linea) {
        String msgId = linea.substring(7).trim();
        boolean ok = infoh.borrarMensaje(msgId, nombreCliente);
        if (ok) servidor.log("INFO", nombreCliente + " borró mensaje " + msgId);
    }

    // JOIN_CHANNEL:<canal>
    private void procesarJoinCanal(String linea) {
        String canal = linea.substring(13).trim();
        infoh.unirseACanal(canal, nombreCliente);
        salida.println("CHANNEL_MEMBERS:" + canal + ":" + infoh.getMiembrosCanal(canal));
        servidor.log("INFO", nombreCliente + " -> #" + canal);
    }

    // LEAVE_CHANNEL:<canal>
    private void procesarLeaveCanal(String linea) {
        String canal = linea.substring(14).trim();
        if (canal.equals("general")) { salida.println("SYSTEM:No puedes salir del canal general."); return; }
        infoh.salirDeCanal(canal, nombreCliente);
        servidor.log("INFO", nombreCliente + " <- #" + canal);
    }

    // CREATE_CHANNEL:<canal>
    private void procesarCrearCanal(String linea) {
        String canal = linea.substring(15).trim();
        boolean creado = infoh.crearCanal(canal, nombreCliente);
        if (creado) {
            infoh.unirseACanal(canal, nombreCliente);
            salida.println("CHANNEL_MEMBERS:" + canal + ":" + infoh.getMiembrosCanal(canal));
            servidor.log("INFO", "Canal #" + canal + " creado por " + nombreCliente);
        } else {
            salida.println("SYSTEM:El canal '" + canal + "' ya existe.");
        }
    }

    // /ban <canal> <usuario>
    private void procesarBan(String linea) {
        String[] p = linea.substring(5).trim().split(" ", 2);
        if (p.length < 2) { salida.println("SYSTEM:Formato: /ban <canal> <usuario>"); return; }
        boolean ok = infoh.banearUsuario(p[0].trim(), nombreCliente, p[1].trim());
        if (ok) servidor.log("WARN", nombreCliente + " baneó a " + p[1].trim() + " de #" + p[0].trim());
        else    salida.println("SYSTEM:No tienes permiso o el usuario no existe.");
    }

    // /suspender <canal>
    private void procesarSuspender(String linea) {
        String canal = linea.substring(11).trim();
        boolean ok = infoh.suspenderCanal(canal, nombreCliente);
        if (ok) servidor.log("WARN", nombreCliente + " suspendió #" + canal);
        else    salida.println("SYSTEM:No tienes permiso o el canal no existe.");
    }

    // /reactivar <canal>
    private void procesarReactivar(String linea) {
        String canal = linea.substring(11).trim();
        boolean ok = infoh.reactivarCanal(canal, nombreCliente);
        if (ok) servidor.log("OK", nombreCliente + " reactivó #" + canal);
        else    salida.println("SYSTEM:No tienes permiso o el canal no existe.");
    }

    // [A7] /delegar <usuario> <minutos>
    private void procesarDelegar(String linea) {
        String[] p = linea.substring(9).trim().split(" ", 2);
        if (p.length < 2) { salida.println("SYSTEM:Formato: /delegar <usuario> <minutos>"); return; }
        String objetivo = p[0].trim();
        int minutos;
        try { minutos = Integer.parseInt(p[1].trim()); }
        catch (NumberFormatException e) { salida.println("SYSTEM:Los minutos deben ser un número."); return; }
        if (minutos < 1 || minutos > 1440) { salida.println("SYSTEM:Minutos debe estar entre 1 y 1440."); return; }
        boolean ok = infoh.delegarPermisos(nombreCliente, objetivo, minutos);
        if (ok) servidor.log("INFO", nombreCliente + " delegó permisos a " + objetivo + " por " + minutos + " min");
    }

    // [A7] /revocar <usuario>
    private void procesarRevocar(String linea) {
        String objetivo = linea.substring(8).trim();
        if (!infoh.esModerador(nombreCliente)) { salida.println("SYSTEM:No tienes permisos de moderador."); return; }
        infoh.revocarDelegacion(objetivo, nombreCliente);
        servidor.log("INFO", nombreCliente + " revocó permisos de " + objetivo);
    }

    // ════════════════════════════════════════════════════════════════════
    //  Validación y sanitización
    // ════════════════════════════════════════════════════════════════════

    private String validarNick(String nick) {
        if (nick == null || nick.isBlank())          return "El nick no puede estar vacío";
        if (nick.length() < 3 || nick.length() > 20) return "El nick debe tener entre 3 y 20 caracteres";
        if (!Character.isLetter(nick.charAt(0)))     return "El nick debe comenzar con una letra";
        if (!nick.matches("[a-zA-Z0-9_\\-]+"))        return "El nick solo puede contener letras, números, - y _";
        if (contieneURL(nick))                        return "El nick no puede contener una URL";
        return null;
    }

    private String sanitizarEntrada(String linea) {
        if (linea == null) return "";
        linea = linea.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]", "");
        linea = linea.replaceAll("(?i)(https?|ftp|mailto)://", "[$1]://[bloqueado]");
        if (linea.length() > 2000) linea = linea.substring(0, 2000) + "...[truncado]";
        return linea;
    }

    private boolean contieneURL(String texto) {
        return texto.toLowerCase().matches(".*((https?|ftp)://|www\\.).*");
    }

    // ════════════════════════════════════════════════════════════════════
    //  Cierre
    // ════════════════════════════════════════════════════════════════════

    private void cerrarConexion() {
        try { socket.close(); } catch (IOException ignored) {}
        if (!nombreCliente.isEmpty()) {
            infoh.removeCliente(nombreCliente);
            infoh.broadcast("LEAVE:" + nombreCliente);
            servidor.log("INFO", "Desconectado: " + nombreCliente
                    + " | En línea: " + infoh.getActuales() + "/" + infoh.getMaximo());
        }
    }
}