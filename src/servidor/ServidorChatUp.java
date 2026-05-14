package servidor;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.effect.DropShadow;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;

import java.io.InputStream;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

/**
 * ════════════════════════════════════════════════════════════════════
 *  ServidorChatUp — Panel de control del servidor ChatUp
 * ════════════════════════════════════════════════════════════════════
 *
 * Layout: sidebar oscuro (izquierda) + panel principal con cards y log (derecha)
 *
 * Muestra en tiempo real:
 *  - Estado del servidor (ON/OFF) con indicador de color
 *  - Clientes conectados / máximo
 *  - Tabla de canales activos con número de miembros en el sidebar
 *  - Log de actividad con timestamps
 */
public class ServidorChatUp extends Application {

    private static final int    PUERTO       = 5000;
    private static final int    MAX_CLIENTES = 4;
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    // ── Colores de la marca ───────────────────────────────────────────────
    private static final String C_MORADO  = "#8e44ad";
    private static final String C_NARANJA = "#f39c12";
    private static final String C_VERDE   = "#27ae60";
    private static final String C_ROJO    = "#e74c3c";
    private static final String C_BG      = "#f4f1f8";
    private static final String C_SIDEBAR = "#1a0a2e";

    private InfoHilos infoh;
    private boolean   enMarcha = false;

    // ── Componentes UI ────────────────────────────────────────────────────
    private TextArea areaLog;
    private Button   btnIniciar;
    private Label    lblEstado;
    private Circle   circuloEstado;

    // ── Referencias a los valores dinámicos de las cards ─────────────────
    // Se instancian aquí para poder actualizarlas desde log() y otros métodos
    private final Label lblValorConectados  = new Label("0");
    private final Label lblValorCanales     = new Label("1");

    // ── Sidebar: tabla de canales ─────────────────────────────────────────
    private VBox tablaCanales;

    // Mapa: nombre de canal → fila HBox en el sidebar (para actualizar el badge)
    private final Map<String, HBox> filasCanales = new HashMap<>();

    @Override
    public void start(Stage stage) {

        /* ── Layout: sidebar (izquierda) + panel principal (derecha) ─── */
        HBox root = new HBox(construirSidebar(), construirPanelPrincipal());
        HBox.setHgrow(root.getChildren().get(1), Priority.ALWAYS);
        root.setStyle("-fx-background-color: " + C_BG + ";");

        Scene scene = new Scene(root, 820, 580);
        stage.setScene(scene);
        stage.setTitle("ChatUp · Servidor");
        stage.setMinWidth(700);
        stage.setMinHeight(500);

        InputStream iconIs = getClass().getResourceAsStream("logo_chatUp.png");
        if (iconIs != null) stage.getIcons().add(new Image(iconIs));

        stage.centerOnScreen();
        stage.show();

        log("INFO", "Servidor listo. Pulsa 'Iniciar' para comenzar.");
    }

    /* ══════════════════════════════════════════════════════════════════════
       SIDEBAR OSCURO
    ══════════════════════════════════════════════════════════════════════ */

