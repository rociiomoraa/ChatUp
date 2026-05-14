package servidor;

import java.io.*;
import java.net.Socket;

/**
 * ════════════════════════════════════════════════════════════════════
 *  HiloServidorChatUp — Hilo por cliente
 * ════════════════════════════════════════════════════════════════════
 *
 * Protocolo cliente → servidor:
 *   NOMBRE:<nick>
 *   MSG:<canal>:<texto>
 *   @<destino> <texto>           → mensaje privado
 *   JOIN_CHANNEL:<canal>
 *   LEAVE_CHANNEL:<canal>
 *   CREATE_CHANNEL:<canal>
 *   *****                        → logout
 *
 * Protocolo servidor → cliente:
 *   NAME_TAKEN
 *   USERS:<csv>
 *   CHANNELS:<canal:n,canal:n>
 *   CHANNEL_MEMBERS:<canal>:<csv>
 *   JOIN:<nick>
 *   LEAVE:<nick>
 *   NEW_CHANNEL:<canal>:<n>
 *   CHANNEL_STATS:<canal>:<n>
 *   CHANNEL_JOIN:<canal>:<nick>:<n>
 *   CHANNEL_LEAVE:<canal>:<nick>:<n>
 *   MSG:<canal>:<nick>:<texto>
 *   PRIV:<remitente>:<destino>:<texto>
 *   SYSTEM:<texto>
 */
public class HiloServidorChatUp extends Thread {

    private final Socket          socket;
    private final InfoHilos       infoh;
    private final ServidorChatUp  servidor;
    private       BufferedReader  entrada;
    private       PrintWriter     salida;
    private       String          nombreCliente = "";

    public HiloServidorChatUp(Socket socket, InfoHilos infoh, ServidorChatUp servidor) {
        this.socket   = socket;
        this.infoh    = infoh;
        this.servidor = servidor;
        try {
            entrada = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            salida  = new PrintWriter(socket.getOutputStream(), true);
        } catch (IOException e) {
            servidor.log("⚠ Error creando flujos");
        }
    }

    @Override
    public void run() {
        try {
            // ── 1. Identificación ─────────────────────────────────────
            String linea = entrada.readLine();
            if (linea == null || !linea.startsWith("NOMBRE:")) {
                socket.close(); return;
            }
            nombreCliente = linea.substring(7).trim();

            if (infoh.nombreEnUso(nombreCliente)) {
                salida.println("NAME_TAKEN");
                servidor.log("⚠ Nick duplicado: " + nombreCliente);
                nombreCliente = "";
                socket.close(); return;
            }

            // ── 2. Registro ───────────────────────────────────────────
            infoh.addCliente(nombreCliente, salida);
            servidor.log("✔ Conectado: " + nombreCliente);

            // ── 3. Estado inicial → cliente ───────────────────────────
            salida.println("USERS:" + infoh.getUsuarios());
            salida.println("CHANNELS:" + infoh.getCanalesConStats());
            salida.println("CHANNEL_MEMBERS:general:" + infoh.getMiembrosCanal("general"));

            // ── 4. Notificar al resto ─────────────────────────────────
            infoh.broadcast("JOIN:" + nombreCliente);
            // Actualizar stats del canal general tras la entrada
            int nGeneral = infoh.getMiembrosCanal("general")
                    .split(",").length;
            infoh.broadcast("CHANNEL_STATS:general:" + nGeneral);

            servidor.log("👥 En línea: " + infoh.getActuales() + "/" + infoh.getMaximo());

            // ── 5. Bucle de mensajes ──────────────────────────────────
            while ((linea = entrada.readLine()) != null) {

                if (linea.equals("*****")) {
                    servidor.log("👋 Salida: " + nombreCliente); break;
                }

                if      (linea.startsWith("MSG:"))            procesarMensajeCanal(linea);
                else if (linea.startsWith("@"))               procesarPrivado(linea);
                else if (linea.startsWith("JOIN_CHANNEL:"))   procesarJoinCanal(linea);
                else if (linea.startsWith("LEAVE_CHANNEL:"))  procesarLeaveCanal(linea);
                else if (linea.startsWith("CREATE_CHANNEL:")) procesarCrearCanal(linea);
            }

        } catch (IOException ignored) {
        } finally {
            cerrarConexion();
        }
    }

    // MSG:<canal>:<texto>
    private void procesarMensajeCanal(String linea) {
        String contenido = linea.substring(4);
        int sep = contenido.indexOf(':');
        if (sep == -1) return;
        String canal = contenido.substring(0, sep).trim();
        String texto = contenido.substring(sep + 1).trim();

        if (!infoh.esMiembroDeCanal(canal, nombreCliente)) {
            salida.println("SYSTEM:No estás en el canal '" + canal + "'.");
            return;
        }
        infoh.broadcastCanal(canal, "MSG:" + canal + ":" + nombreCliente + ":" + texto);
        servidor.log("💬 [#" + canal + "] " + nombreCliente + ": " + texto);
    }

    // @destino texto
    private void procesarPrivado(String linea) {
        String sinAt = linea.substring(1);
        int sp = sinAt.indexOf(' ');
        if (sp == -1) { salida.println("SYSTEM:Formato: @usuario mensaje"); return; }
        String destino = sinAt.substring(0, sp).trim();
        String texto   = sinAt.substring(sp + 1).trim();
        if (texto.isEmpty()) { salida.println("SYSTEM:Mensaje vacío."); return; }
        boolean ok = infoh.mensajePrivado(destino, nombreCliente, texto);
        if (ok) servidor.log("🔒 Privado: " + nombreCliente + " → " + destino);
    }

    // JOIN_CHANNEL:<canal>
    private void procesarJoinCanal(String linea) {
        String canal = linea.substring(13).trim();
        infoh.unirseACanal(canal, nombreCliente);
        salida.println("CHANNEL_MEMBERS:" + canal + ":" + infoh.getMiembrosCanal(canal));
        servidor.log("📢 " + nombreCliente + " → #" + canal);
    }

    // LEAVE_CHANNEL:<canal>
    private void procesarLeaveCanal(String linea) {
        String canal = linea.substring(14).trim();
        if (canal.equals("general")) {
            salida.println("SYSTEM:No puedes salir del canal #general.");
            return;
        }
        infoh.salirDeCanal(canal, nombreCliente);
        servidor.log("🚪 " + nombreCliente + " ← #" + canal);
    }

    // CREATE_CHANNEL:<canal>
    private void procesarCrearCanal(String linea) {
        String canal = linea.substring(15).trim();
        boolean creado = infoh.crearCanal(canal, nombreCliente);
        if (creado) {
            infoh.unirseACanal(canal, nombreCliente);
            salida.println("CHANNEL_MEMBERS:" + canal + ":" + infoh.getMiembrosCanal(canal));
            servidor.log("✨ Canal #" + canal + " creado por " + nombreCliente);
        } else {
            salida.println("SYSTEM:El canal '" + canal + "' ya existe.");
        }
    }

    private void cerrarConexion() {
        try { socket.close(); } catch (IOException ignored) {}
        if (!nombreCliente.isEmpty()) {
            infoh.removeCliente(nombreCliente);
            infoh.broadcast("LEAVE:" + nombreCliente);
            servidor.log("🔴 Desconectado: " + nombreCliente +
                    " | En línea: " + infoh.getActuales() + "/" + infoh.getMaximo());
        }
    }
}