    private VBox construirSidebar() {
        VBox sb = new VBox(0);
        sb.setPrefWidth(220);
        sb.setMinWidth(220);
        sb.setMaxWidth(220);
        sb.setStyle("-fx-background-color: " + C_SIDEBAR + ";");

        /* ── Logo + título ────────────────────────────────────────────── */
        ImageView logo = new ImageView();
        InputStream is = getClass().getResourceAsStream("logo_chatUp.png");
        if (is != null) logo.setImage(new Image(is));
        logo.setFitHeight(32);
        logo.setPreserveRatio(true);

        Label lblApp = new Label("ChatUp");
        lblApp.setFont(Font.font("Segoe UI", FontWeight.BOLD, 17));
        lblApp.setStyle("-fx-text-fill: white;");

        Label lblSub = new Label("Servidor");
        lblSub.setFont(Font.font("Segoe UI", 11));
        lblSub.setStyle("-fx-text-fill: rgba(255,255,255,0.4);");

        VBox titulos = new VBox(1, lblApp, lblSub);

        HBox logoRow = new HBox(12, logo, titulos);
        logoRow.setAlignment(Pos.CENTER_LEFT);
        logoRow.setPadding(new Insets(20, 16, 16, 16));
        logoRow.setStyle("""
                -fx-border-color: rgba(255,255,255,0.07);
                -fx-border-width: 0 0 1 0;
                """);

        /* ── Indicador de estado ──────────────────────────────────────── */
        circuloEstado = new Circle(6, Color.web(C_ROJO));

        lblEstado = new Label("Parado");
        lblEstado.setFont(Font.font("Segoe UI", FontWeight.BOLD, 12));
        lblEstado.setStyle("-fx-text-fill: " + C_ROJO + ";");

        HBox estadoRow = new HBox(8, circuloEstado, lblEstado);
        estadoRow.setAlignment(Pos.CENTER_LEFT);
        estadoRow.setPadding(new Insets(14, 16, 6, 16));

        /* ── Contador grande de clientes ──────────────────────────────── */
        // Reutilizamos lblValorConectados (declarado como campo de clase)
        lblValorConectados.setFont(Font.font("Segoe UI", FontWeight.BOLD, 32));
        lblValorConectados.setStyle("-fx-text-fill: white;");

        Label lblMax = new Label("/ " + MAX_CLIENTES + " clientes");
        lblMax.setFont(Font.font("Segoe UI", 12));
        lblMax.setStyle("-fx-text-fill: rgba(255,255,255,0.35);");

        HBox contadorRow = new HBox(4, lblValorConectados, lblMax);
        contadorRow.setAlignment(Pos.BASELINE_LEFT);
        contadorRow.setPadding(new Insets(8, 16, 4, 16));

        Label lblConLbl = new Label("clientes activos");
        lblConLbl.setFont(Font.font("Segoe UI", 10));
        lblConLbl.setStyle("-fx-text-fill: rgba(255,255,255,0.3); -fx-padding: 0 0 12 16;");

        Rectangle sepStats = new Rectangle();
        sepStats.setHeight(1);
        sepStats.setWidth(220);
        sepStats.setFill(Color.web("rgba(255,255,255,0.06)"));

        /* ── Sección de canales ───────────────────────────────────────── */
        Label lblCanalesTitulo = new Label("CANALES");
        lblCanalesTitulo.setFont(Font.font("Segoe UI", FontWeight.BOLD, 10));
        lblCanalesTitulo.setStyle("-fx-text-fill: rgba(255,255,255,0.3);");
        HBox titCanales = new HBox(lblCanalesTitulo);
        titCanales.setPadding(new Insets(14, 16, 6, 16));

        tablaCanales = new VBox(2);
        tablaCanales.setPadding(new Insets(0, 10, 10, 10));

        ScrollPane scrollCanales = new ScrollPane(tablaCanales);
        scrollCanales.setFitToWidth(true);
        scrollCanales.setStyle("""
                -fx-background-color: transparent;
                -fx-background: transparent;
                -fx-padding: 0;
                """);
        VBox.setVgrow(scrollCanales, Priority.ALWAYS);

        /* ── Puerto en el footer ──────────────────────────────────────── */
        Label lblPuerto = new Label("Puerto " + PUERTO + "  ·  Max " + MAX_CLIENTES);
        lblPuerto.setFont(Font.font("Segoe UI", 10));
        lblPuerto.setStyle("-fx-text-fill: rgba(255,255,255,0.2); -fx-padding: 10 16;");

        sb.getChildren().addAll(
                logoRow,
                estadoRow,
                contadorRow,
                lblConLbl,
                sepStats,
                titCanales,
                scrollCanales,
                lblPuerto
        );
        return sb;
    }

    /* ══════════════════════════════════════════════════════════════════════
       PANEL PRINCIPAL (derecha)
    ══════════════════════════════════════════════════════════════════════ */

    private VBox construirPanelPrincipal() {
        VBox panel = new VBox(0);
        panel.setStyle("-fx-background-color: " + C_BG + ";");

        /* ── Topbar ───────────────────────────────────────────────────── */
        Label lblTopbar = new Label("Panel de control");
        lblTopbar.setFont(Font.font("Segoe UI", FontWeight.BOLD, 15));
        lblTopbar.setStyle("-fx-text-fill: #2f3640;");

        btnIniciar = new Button("▶  Iniciar servidor");
        btnIniciar.setPrefHeight(36);
        btnIniciar.setFont(Font.font("Segoe UI", FontWeight.BOLD, 13));
        btnIniciar.setStyle("""
                -fx-background-color: #8e44ad;
                -fx-text-fill: white;
                -fx-background-radius: 10;
                -fx-cursor: hand;
                -fx-padding: 0 20;
                """);
        btnIniciar.setOnAction(e -> iniciarServidor());

        Region spacerTop = new Region();
        HBox.setHgrow(spacerTop, Priority.ALWAYS);

        HBox topbar = new HBox(14, lblTopbar, spacerTop, btnIniciar);
        topbar.setAlignment(Pos.CENTER_LEFT);
        topbar.setPadding(new Insets(16, 22, 16, 22));
        topbar.setStyle("""
                -fx-background-color: white;
                -fx-border-color: #ebe8f0;
                -fx-border-width: 0 0 1 0;
                """);

        /* ── Cards de estadísticas ────────────────────────────────────── */
        // Creamos las cards pasando directamente las referencias de Label
        StackPane cardPuerto     = crearCard("PUERTO",        "" + PUERTO,       "TCP",              C_MORADO,  null);
        StackPane cardMax        = crearCard("MÁX. CLIENTES", "" + MAX_CLIENTES, "simultáneos",      C_NARANJA, null);
        StackPane cardConectados = crearCard("EN LÍNEA",      "0",               "conectados ahora", C_VERDE,   lblValorConectados);
        StackPane cardCanales    = crearCard("CANALES",       "1",               "activos",          "#3498db", lblValorCanales);

        HBox cardsRow = new HBox(14, cardPuerto, cardMax, cardConectados, cardCanales);
        cardsRow.setPadding(new Insets(20, 22, 10, 22));
        HBox.setHgrow(cardPuerto,     Priority.ALWAYS);
        HBox.setHgrow(cardMax,        Priority.ALWAYS);
        HBox.setHgrow(cardConectados, Priority.ALWAYS);
        HBox.setHgrow(cardCanales,    Priority.ALWAYS);

        /* ── Cabecera del log ─────────────────────────────────────────── */
        Label lblLog = new Label("Registro de actividad");
        lblLog.setFont(Font.font("Segoe UI", FontWeight.BOLD, 13));
        lblLog.setStyle("-fx-text-fill: #2f3640;");

        Button btnLimpiar = new Button("Limpiar");
        btnLimpiar.setFont(Font.font("Segoe UI", 11));
        btnLimpiar.setStyle("""
                -fx-background-color: #ebe8f0;
                -fx-text-fill: #636e72;
                -fx-background-radius: 8;
                -fx-cursor: hand;
                -fx-padding: 4 12;
                """);
        btnLimpiar.setOnAction(e -> areaLog.clear());

        Button btnExportar = new Button("Exportar log");
        btnExportar.setFont(Font.font("Segoe UI", 11));
        btnExportar.setStyle("""
        -fx-background-color: #2c3e50;
        -fx-text-fill: white;
        -fx-background-radius: 8;
        -fx-cursor: hand;
        -fx-padding: 4 12;
        """);
        btnExportar.setOnAction(e -> exportarLog());

        Region spacerLog = new Region();
        HBox.setHgrow(spacerLog, Priority.ALWAYS);

        HBox filaLog = new HBox(8, lblLog, spacerLog, btnExportar, btnLimpiar);
        filaLog.setAlignment(Pos.CENTER_LEFT);
        filaLog.setPadding(new Insets(14, 22, 8, 22));

        /* ── Área de log ──────────────────────────────────────────────── */
        areaLog = new TextArea();
        areaLog.setEditable(false);
        areaLog.setWrapText(true);
        areaLog.setFont(Font.font("Consolas", 12));
        areaLog.setStyle("""
                -fx-background-color: #1a0a2e;
                -fx-text-fill: #c8b8e8;
                -fx-background-radius: 14;
                -fx-border-color: transparent;
                -fx-focus-color: transparent;
                -fx-faint-focus-color: transparent;
                """);

        VBox logContainer = new VBox(areaLog);
        logContainer.setPadding(new Insets(0, 22, 20, 22));
        VBox.setVgrow(areaLog, Priority.ALWAYS);
        VBox.setVgrow(logContainer, Priority.ALWAYS);

        panel.getChildren().addAll(topbar, cardsRow, filaLog, logContainer);
        VBox.setVgrow(logContainer, Priority.ALWAYS);
        return panel;
    }

    /**
     * Crea una tarjeta de estadística con barra de acento de color arriba.
     *
     * @param titulo    Etiqueta pequeña superior (ej. "PUERTO")
     * @param valor     Valor inicial grande (ej. "5000")
     * @param sub       Subtítulo descriptivo (ej. "TCP")
     * @param color     Color del acento en hex
     * @param refLabel  Si no es null, se usa ESTE label (declarado en clase)
     *                  en lugar de crear uno nuevo, para poder actualizarlo después.
     */
    private StackPane crearCard(String titulo, String valor, String sub,
                                String color, Label refLabel) {
        // Etiqueta superior pequeña
        Label lblT = new Label(titulo);
        lblT.setFont(Font.font("Segoe UI", FontWeight.BOLD, 10));
        lblT.setStyle("-fx-text-fill: " + color + ";");

        // Valor grande: si se pasa una referencia existente, la configuramos;
        // si no, creamos una nueva
        Label lblV;
        if (refLabel != null) {
            lblV = refLabel;
            lblV.setText(valor);
        } else {
            lblV = new Label(valor);
        }
        lblV.setFont(Font.font("Segoe UI", FontWeight.BOLD, 28));
        lblV.setStyle("-fx-text-fill: #2f3640;");

        // Subtítulo
        Label lblS = new Label(sub);
        lblS.setFont(Font.font("Segoe UI", 11));
        lblS.setStyle("-fx-text-fill: #b2bec3;");

        // Barra de acento superior
        Rectangle acento = new Rectangle(3, 3, Color.web(color));
        acento.setArcWidth(3);
        acento.setArcHeight(3);
        acento.setHeight(3);
        // La anchura se ajustará al contenido de la card
        acento.widthProperty().bind(lblV.widthProperty().add(60));

        VBox contenido = new VBox(4, lblT, lblV, lblS);
        contenido.setPadding(new Insets(14, 20, 16, 20));

        VBox card = new VBox(0, acento, contenido);
        card.setStyle("""
                -fx-background-color: white;
                -fx-background-radius: 14;
                """);
        card.setEffect(new DropShadow(8, Color.rgb(0, 0, 0, 0.06)));

        StackPane wrapper = new StackPane(card);
        HBox.setHgrow(wrapper, Priority.ALWAYS);
        return wrapper;
    }

    /* ══════════════════════════════════════════════════════════════════════
       TABLA DE CANALES EN EL SIDEBAR (tiempo real)
    ══════════════════════════════════════════════════════════════════════ */

    /**
     * Añade o actualiza la fila de un canal en el sidebar del servidor.
     * Muestra: # nombre  [badge con nº de miembros]
     *
     * @param canal    Nombre del canal
     * @param miembros Número actual de miembros en ese canal
     */
    public void actualizarFilaCanal(String canal, int miembros) {
        Platform.runLater(() -> {
            HBox fila = filasCanales.get(canal);

            if (fila == null) {
                // ── Crear fila nueva ──────────────────────────────────
                Label iconoLbl = new Label("#");
                iconoLbl.setFont(Font.font("Segoe UI", FontWeight.BOLD, 12));
                iconoLbl.setStyle("-fx-text-fill: rgba(255,255,255,0.4);");
                iconoLbl.setMinWidth(16);

                Label nombreLbl = new Label(canal);
                nombreLbl.setFont(Font.font("Segoe UI", 12));
                nombreLbl.setStyle("-fx-text-fill: rgba(255,255,255,0.7);");
                HBox.setHgrow(nombreLbl, Priority.ALWAYS);

                Label cntLbl = new Label(String.valueOf(miembros));
                cntLbl.setId("cnt-" + canal);   // ID único para actualizar después
                cntLbl.setFont(Font.font("Segoe UI", FontWeight.BOLD, 10));
                cntLbl.setStyle("""
                        -fx-background-color: rgba(142,68,173,0.5);
                        -fx-text-fill: white;
                        -fx-background-radius: 10;
                        -fx-padding: 1 7;
                        """);

                fila = new HBox(8, iconoLbl, nombreLbl, cntLbl);
                fila.setAlignment(Pos.CENTER_LEFT);
                fila.setPadding(new Insets(7, 10, 7, 10));
                fila.setStyle("-fx-background-color: transparent; -fx-background-radius: 8;");

                filasCanales.put(canal, fila);
                tablaCanales.getChildren().add(fila);

            } else {
                // ── Actualizar el badge de miembros de la fila existente ──
                fila.getChildren().stream()
                        .filter(n -> ("cnt-" + canal).equals(n.getId()))
                        .findFirst()
                        .ifPresent(n -> ((Label) n).setText(String.valueOf(miembros)));
            }

            // Actualizar la card "Canales" del panel principal
            lblValorCanales.setText(String.valueOf(filasCanales.size()));
        });
    }

    /* ══════════════════════════════════════════════════════════════════════
       LÓGICA DEL SERVIDOR
    ══════════════════════════════════════════════════════════════════════ */

    private void iniciarServidor() {
        if (enMarcha) return;
        enMarcha = true;

        // Actualizar botón
        btnIniciar.setDisable(true);
        btnIniciar.setText("✔  Activo");
        btnIniciar.setStyle("""
                -fx-background-color: #27ae60;
                -fx-text-fill: white;
                -fx-background-radius: 10;
                -fx-padding: 0 20;
                """);

        // Actualizar indicador
        Platform.runLater(() -> {
            circuloEstado.setFill(Color.web(C_VERDE));
            lblEstado.setText("Activo");
            lblEstado.setStyle("-fx-text-fill: " + C_VERDE + "; -fx-font-weight: bold;");
        });

        log("INFO", "Iniciando en puerto " + PUERTO + "...");

        // Hilo de red separado para no bloquear JavaFX
        new Thread(() -> {
            try (ServerSocket serverSocket = new ServerSocket(PUERTO)) {
                infoh = new InfoHilos(MAX_CLIENTES);
                log("OK", "Escuchando en 0.0.0.0:" + PUERTO + " | Canal: #general");

                // Crear la fila del canal general en el sidebar
                actualizarFilaCanal("general", 0);

                while (true) {
                    Socket clienteSocket = serverSocket.accept();

                    if (infoh.chatLleno()) {
                        log("WARN", "Conexión rechazada (chat lleno: " +
                                infoh.getActuales() + "/" + MAX_CLIENTES + ")");
                        try {
                            new PrintWriter(clienteSocket.getOutputStream(), true)
                                    .println("SYSTEM:El chat está lleno. Inténtalo más tarde.");
                            clienteSocket.close();
                        } catch (Exception ignored) {}
                        continue;
                    }

                    log("INFO", "Nueva conexión desde " +
                            clienteSocket.getInetAddress().getHostAddress());

                    infoh.anadirATabla(clienteSocket, infoh.getConexiones());
                    HiloServidorChatUp hilo =
                            new HiloServidorChatUp(clienteSocket, infoh, this);
                    hilo.setDaemon(true);
                    hilo.start();

                    // Actualizar contador de conectados en la UI
                    Platform.runLater(() -> {
                        if (infoh != null) {
                            lblValorConectados.setText(String.valueOf(infoh.getActuales()));
                        }
                    });
                }
            } catch (Exception e) {
                log("ERROR", "Error en el servidor: " + e.getMessage());
            }
        }, "hilo-servidor-principal").start();
    }

    /* ══════════════════════════════════════════════════════════════════════
       LOG
    ══════════════════════════════════════════════════════════════════════ */

    /**
     * Añade una línea al registro con timestamp y emoji según el tipo.
     * Seguro para llamar desde cualquier hilo (usa Platform.runLater).
     *
     * @param tipo  "INFO" | "OK" | "WARN" | "ERROR"
     * @param texto Mensaje a registrar
     */
    public void log(String tipo, String texto) {
        String hora = LocalTime.now().format(FMT);
        String prefijo = switch (tipo) {
            case "OK"    -> "✅";
            case "WARN"  -> "⚠️ ";
            case "ERROR" -> "❌";
            default      -> "ℹ️ ";
        };
        Platform.runLater(() -> {
            areaLog.appendText("[" + hora + "] " + prefijo + " " + texto + "\n");
            // Actualizar contador cada vez que llega un log (puede haber cambiado)
            if (infoh != null) {
                lblValorConectados.setText(String.valueOf(infoh.getActuales()));
                lblValorCanales.setText(String.valueOf(infoh.getCanales().size()));
            }
        });

    }

    /**
     * [Extra] Exporta el contenido del log a un fichero .txt con timestamp.
     * Se activa al pulsar el botón "Exportar log".
     */
    private void exportarLog() {
        String timestamp = java.time.LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        String nombreFichero = "log_servidor_" + timestamp + ".txt";
        try (java.io.PrintWriter pw = new java.io.PrintWriter(
                new java.io.FileWriter(nombreFichero))) {
            pw.println("=== ChatUp — Log del servidor ===");
            pw.println("Exportado: " + java.time.LocalDateTime.now());
            pw.println("Puerto: " + PUERTO + " | Máx. clientes: " + MAX_CLIENTES);
            pw.println("=================================");
            pw.println(areaLog.getText());
            log("OK", "Log exportado a: " + nombreFichero);
        } catch (java.io.IOException e) {
            log("ERROR", "Error exportando log: " + e.getMessage());
        }
    }

    /**
     * Sobrecarga de compatibilidad para llamadas con un solo argumento.
     * Trata el mensaje como tipo "INFO".
     */
    public void log(String texto) {
        log("INFO", texto);
    }

    public static void main(String[] args) {
        launch(args);
    }
}