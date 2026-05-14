package cliente;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.control.ScrollBar;

import java.io.*;
import java.io.InputStream;
import java.net.Socket;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * ════════════════════════════════════════════════════════════════════
 *  ClienteChatUp — Cliente estilo Discord / PulseChat
 * ════════════════════════════════════════════════════════════════════
 *
 * Correcciones respecto a la versión anterior:
 *  ✔ Sin doble "#" en los ítems del sidebar
 *  ✔ Al crear un canal te unes automáticamente y cambias a él
 *  ✔ Botón de salir del canal en cada ítem del sidebar (excepto #general)
 *  ✔ El remitente NO genera badge de no leídos en sus propios DMs
 */
public class ClienteChatUp extends Application {

    // ── Configuración ─────────────────────────────────────────────────────
    private static final String HOST = "127.0.0.1";
    private static final int    PORT = 5000;
    private static final DateTimeFormatter FMT_HORA =
            DateTimeFormatter.ofPattern("HH:mm");

    // ── Colores ───────────────────────────────────────────────────────────
    private static final String C_MORADO  = "#8e44ad";
    private static final String C_NARANJA = "#f39c12";
    private static final String C_SIDEBAR = "#1a0a2e";
    private static final String C_BG      = "#f4f1f8";
    private static final String C_TEXTO   = "#2f3640";
    private static final String C_MUTED   = "#8e9db8";

    // ── Sesión ────────────────────────────────────────────────────────────
    private static int contadorAnonimos = 1;
    private Stage  stagePrincipal;
    private String nombre;

    // ── Red ───────────────────────────────────────────────────────────────
    private Socket         socket;
    private BufferedReader entrada;
    private PrintWriter    salida;

    // ── Navegación ────────────────────────────────────────────────────────
    // Vista activa: "#canal" o "@nick"
    private String vistaActiva = "#general";

    // ── Estado ───────────────────────────────────────────────────────────
    private final Map<String, List<javafx.scene.Node>> mensajesPorVista  = new LinkedHashMap<>();
    private final Set<String>                           misCanales        = new LinkedHashSet<>();
    private final Set<String>                           todosCanales      = new LinkedHashSet<>();
    private final Set<String>                           misDMs            = new LinkedHashSet<>();
    private final Map<String, Set<String>>              miembrosCanales   = new LinkedHashMap<>();
    private final Map<String, Integer>                  noLeidos          = new HashMap<>();
    private final Set<String>                           usuariosConectados= new LinkedHashSet<>();
    private final Map<String, Color>                    coloresUsuarios   = new HashMap<>();

    // ── UI ────────────────────────────────────────────────────────────────
    private VBox      areaChat;
    private TextField campoMensaje;
    private VBox      panelUsuarios;
    private VBox      listaCanalesSidebar;
    private VBox      listaDMsSidebar;
    private Label     lblNombreVista;
    private Label     lblInfoVista;
    private Label     lblContadorOnline;
    private Label     nombreUsuarioHeader;

    // ── ScrollPane del chat (referencia para pulir tras cada render) ───────
    private ScrollPane chatScrollPane;

    @Override
    public void start(Stage stage) {
        this.stagePrincipal = stage;

        nombre = pedirNombre(stage, null);
        if (nombre == null) { Platform.exit(); return; }

        if (!conectar()) {
            mostrarAlerta("No se pudo conectar al servidor.\nComprueba que está en marcha.");
            Platform.exit();
            return;
        }

        construirUI(stage);
        escucharServidor();
    }

    /* ══════════════════════════════════════════════════════════════════════
       CONSTRUCCIÓN DE LA UI
    ══════════════════════════════════════════════════════════════════════ */

    private void construirUI(Stage stage) {
        // Datos iniciales del canal general
        misCanales.add("general");
        todosCanales.add("general");
        mensajesPorVista.put("#general", new ArrayList<>());
        miembrosCanales.put("general", new LinkedHashSet<>());

        HBox root = new HBox(0);
        root.setStyle("-fx-background-color: " + C_SIDEBAR + ";");

        VBox sidebar     = construirSidebar();
        HBox zonaCentral = new HBox(0);
        HBox.setHgrow(zonaCentral, Priority.ALWAYS);

        VBox zonaMensajes = construirZonaMensajes();
        HBox.setHgrow(zonaMensajes, Priority.ALWAYS);

        VBox panelDerecho = construirPanelDerechoUsuarios();

        zonaCentral.getChildren().addAll(zonaMensajes, panelDerecho);
        root.getChildren().addAll(sidebar, zonaCentral);

        stage.setTitle("ChatUp — " + nombre);
        stage.setScene(new Scene(root, 1150, 700));
        stage.setMinWidth(900);
        stage.setMinHeight(600);

        InputStream iconIs = getClass().getResourceAsStream("logo_chatUp.png");
        if (iconIs != null) stage.getIcons().add(new Image(iconIs));

        stage.show();

        // Pulir scroll una vez que la escena está renderizada
        Platform.runLater(() -> {
            if (chatScrollPane != null) pulirScrollPane(chatScrollPane);
            campoMensaje.requestFocus();
        });
    }

    /* ══════════════════════════════════════════════════════════════════════
       SIDEBAR
    ══════════════════════════════════════════════════════════════════════ */

    private VBox construirSidebar() {
        VBox sidebar = new VBox(0);
        sidebar.setPrefWidth(250);
        sidebar.setMinWidth(250);
        sidebar.setMaxWidth(250);
        sidebar.setStyle("-fx-background-color: " + C_SIDEBAR + ";");

        /* ── Logo + info del usuario ──────────────────────────────────── */
        ImageView logo = new ImageView();
        InputStream is = getClass().getResourceAsStream("logo_chatUp.png");
        if (is != null) logo.setImage(new Image(is));
        logo.setFitHeight(30);
        logo.setPreserveRatio(true);

        nombreUsuarioHeader = new Label(nombre);
        nombreUsuarioHeader.setFont(Font.font("Segoe UI", FontWeight.BOLD, 14));
        nombreUsuarioHeader.setStyle("-fx-text-fill: white;");

        Label lblWorkspace = new Label("Creative Workspace");
        lblWorkspace.setFont(Font.font("Segoe UI", 10));
        lblWorkspace.setStyle("-fx-text-fill: rgba(255,255,255,0.35);");

        VBox workspaceInfo = new VBox(1, nombreUsuarioHeader, lblWorkspace);

        Region spacerLogo = new Region();
        HBox.setHgrow(spacerLogo, Priority.ALWAYS);

        Button btnLogout = new Button("↩");
        btnLogout.setFont(Font.font("Segoe UI", 14));
        btnLogout.setStyle("""
                -fx-background-color: rgba(255,255,255,0.06);
                -fx-text-fill: rgba(255,255,255,0.5);
                -fx-background-radius: 8;
                -fx-min-width: 32; -fx-min-height: 32;
                -fx-max-width: 32; -fx-max-height: 32;
                -fx-cursor: hand; -fx-padding: 0;
                """);
        btnLogout.setTooltip(new Tooltip("Cerrar sesión"));
        btnLogout.setOnAction(e -> volverAPedirNombre());

        HBox logoRow = new HBox(10, logo, workspaceInfo, spacerLogo, btnLogout);
        logoRow.setAlignment(Pos.CENTER_LEFT);
        logoRow.setPadding(new Insets(18, 14, 14, 16));
        logoRow.setStyle("""
                -fx-background-color: rgba(0,0,0,0.2);
                -fx-border-color: rgba(255,255,255,0.05);
                -fx-border-width: 0 0 1 0;
                """);

        /* ── Botón nuevo mensaje ──────────────────────────────────────── */
        Button btnNuevoMsg = new Button("＋  Nuevo mensaje");
        btnNuevoMsg.setMaxWidth(Double.MAX_VALUE);
        btnNuevoMsg.setPrefHeight(36);
        btnNuevoMsg.setFont(Font.font("Segoe UI", FontWeight.BOLD, 13));
        btnNuevoMsg.setStyle("""
                -fx-background-color: #8e44ad;
                -fx-text-fill: white;
                -fx-background-radius: 10;
                -fx-cursor: hand;
                """);
        btnNuevoMsg.setOnAction(e -> mostrarDialogoNuevoMensaje());

        HBox btnNuevoBox = new HBox(btnNuevoMsg);
        btnNuevoBox.setPadding(new Insets(12, 14, 10, 14));
        HBox.setHgrow(btnNuevoMsg, Priority.ALWAYS);

        /* ── Listas de canales y DMs ──────────────────────────────────── */
        HBox headerCanales = crearHeaderSeccion("Canales", true);
        listaCanalesSidebar = new VBox(2);
        listaCanalesSidebar.setPadding(new Insets(2, 10, 6, 10));

        HBox headerDMs = crearHeaderSeccion("Mensajes directos", false);
        listaDMsSidebar = new VBox(2);
        listaDMsSidebar.setPadding(new Insets(2, 10, 6, 10));

        VBox contenidoScroll = new VBox(0,
                headerCanales, listaCanalesSidebar,
                headerDMs, listaDMsSidebar);

        ScrollPane scrollSidebar = new ScrollPane(contenidoScroll);
        scrollSidebar.setFitToWidth(true);
        scrollSidebar.setStyle("""
                -fx-background-color: transparent;
                -fx-background: transparent;
                -fx-padding: 0;
                """);
        VBox.setVgrow(scrollSidebar, Priority.ALWAYS);

        /* ── Footer con avatar y estado ───────────────────────────────── */
        StackPane avatarFooter = crearAvatar(nombre, 16);
        Label lblNickFooter = new Label(nombre);
        lblNickFooter.setFont(Font.font("Segoe UI", FontWeight.BOLD, 13));
        lblNickFooter.setStyle("-fx-text-fill: white;");
        HBox.setHgrow(lblNickFooter, Priority.ALWAYS);

        Circle indicadorOnline = new Circle(5, Color.web("#27ae60"));
        indicadorOnline.setEffect(new DropShadow(4, Color.rgb(39, 174, 96, 0.7)));

        HBox footerUsuario = new HBox(10, avatarFooter, lblNickFooter, indicadorOnline);
        footerUsuario.setAlignment(Pos.CENTER_LEFT);
        footerUsuario.setPadding(new Insets(12, 14, 12, 14));
        footerUsuario.setStyle("""
                -fx-background-color: rgba(0,0,0,0.25);
                -fx-border-color: rgba(255,255,255,0.06);
                -fx-border-width: 1 0 0 0;
                """);

        sidebar.getChildren().addAll(logoRow, btnNuevoBox, scrollSidebar, footerUsuario);

        // Renderizar estado inicial
        Platform.runLater(this::refrescarSidebar);
        return sidebar;
    }

    /** Cabecera de sección del sidebar (Canales / Mensajes directos) */
    private HBox crearHeaderSeccion(String titulo, boolean conBotonCrear) {
        Label lbl = new Label(titulo.toUpperCase());
        lbl.setFont(Font.font("Segoe UI", FontWeight.BOLD, 10));
        lbl.setStyle("-fx-text-fill: rgba(255,255,255,0.3);");

        HBox h = new HBox(lbl);
        h.setAlignment(Pos.CENTER_LEFT);
        h.setPadding(new Insets(14, 14, 4, 16));

        if (conBotonCrear) {
            Region sp = new Region();
            HBox.setHgrow(sp, Priority.ALWAYS);

            Button btnCrear = new Button("+");
            btnCrear.setFont(Font.font("Segoe UI", FontWeight.BOLD, 14));
            btnCrear.setStyle("""
                    -fx-background-color: transparent;
                    -fx-text-fill: rgba(255,255,255,0.3);
                    -fx-cursor: hand; -fx-padding: 0 4;
                    """);
            btnCrear.setOnMouseEntered(e ->
                    btnCrear.setStyle("""
                    -fx-background-color: transparent;
                    -fx-text-fill: rgba(255,255,255,0.8);
                    -fx-cursor: hand; -fx-padding: 0 4;
                    """));
            btnCrear.setOnMouseExited(e ->
                    btnCrear.setStyle("""
                    -fx-background-color: transparent;
                    -fx-text-fill: rgba(255,255,255,0.3);
                    -fx-cursor: hand; -fx-padding: 0 4;
                    """));
            btnCrear.setOnAction(e -> mostrarDialogoCrearCanal());
            h.getChildren().addAll(sp, btnCrear);
        }
        return h;
    }

    /* ══════════════════════════════════════════════════════════════════════
       ZONA DE MENSAJES (centro)
    ══════════════════════════════════════════════════════════════════════ */

    private VBox construirZonaMensajes() {
        VBox zona = new VBox(0);
        zona.setStyle("-fx-background-color: " + C_BG + ";");

        /* ── Topbar ───────────────────────────────────────────────────── */
        lblNombreVista = new Label("# general");
        lblNombreVista.setFont(Font.font("Segoe UI", FontWeight.BOLD, 15));
        lblNombreVista.setStyle("-fx-text-fill: " + C_TEXTO + ";");

        lblInfoVista = new Label("Canal público");
        lblInfoVista.setFont(Font.font("Segoe UI", 11));
        lblInfoVista.setStyle("-fx-text-fill: " + C_MUTED + ";");

        VBox infoCanal = new VBox(1, lblNombreVista, lblInfoVista);
        infoCanal.setAlignment(Pos.CENTER_LEFT);

        Region spacerTop = new Region();
        HBox.setHgrow(spacerTop, Priority.ALWAYS);

        lblContadorOnline = new Label("0 en línea");
        lblContadorOnline.setFont(Font.font("Segoe UI", 12));
        lblContadorOnline.setStyle("-fx-text-fill: " + C_MUTED + ";");

        HBox topbar = new HBox(14, infoCanal, spacerTop, lblContadorOnline);
        topbar.setAlignment(Pos.CENTER_LEFT);
        topbar.setPadding(new Insets(0, 20, 0, 20));
        topbar.setPrefHeight(58);
        topbar.setMinHeight(58);
        topbar.setStyle("""
                -fx-background-color: white;
                -fx-border-color: #e8e0f0;
                -fx-border-width: 0 0 1 0;
                """);

        /* ── Área de mensajes ─────────────────────────────────────────── */
        areaChat = new VBox(2);
        areaChat.setPadding(new Insets(16, 20, 8, 20));

        chatScrollPane = new ScrollPane(areaChat);
        chatScrollPane.setFitToWidth(true);
        chatScrollPane.setStyle("""
                -fx-background-color: transparent;
                -fx-background: transparent;
                -fx-padding: 0;
                """);
        areaChat.heightProperty().addListener((obs, o, n) ->
                chatScrollPane.setVvalue(1.0));
        VBox.setVgrow(chatScrollPane, Priority.ALWAYS);

        /* ── Input ────────────────────────────────────────────────────── */
        HBox inputBox = construirInputBox();

        zona.getChildren().addAll(topbar, chatScrollPane, inputBox);
        VBox.setVgrow(chatScrollPane, Priority.ALWAYS);
        return zona;
    }

    private HBox construirInputBox() {
        campoMensaje = new TextField();
        campoMensaje.setPromptText("Escribe... (@usuario para mencionar, #usuario para privado)");
        campoMensaje.setPrefHeight(44);
        HBox.setHgrow(campoMensaje, Priority.ALWAYS);
        aplicarEstiloCampo(false);

        campoMensaje.focusedProperty().addListener((obs, o, focused) ->
                aplicarEstiloCampo(focused));

        // Tab para autocompletar @menciones
        campoMensaje.setOnKeyPressed(e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.TAB) {
                autocompletarMencion();
                e.consume();
            }
        });

        Button btnEnviar = new Button("➤");
        btnEnviar.setPrefHeight(44);
        btnEnviar.setPrefWidth(44);
        btnEnviar.setFont(Font.font("Segoe UI", FontWeight.BOLD, 16));
        btnEnviar.setStyle("""
                -fx-background-color: #8e44ad;
                -fx-text-fill: white;
                -fx-background-radius: 12;
                -fx-cursor: hand;
                """);
        btnEnviar.setOnMouseEntered(e -> btnEnviar.setStyle("""
                -fx-background-color: #7d3c98;
                -fx-text-fill: white;
                -fx-background-radius: 12;
                -fx-cursor: hand;
                """));
        btnEnviar.setOnMouseExited(e -> btnEnviar.setStyle("""
                -fx-background-color: #8e44ad;
                -fx-text-fill: white;
                -fx-background-radius: 12;
                -fx-cursor: hand;
                """));

        btnEnviar.setOnAction(e -> enviarMensaje());
        campoMensaje.setOnAction(e -> enviarMensaje());

        HBox inputBox = new HBox(10, campoMensaje, btnEnviar);
        inputBox.setAlignment(Pos.CENTER);
        inputBox.setPadding(new Insets(12, 20, 16, 20));
        inputBox.setStyle("""
                -fx-background-color: white;
                -fx-border-color: #e8e0f0;
                -fx-border-width: 1 0 0 0;
                """);
        return inputBox;
    }

    private void aplicarEstiloCampo(boolean focused) {
        campoMensaje.setStyle("""
                -fx-background-color: white;
                -fx-background-radius: 12;
                -fx-border-radius: 12;
                -fx-border-color: %s;
                -fx-border-width: 1.5;
                -fx-focus-color: transparent;
                -fx-faint-focus-color: transparent;
                -fx-padding: 0 14;
                -fx-font-size: 13;
                -fx-text-fill: #2f3640;
                """.formatted(focused ? "#8e44ad" : "#e8e0f0"));
    }

    /* ══════════════════════════════════════════════════════════════════════
       PANEL DERECHO — USUARIOS DEL CANAL ACTIVO
    ══════════════════════════════════════════════════════════════════════ */

    private VBox construirPanelDerechoUsuarios() {
        panelUsuarios = new VBox(0);
        panelUsuarios.setPrefWidth(220);
        panelUsuarios.setMinWidth(220);
        panelUsuarios.setMaxWidth(220);
        panelUsuarios.setStyle("""
                -fx-background-color: #f9f6fd;
                -fx-border-color: #e8e0f0;
                -fx-border-width: 0 0 0 1;
                """);

        Label lbl = new Label("EN ESTE CANAL");
        lbl.setFont(Font.font("Segoe UI", FontWeight.BOLD, 10));
        lbl.setStyle("-fx-text-fill: " + C_MUTED + "; -fx-padding: 16 16 8 16;");

        Rectangle sep = new Rectangle();
        sep.setHeight(1);
        sep.widthProperty().bind(panelUsuarios.widthProperty());
        sep.setFill(Color.web("#e8e0f0"));

        panelUsuarios.getChildren().addAll(lbl, sep);
        return panelUsuarios;
    }

    /* ══════════════════════════════════════════════════════════════════════
       REFRESCO DEL SIDEBAR
    ══════════════════════════════════════════════════════════════════════ */

    /**
     * Reconstruye la lista de canales y DMs del sidebar.
     *
     * CORRECCIÓN DOBLE #:
     * El id de vista es "#canal" pero la etiqueta visible ya solo muestra
     * "# canal" (el símbolo # forma parte del texto, no del prefijo de vista).
     * Antes se pasaba id="#canal" como etiqueta, lo que producía "# #canal".
     */
    private void refrescarSidebar() {
        listaCanalesSidebar.getChildren().clear();

        for (String canal : todosCanales) {
            boolean soyMiembro = misCanales.contains(canal);
            boolean activo     = vistaActiva.equals("#" + canal);
            int noLeido        = noLeidos.getOrDefault("#" + canal, 0);

            // ── Etiqueta visible: solo el nombre, SIN prefijo "#" extra ──
            // El símbolo # ya se añade dentro de crearItemCanal
            listaCanalesSidebar.getChildren().add(
                    crearItemCanal(canal, soyMiembro, activo, noLeido));
        }

        listaDMsSidebar.getChildren().clear();
        for (String dm : misDMs) {
            boolean activo  = vistaActiva.equals("@" + dm);
            int noLeido     = noLeidos.getOrDefault("@" + dm, 0);
            listaDMsSidebar.getChildren().add(
                    crearItemDM(dm, activo, noLeido));
        }
    }

    /**
     * Crea un ítem de canal para el sidebar.
     *
     * CORRECCIÓN DOBLE #:
     * El prefijo "# " se añade aquí UNA SOLA VEZ como texto del Label.
     * El vistaId usado internamente es "#" + canal (sin espacio).
     *
     * NUEVO: botón "✕" de salir del canal (oculto en #general).
     */
    private HBox crearItemCanal(String canal, boolean soyMiembro,
                                boolean activo, int noLeido) {
        // Icono "#" con estilo
        Label iconoLbl = new Label("#");
        iconoLbl.setFont(Font.font("Segoe UI", FontWeight.BOLD, 13));
        iconoLbl.setStyle("-fx-text-fill: " +
                (activo ? "white" : "rgba(255,255,255,0.4)") + ";");
        iconoLbl.setMinWidth(16);

        // Nombre del canal (SIN "#" — ya está en iconoLbl)
        Label nombreLbl = new Label(canal);
        nombreLbl.setFont(Font.font("Segoe UI",
                activo ? FontWeight.BOLD : FontWeight.NORMAL, 13));
        nombreLbl.setStyle("-fx-text-fill: " +
                (activo ? "white" :
                        soyMiembro ? "rgba(255,255,255,0.7)" : "rgba(255,255,255,0.35)") + ";");
        HBox.setHgrow(nombreLbl, Priority.ALWAYS);

        HBox item = new HBox(8, iconoLbl, nombreLbl);
        item.setAlignment(Pos.CENTER_LEFT);
        item.setPadding(new Insets(7, 10, 7, 10));
        item.setStyle(activo
                ? "-fx-background-color: #8e44ad; -fx-background-radius: 8; -fx-cursor: hand;"
                : "-fx-background-color: transparent; -fx-background-radius: 8; -fx-cursor: hand;");

        // Badge de no leídos
        if (noLeido > 0) {
            Label badge = new Label(noLeido > 99 ? "99+" : String.valueOf(noLeido));
            badge.setFont(Font.font("Segoe UI", FontWeight.BOLD, 10));
            badge.setStyle("""
                    -fx-background-color: #e74c3c;
                    -fx-text-fill: white;
                    -fx-background-radius: 10;
                    -fx-padding: 1 6;
                    """);
            item.getChildren().add(badge);
        }

        // Botón "Unirse" si no soy miembro
        if (!soyMiembro) {
            Button btnUnirse = new Button("Unirse");
            btnUnirse.setFont(Font.font("Segoe UI", FontWeight.BOLD, 10));
            btnUnirse.setStyle("""
                    -fx-background-color: rgba(142,68,173,0.5);
                    -fx-text-fill: white;
                    -fx-background-radius: 6;
                    -fx-padding: 2 8; -fx-cursor: hand;
                    """);
            btnUnirse.setOnAction(e -> unirseACanal(canal));
            item.getChildren().add(btnUnirse);
        }

        // Botón "✕" salir del canal — solo si soy miembro Y no es #general
        if (soyMiembro && !canal.equals("general")) {
            Button btnSalir = new Button("✕");
            btnSalir.setFont(Font.font("Segoe UI", 11));
            btnSalir.setStyle("""
                    -fx-background-color: transparent;
                    -fx-text-fill: rgba(255,255,255,0.25);
                    -fx-cursor: hand; -fx-padding: 0 4;
                    """);
            btnSalir.setOnMouseEntered(e -> btnSalir.setStyle("""
                    -fx-background-color: transparent;
                    -fx-text-fill: #e74c3c;
                    -fx-cursor: hand; -fx-padding: 0 4;
                    """));
            btnSalir.setOnMouseExited(e -> btnSalir.setStyle("""
                    -fx-background-color: transparent;
                    -fx-text-fill: rgba(255,255,255,0.25);
                    -fx-cursor: hand; -fx-padding: 0 4;
                    """));
            // Solo visible al hacer hover sobre el ítem
            btnSalir.setVisible(false);
            item.setOnMouseEntered(e -> {
                if (!activo) item.setStyle(
                        "-fx-background-color: rgba(142,68,173,0.15); " +
                                "-fx-background-radius: 8; -fx-cursor: hand;");
                btnSalir.setVisible(true);
            });
            item.setOnMouseExited(e -> {
                if (!activo) item.setStyle(
                        "-fx-background-color: transparent; " +
                                "-fx-background-radius: 8; -fx-cursor: hand;");
                btnSalir.setVisible(false);
            });
            btnSalir.setOnAction(e -> salirDeCanal(canal));
            item.getChildren().add(btnSalir);

        } else if (!activo) {
            // Hover normal sin botón de salir
            item.setOnMouseEntered(e -> item.setStyle(
                    "-fx-background-color: rgba(142,68,173,0.15); " +
                            "-fx-background-radius: 8; -fx-cursor: hand;"));
            item.setOnMouseExited(e -> item.setStyle(
                    "-fx-background-color: transparent; " +
                            "-fx-background-radius: 8; -fx-cursor: hand;"));
        }

        // Clic para cambiar a ese canal (solo si soy miembro)
        if (soyMiembro) {
            item.setOnMouseClicked(e -> cambiarVista("#" + canal));
        }

        return item;
    }

    /** Crea un ítem de DM para el sidebar */
    private HBox crearItemDM(String nick, boolean activo, int noLeido) {
        Label iconoLbl = new Label("💬");
        iconoLbl.setFont(Font.font(13));
        iconoLbl.setMinWidth(18);

        Label nombreLbl = new Label(nick);
        nombreLbl.setFont(Font.font("Segoe UI",
                activo ? FontWeight.BOLD : FontWeight.NORMAL, 13));
        nombreLbl.setStyle("-fx-text-fill: " +
                (activo ? "white" : "rgba(255,255,255,0.7)") + ";");
        HBox.setHgrow(nombreLbl, Priority.ALWAYS);

        HBox item = new HBox(8, iconoLbl, nombreLbl);
        item.setAlignment(Pos.CENTER_LEFT);
        item.setPadding(new Insets(7, 10, 7, 10));
        item.setStyle(activo
                ? "-fx-background-color: #8e44ad; -fx-background-radius: 8; -fx-cursor: hand;"
                : "-fx-background-color: transparent; -fx-background-radius: 8; -fx-cursor: hand;");

        if (noLeido > 0) {
            Label badge = new Label(noLeido > 99 ? "99+" : String.valueOf(noLeido));
            badge.setFont(Font.font("Segoe UI", FontWeight.BOLD, 10));
            badge.setStyle("""
                    -fx-background-color: #e74c3c;
                    -fx-text-fill: white;
                    -fx-background-radius: 10;
                    -fx-padding: 1 6;
                    """);
            item.getChildren().add(badge);
        }

        if (!activo) {
            item.setOnMouseEntered(e -> item.setStyle(
                    "-fx-background-color: rgba(142,68,173,0.15); " +
                            "-fx-background-radius: 8; -fx-cursor: hand;"));
            item.setOnMouseExited(e -> item.setStyle(
                    "-fx-background-color: transparent; " +
                            "-fx-background-radius: 8; -fx-cursor: hand;"));
        }
        item.setOnMouseClicked(e -> cambiarVista("@" + nick));
        return item;
    }

    /* ══════════════════════════════════════════════════════════════════════
       CAMBIO DE VISTA
    ══════════════════════════════════════════════════════════════════════ */

    private void cambiarVista(String id) {
        if (id.equals(vistaActiva)) return;

        // Guardar mensajes actuales
        mensajesPorVista.put(vistaActiva, new ArrayList<>(areaChat.getChildren()));

        vistaActiva = id;
        noLeidos.put(id, 0);   // Limpiar badge al entrar

        // Restaurar mensajes de la nueva vista
        areaChat.getChildren().clear();
        areaChat.getChildren().addAll(
                mensajesPorVista.getOrDefault(id, new ArrayList<>()));

        // Actualizar topbar
        if (id.startsWith("#")) {
            String canal = id.substring(1);
            lblNombreVista.setText("# " + canal);
            lblInfoVista.setText("Canal · " + getMiembrosTexto(canal));
            campoMensaje.setPromptText("Mensaje en #" + canal + "... (@mención  |  #usuario privado)");
        } else {
            String nick = id.substring(1);
            lblNombreVista.setText("💬 " + nick);
            lblInfoVista.setText("Mensaje directo");
            campoMensaje.setPromptText("Mensaje a " + nick + "...");
        }

        refrescarSidebar();
        refrescarPanelUsuarios();
    }

    /* ══════════════════════════════════════════════════════════════════════
       PANEL DE USUARIOS (derecha)
    ══════════════════════════════════════════════════════════════════════ */

    private void refrescarPanelUsuarios() {
        while (panelUsuarios.getChildren().size() > 2)
            panelUsuarios.getChildren().remove(2);

        Set<String> miembros;
        if (vistaActiva.startsWith("#")) {
            miembros = miembrosCanales.getOrDefault(
                    vistaActiva.substring(1), new HashSet<>());
        } else {
            miembros = new LinkedHashSet<>();
            miembros.add(nombre);
            miembros.add(vistaActiva.substring(1));
        }

        List<String> online  = new ArrayList<>();
        List<String> offline = new ArrayList<>();
        for (String u : miembros) {
            if (usuariosConectados.contains(u)) online.add(u);
            else offline.add(u);
        }

        if (!online.isEmpty()) {
            Label g = new Label("ONLINE — " + online.size());
            g.setFont(Font.font("Segoe UI", FontWeight.BOLD, 10));
            g.setStyle("-fx-text-fill: " + C_MUTED + "; -fx-padding: 10 14 4 14;");
            panelUsuarios.getChildren().add(g);
            online.forEach(u -> panelUsuarios.getChildren()
                    .add(crearFilaUsuarioDerecho(u, true)));
        }
        if (!offline.isEmpty()) {
            Label g = new Label("OFFLINE — " + offline.size());
            g.setFont(Font.font("Segoe UI", FontWeight.BOLD, 10));
            g.setStyle("-fx-text-fill: " + C_MUTED + "; -fx-padding: 10 14 4 14;");
            panelUsuarios.getChildren().add(g);
            offline.forEach(u -> panelUsuarios.getChildren()
                    .add(crearFilaUsuarioDerecho(u, false)));
        }

        long totalOnline = usuariosConectados.size();
        lblContadorOnline.setText(totalOnline + " en línea");
        if (vistaActiva.startsWith("#"))
            lblInfoVista.setText("Canal · " +
                    getMiembrosTexto(vistaActiva.substring(1)));
    }

    private HBox crearFilaUsuarioDerecho(String user, boolean online) {
        StackPane avatar = crearAvatar(user, 16);
        Circle dot = new Circle(5, Color.web(online ? "#27ae60" : "#636e72"));
        StackPane avatarConDot = new StackPane(avatar, dot);
        StackPane.setAlignment(dot, Pos.BOTTOM_RIGHT);

        Label nombreLbl = new Label(user);
        nombreLbl.setFont(Font.font("Segoe UI",
                user.equals(nombre) ? FontWeight.BOLD : FontWeight.NORMAL, 13));
        nombreLbl.setStyle("-fx-text-fill: " +
                (online ? C_TEXTO : C_MUTED) + ";");

        HBox fila = new HBox(10, avatarConDot, nombreLbl);
        fila.setAlignment(Pos.CENTER_LEFT);
        fila.setPadding(new Insets(7, 14, 7, 14));
        fila.setStyle("-fx-background-radius: 8;");

        if (user.equals(nombre)) {
            Label tuBadge = new Label("Tú");
            tuBadge.setFont(Font.font("Segoe UI", 10));
            tuBadge.setStyle("""
                    -fx-text-fill: white;
                    -fx-background-color: #8e44ad;
                    -fx-background-radius: 6;
                    -fx-padding: 1 6;
                    """);
            HBox.setHgrow(nombreLbl, Priority.ALWAYS);
            fila.getChildren().add(tuBadge);
            return fila;
        }

        Tooltip.install(fila, new Tooltip("Clic para mensaje directo"));
        fila.setOnMouseEntered(e -> fila.setStyle(
                "-fx-background-color: #f0ebf7; -fx-background-radius: 8; -fx-cursor: hand;"));
        fila.setOnMouseExited(e -> fila.setStyle(
                "-fx-background-color: transparent; -fx-background-radius: 8;"));
        fila.setOnMouseClicked(e -> abrirDM(user));
        return fila;
    }

    /* ══════════════════════════════════════════════════════════════════════
       DMs
    ══════════════════════════════════════════════════════════════════════ */

    private void abrirDM(String user) {
        String id = "@" + user;
        misDMs.add(user);
        mensajesPorVista.putIfAbsent(id, new ArrayList<>());
        Platform.runLater(() -> {
            refrescarSidebar();
            cambiarVista(id);
        });
    }

    /* ══════════════════════════════════════════════════════════════════════
       ACCIONES DE CANAL
    ══════════════════════════════════════════════════════════════════════ */

    /**
     * Se une al canal: lo añade localmente, envía al servidor y cambia la vista.
     * CORRECCIÓN: al crear un canal, el servidor responde CREATE_CHANNEL
     * y el cliente llama a esto para unirse y cambiar de vista automáticamente.
     */
    private void unirseACanal(String canal) {
        misCanales.add(canal);
        mensajesPorVista.putIfAbsent("#" + canal, new ArrayList<>());
        miembrosCanales.putIfAbsent(canal, new LinkedHashSet<>());
        salida.println("JOIN_CHANNEL:" + canal);
        Platform.runLater(() -> {
            refrescarSidebar();
            cambiarVista("#" + canal);
        });
    }

    /**
     * Sale del canal: no permitido en #general.
     * Avisa al servidor, elimina del estado local y vuelve a #general.
     */
    private void salirDeCanal(String canal) {
        if (canal.equals("general")) {
            mostrarAlerta("No puedes salir del canal #general.");
            return;
        }
        misCanales.remove(canal);
        mensajesPorVista.remove("#" + canal);
        salida.println("LEAVE_CHANNEL:" + canal);

        // Si estábamos en ese canal, volver al general
        if (vistaActiva.equals("#" + canal)) {
            cambiarVista("#general");
        } else {
            Platform.runLater(this::refrescarSidebar);
        }
    }

    /* ══════════════════════════════════════════════════════════════════════
       DIÁLOGOS
    ══════════════════════════════════════════════════════════════════════ */

    private void mostrarDialogoNuevoMensaje() {
        Stage dialog = new Stage();
        dialog.initOwner(stagePrincipal);
        dialog.initModality(Modality.APPLICATION_MODAL);
        dialog.setResizable(false);
        dialog.setTitle("Nuevo mensaje directo");

        Label titulo = new Label("Nuevo mensaje directo");
        titulo.setFont(Font.font("Segoe UI", FontWeight.BOLD, 16));
        titulo.setStyle("-fx-text-fill: #2f3640;");

        Label sub = new Label("Selecciona un usuario para enviarle un mensaje");
        sub.setFont(Font.font("Segoe UI", 12));
        sub.setStyle("-fx-text-fill: " + C_MUTED + ";");

        VBox listaUsuarios = new VBox(6);
        for (String u : usuariosConectados) {
            if (u.equals(nombre)) continue;

            StackPane av = crearAvatar(u, 14);
            Label lbl = new Label(u);
            lbl.setFont(Font.font("Segoe UI", 13));
            lbl.setStyle("-fx-text-fill: #2f3640;");
            HBox.setHgrow(lbl, Priority.ALWAYS);

            Circle dot = new Circle(5, Color.web("#27ae60"));

            HBox fila = new HBox(10, av, lbl, dot);
            fila.setAlignment(Pos.CENTER_LEFT);
            fila.setPadding(new Insets(10, 14, 10, 14));
            fila.setStyle("""
                    -fx-background-color: #f8f9fa;
                    -fx-background-radius: 10;
                    -fx-cursor: hand;
                    """);
            fila.setOnMouseEntered(e -> fila.setStyle(
                    "-fx-background-color: #f0ebf7; -fx-background-radius: 10; -fx-cursor: hand;"));
            fila.setOnMouseExited(e -> fila.setStyle(
                    "-fx-background-color: #f8f9fa; -fx-background-radius: 10;"));
            fila.setOnMouseClicked(e -> { abrirDM(u); dialog.close(); });
            listaUsuarios.getChildren().add(fila);
        }

        if (listaUsuarios.getChildren().isEmpty()) {
            Label vacio = new Label("No hay otros usuarios conectados.");
            vacio.setStyle("-fx-text-fill: " + C_MUTED + ";");
            listaUsuarios.getChildren().add(vacio);
        }

        ScrollPane scroll = new ScrollPane(listaUsuarios);
        scroll.setFitToWidth(true);
        scroll.setPrefHeight(220);
        scroll.setStyle("""
                -fx-background-color: transparent;
                -fx-background: transparent;
                """);

        VBox tarjeta = new VBox(14, titulo, sub, scroll);
        tarjeta.setPadding(new Insets(26));
        tarjeta.setPrefWidth(360);
        tarjeta.setStyle("""
                -fx-background-color: white;
                -fx-background-radius: 18;
                """);
        tarjeta.setEffect(new DropShadow(20, Color.rgb(0, 0, 0, 0.12)));

        StackPane root = new StackPane(tarjeta);
        root.setPadding(new Insets(20));
        root.setStyle("-fx-background-color: #f4f1f8;");

        dialog.setScene(new Scene(root, 400, 360));
        dialog.centerOnScreen();
        dialog.showAndWait();
    }

    private void mostrarDialogoCrearCanal() {
        Stage dialog = new Stage();
        dialog.initOwner(stagePrincipal);
        dialog.initModality(Modality.APPLICATION_MODAL);
        dialog.setResizable(false);
        dialog.setTitle("Crear canal");

        Label titulo = new Label("Crear nuevo canal");
        titulo.setFont(Font.font("Segoe UI", FontWeight.BOLD, 16));
        titulo.setStyle("-fx-text-fill: #2f3640;");

        Label sub = new Label("Solo minúsculas, números y guiones");
        sub.setFont(Font.font("Segoe UI", 12));
        sub.setStyle("-fx-text-fill: " + C_MUTED + ";");

        TextField campo = new TextField();
        campo.setPromptText("nombre-del-canal");
        campo.setPrefHeight(44);
        campo.setStyle("""
                -fx-background-radius: 12; -fx-border-radius: 12;
                -fx-border-color: #e8e0f0; -fx-border-width: 1.5;
                -fx-padding: 0 14; -fx-font-size: 13;
                -fx-focus-color: transparent;
                -fx-faint-focus-color: transparent;
                """);

        Label lblError = new Label("");
        lblError.setStyle("-fx-text-fill: #e74c3c; -fx-font-size: 11;");

        Button btnCrear = new Button("Crear y unirse");
        btnCrear.setMaxWidth(Double.MAX_VALUE);
        btnCrear.setPrefHeight(44);
        btnCrear.setFont(Font.font("Segoe UI", FontWeight.BOLD, 13));
        btnCrear.setStyle("""
                -fx-background-color: #8e44ad;
                -fx-text-fill: white;
                -fx-background-radius: 12;
                -fx-cursor: hand;
                """);

        btnCrear.setOnAction(e -> {
            String nombreCanal = campo.getText().trim().toLowerCase()
                    .replaceAll("\\s+", "-")
                    .replaceAll("[^a-z0-9\\-]", "");
            if (nombreCanal.isEmpty()) {
                lblError.setText("El nombre no puede estar vacío.");
                return;
            }
            if (nombreCanal.equals("general")) {
                lblError.setText("El canal 'general' ya existe.");
                return;
            }
            // Enviar CREATE al servidor; cuando llegue NEW_CHANNEL + CHANNEL_JOIN
            // se procesará en escucharServidor y se llamará a unirseACanal
            salida.println("CREATE_CHANNEL:" + nombreCanal);
            dialog.close();
        });
        campo.setOnAction(e -> btnCrear.fire());

        VBox tarjeta = new VBox(14, titulo, sub, campo, lblError, btnCrear);
        tarjeta.setPadding(new Insets(28));
        tarjeta.setPrefWidth(340);
        tarjeta.setStyle("""
                -fx-background-color: white;
                -fx-background-radius: 18;
                """);
        tarjeta.setEffect(new DropShadow(18, Color.rgb(0, 0, 0, 0.1)));

        StackPane root = new StackPane(tarjeta);
        root.setPadding(new Insets(20));
        root.setStyle("-fx-background-color: #f4f1f8;");

        dialog.setScene(new Scene(root, 380, 280));
        dialog.centerOnScreen();
        dialog.showAndWait();
    }

    /* ══════════════════════════════════════════════════════════════════════
       RED
    ══════════════════════════════════════════════════════════════════════ */

    private boolean conectar() {
        try {
            socket  = new Socket(HOST, PORT);
            entrada = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            salida  = new PrintWriter(socket.getOutputStream(), true);
            salida.println("NOMBRE:" + nombre);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private void escucharServidor() {
        if (entrada == null) return;

        Thread hilo = new Thread(() -> {
            try {
                String linea;
                while ((linea = entrada.readLine()) != null) {
                    final String msg = linea;

                    if (msg.equals("NAME_TAKEN")) {
                        Platform.runLater(this::gestionarNickDuplicado);

                    } else if (msg.startsWith("USERS:")) {
                        String lista = msg.substring(6);
                        if (!lista.isBlank())
                            for (String u : lista.split(","))
                                usuariosConectados.add(u.trim());

                    } else if (msg.startsWith("CHANNELS:")) {
                        // Formato: canal:n,canal:n,...
                        String lista = msg.substring(9);
                        if (!lista.isBlank()) {
                            for (String entry : lista.split(",")) {
                                String c = entry.split(":")[0].trim();
                                todosCanales.add(c);
                                miembrosCanales.putIfAbsent(c, new LinkedHashSet<>());
                            }
                        }
                        Platform.runLater(this::refrescarSidebar);

                    } else if (msg.startsWith("CHANNEL_MEMBERS:")) {
                        String contenido = msg.substring(16);
                        int sep = contenido.indexOf(':');
                        if (sep != -1) {
                            String canal = contenido.substring(0, sep);
                            String csvM  = contenido.substring(sep + 1);
                            Set<String> m = miembrosCanales
                                    .computeIfAbsent(canal, k -> new LinkedHashSet<>());
                            m.clear();
                            if (!csvM.isBlank())
                                for (String u : csvM.split(",")) {
                                    m.add(u.trim());
                                    usuariosConectados.add(u.trim());
                                }
                            Platform.runLater(() -> {
                                if (vistaActiva.equals("#" + canal))
                                    refrescarPanelUsuarios();
                            });
                        }

                    } else if (msg.startsWith("CHANNEL_STATS:")) {
                        String[] p = msg.substring(14).split(":");
                        if (p.length >= 1) todosCanales.add(p[0].trim());
                        Platform.runLater(this::refrescarSidebar);

                    } else if (msg.startsWith("NEW_CHANNEL:")) {
                        // NEW_CHANNEL:<canal>:<n>
                        String canal = msg.substring(12).split(":")[0].trim();
                        todosCanales.add(canal);
                        miembrosCanales.putIfAbsent(canal, new LinkedHashSet<>());

                        // CORRECCIÓN: si yo lo creé, unirme automáticamente
                        // El servidor envía CHANNEL_MEMBERS justo después cuando
                        // procesamos CREATE_CHANNEL, así que aquí solo refrescamos
                        Platform.runLater(this::refrescarSidebar);

                    } else if (msg.startsWith("CHANNEL_JOIN:")) {
                        // CHANNEL_JOIN:<canal>:<nick>:<n>
                        String[] p = msg.substring(13).split(":");
                        if (p.length >= 2) {
                            String canal = p[0];
                            String user  = p[1];
                            usuariosConectados.add(user);
                            miembrosCanales.computeIfAbsent(canal, k -> new LinkedHashSet<>())
                                    .add(user);

                            // Si yo me uní a este canal, actualizar misCanales
                            if (user.equals(nombre)) {
                                misCanales.add(canal);
                                mensajesPorVista.putIfAbsent("#" + canal, new ArrayList<>());
                            }

                            Platform.runLater(() -> {
                                refrescarSidebar();
                                if (vistaActiva.equals("#" + canal)) {
                                    refrescarPanelUsuarios();
                                    mostrarMensajeSistema(
                                            "🟢 " + user + " se unió a #" + canal,
                                            "#" + canal);
                                }
                            });
                        }

                    } else if (msg.startsWith("CHANNEL_LEAVE:")) {
                        // CHANNEL_LEAVE:<canal>:<nick>:<n>
                        String[] p = msg.substring(14).split(":");
                        if (p.length >= 2) {
                            String canal = p[0];
                            String user  = p[1];
                            Set<String> m = miembrosCanales.get(canal);
                            if (m != null) m.remove(user);
                            Platform.runLater(() -> {
                                refrescarSidebar();
                                if (vistaActiva.equals("#" + canal)) {
                                    refrescarPanelUsuarios();
                                    mostrarMensajeSistema(
                                            "🚪 " + user + " salió de #" + canal,
                                            "#" + canal);
                                }
                            });
                        }

                    } else if (msg.startsWith("JOIN:")) {
                        String user = msg.substring(5).trim();
                        usuariosConectados.add(user);
                        miembrosCanales.computeIfAbsent("general", k -> new LinkedHashSet<>())
                                .add(user);
                        Platform.runLater(() -> {
                            refrescarSidebar();
                            refrescarPanelUsuarios();
                            mostrarMensajeSistema(
                                    "🟢 " + user + " se conectó", "#general");
                        });

                    } else if (msg.startsWith("LEAVE:")) {
                        String user = msg.substring(6).trim();
                        usuariosConectados.remove(user);
                        for (Set<String> m : miembrosCanales.values()) m.remove(user);
                        Platform.runLater(() -> {
                            refrescarSidebar();
                            refrescarPanelUsuarios();
                            mostrarMensajeSistema(
                                    "🔴 " + user + " se desconectó", vistaActiva);
                        });

                    } else if (msg.startsWith("MSG:")) {
                        // MSG:<canal>:<nick>:<texto>
                        String contenido = msg.substring(4);
                        String[] p = contenido.split(":", 3);
                        if (p.length == 3) {
                            String canal = p[0];
                            String user  = p[1];
                            String texto = p[2];
                            boolean propio = user.equals(nombre);
                            Platform.runLater(() ->
                                    mostrarMensajeCanal("#" + canal, user, texto, propio));
                        }

                    } else if (msg.startsWith("PRIV:")) {
                        // PRIV:<remitente>:<destino>:<texto>
                        String contenido = msg.substring(5);
                        String[] p = contenido.split(":", 3);
                        if (p.length == 3) {
                            String remitente = p[0];
                            String destino   = p[1];
                            String texto     = p[2];
                            String interlocutor = nombre.equals(remitente)
                                    ? destino : remitente;
                            Platform.runLater(() ->
                                    mostrarMensajePrivado(remitente, interlocutor, texto));
                        }

                    } else if (msg.startsWith("SYSTEM:")) {
                        String texto = msg.substring(7);
                        Platform.runLater(() ->
                                mostrarMensajeSistema("ℹ️  " + texto, vistaActiva));
                    }
                }
            } catch (IOException ignored) {}
        });

        hilo.setDaemon(true);
        hilo.setName("escucha-" + nombre);
        hilo.start();
    }

    private void enviarMensaje() {
        if (salida == null) return;
        String texto = campoMensaje.getText().trim();
        if (texto.equals("*****")) { volverAPedirNombre(); return; }
        if (texto.isEmpty()) return;

        if (texto.startsWith("#")) {
            // ANTES era @  →  AHORA # abre/envía mensaje privado
            // Formato: #usuario mensaje
            String sinAlmohadilla = texto.substring(1);
            int espacio = sinAlmohadilla.indexOf(' ');
            if (espacio == -1) {
                // Solo escribió #usuario sin mensaje → abrir el DM
                String user = sinAlmohadilla.trim();
                if (!user.isEmpty()) abrirDM(user);
                campoMensaje.clear();
                return;
            }
            String destino = sinAlmohadilla.substring(0, espacio).trim();
            String msg     = sinAlmohadilla.substring(espacio + 1).trim();
            salida.println("@" + destino + " " + msg); // el servidor sigue usando @
        } else if (vistaActiva.startsWith("@")) {
            // Estamos en vista DM → privado al interlocutor
            salida.println("@" + vistaActiva.substring(1) + " " + texto);
        } else {
            // Canal normal → el @ ahora es solo mención, va por MSG normal
            String canal = vistaActiva.substring(1);
            salida.println("MSG:" + canal + ":" + texto);
        }
        campoMensaje.clear();
    }

    /* ══════════════════════════════════════════════════════════════════════
       RENDERIZADO DE MENSAJES
    ══════════════════════════════════════════════════════════════════════ */

    private void mostrarMensajeCanal(String vistaId, String user,
                                     String texto, boolean propio) {
        String hora = LocalTime.now().format(FMT_HORA);
        boolean mesMenciona = texto.contains("@" + nombre);

        HBox fila = propio
                ? construirBurbujaPropia(texto, hora, false)
                : construirBurbujaAjena(user, texto, hora, mesMenciona);

        mensajesPorVista.computeIfAbsent(vistaId, k -> new ArrayList<>()).add(fila);

        if (vistaId.equals(vistaActiva)) {
            areaChat.getChildren().add(fila);
        } else {
            // Incrementar badge solo si el mensaje lo envió otra persona
            if (!propio) {
                noLeidos.merge(vistaId, 1, Integer::sum);
                refrescarSidebar();
            }
        }
    }

    /**
     * Muestra un mensaje privado en la vista DM.
     *
     * CORRECCIÓN badge propio:
     * Si YO envié el mensaje (remitente == nombre), NO se incrementa
     * el badge aunque la vista DM no esté activa. Solo se incrementa
     * cuando el mensaje lo manda OTRA persona.
     */
    private void mostrarMensajePrivado(String remitente, String interlocutor,
                                       String texto) {
        String vistaId = "@" + interlocutor;
        boolean propio = remitente.equals(nombre);
        String hora    = LocalTime.now().format(FMT_HORA);

        // Asegurar que el DM existe en el sidebar
        if (!misDMs.contains(interlocutor)) {
            misDMs.add(interlocutor);
            mensajesPorVista.putIfAbsent(vistaId, new ArrayList<>());
            refrescarSidebar();
        }

        HBox fila = propio
                ? construirBurbujaPropia(texto, hora, true)
                : construirBurbujaAjena(remitente, texto, hora, false);

        mensajesPorVista.computeIfAbsent(vistaId, k -> new ArrayList<>()).add(fila);

        if (vistaId.equals(vistaActiva)) {
            areaChat.getChildren().add(fila);
        } else if (!propio) {
            // Solo incrementar badge si el mensaje viene de la otra persona
            noLeidos.merge(vistaId, 1, Integer::sum);
            refrescarSidebar();
        }
        // Si propio && vista no activa → no badge, solo guardar el mensaje
    }

    private void mostrarMensajeSistema(String texto, String vistaId) {
        String hora = LocalTime.now().format(FMT_HORA);

        Label lbl = new Label(texto);
        lbl.setFont(Font.font("Segoe UI", 11));
        lbl.setStyle("-fx-text-fill: #b2bec3; -fx-font-style: italic;");

        Rectangle lineaIzq = new Rectangle(40, 1, Color.web("#e8e0f0"));
        Rectangle lineaDer = new Rectangle(40, 1, Color.web("#e8e0f0"));

        HBox divider = new HBox(10, lineaIzq, lbl, lineaDer);
        divider.setAlignment(Pos.CENTER);
        divider.setPadding(new Insets(8, 20, 8, 20));
        HBox.setHgrow(lineaIzq, Priority.ALWAYS);
        HBox.setHgrow(lineaDer, Priority.ALWAYS);

        mensajesPorVista.computeIfAbsent(vistaId, k -> new ArrayList<>()).add(divider);
        if (vistaId.equals(vistaActiva)) areaChat.getChildren().add(divider);
    }

    /* ══════════════════════════════════════════════════════════════════════
       BURBUJAS
    ══════════════════════════════════════════════════════════════════════ */

    private HBox construirBurbujaPropia(String texto, String hora, boolean esDM) {
        Label mensajeLbl = new Label((esDM ? "🔒 " : "") + texto);
        mensajeLbl.setWrapText(true);
        mensajeLbl.setMaxWidth(400);
        mensajeLbl.setFont(Font.font("Segoe UI", 13));
        mensajeLbl.setStyle("""
                -fx-text-fill: white;
                -fx-background-color: #8e44ad;
                -fx-background-radius: 16 16 4 16;
                -fx-padding: 10 14;
                """);

        Label horaLbl = new Label(hora);
        horaLbl.setFont(Font.font("Segoe UI", 10));
        horaLbl.setStyle("-fx-text-fill: #b2bec3;");

        VBox burbuja = new VBox(3, mensajeLbl, horaLbl);
        burbuja.setAlignment(Pos.CENTER_RIGHT);

        HBox fila = new HBox(burbuja);
        fila.setAlignment(Pos.CENTER_RIGHT);
        fila.setPadding(new Insets(3, 8, 3, 80));
        return fila;
    }

    private HBox construirBurbujaAjena(String user, String texto,
                                       String hora, boolean mesMenciona) {
        StackPane avatar = crearAvatar(user, 17);

        Label nombreLbl = new Label(user);
        nombreLbl.setFont(Font.font("Segoe UI", FontWeight.BOLD, 11));
        nombreLbl.setStyle("-fx-text-fill: " + colorToHex(
                coloresUsuarios.computeIfAbsent(user,
                        u -> Color.hsb(Math.random() * 360, 0.6, 0.75))) + ";");

        TextFlow textFlow = construirTextoConMenciones(texto);

        VBox burbuja = new VBox(3, textFlow);
        burbuja.setMaxWidth(400);
        burbuja.setStyle(mesMenciona ? """
                -fx-background-color: #fff8e6;
                -fx-background-radius: 16 16 16 4;
                -fx-border-color: #f39c12;
                -fx-border-width: 0 0 0 3;
                -fx-padding: 10 14 10 12;
                """ : """
                -fx-background-color: #f1eef7;
                -fx-background-radius: 16 16 16 4;
                -fx-padding: 10 14;
                """);

        Label horaLbl = new Label(hora);
        horaLbl.setFont(Font.font("Segoe UI", 10));
        horaLbl.setStyle("-fx-text-fill: #b2bec3;");

        VBox columna = new VBox(3, nombreLbl, burbuja, horaLbl);

        HBox fila = new HBox(10, avatar, columna);
        fila.setAlignment(Pos.TOP_LEFT);
        fila.setPadding(new Insets(3, 80, 3, 8));
        return fila;
    }

    /** Construye TextFlow con @menciones resaltadas inline */
    private TextFlow construirTextoConMenciones(String texto) {
        TextFlow flow = new TextFlow();
        flow.setMaxWidth(400);

        java.util.regex.Matcher m =
                java.util.regex.Pattern.compile("(@\\S+)|([^@]+)")
                        .matcher(texto);

        while (m.find()) {
            if (m.group(1) != null) {
                String mencion = m.group(1);
                boolean esMia  = mencion.equals("@" + nombre);
                Label chip = new Label(mencion);
                chip.setFont(Font.font("Segoe UI", FontWeight.BOLD, 12));
                chip.setStyle(esMia ? """
                        -fx-text-fill: white;
                        -fx-background-color: #8e44ad;
                        -fx-background-radius: 4;
                        -fx-padding: 0 4;
                        """ : """
                        -fx-text-fill: #8e44ad;
                        -fx-background-color: #f3eef8;
                        -fx-background-radius: 4;
                        -fx-padding: 0 4;
                        """);
                flow.getChildren().add(chip);
            } else if (m.group(2) != null) {
                Text t = new Text(m.group(2));
                t.setFont(Font.font("Segoe UI", 13));
                t.setFill(Color.web(C_TEXTO));
                flow.getChildren().add(t);
            }
        }
        return flow;
    }

    /* ══════════════════════════════════════════════════════════════════════
       AUTOCOMPLETAR @MENCIÓN (Tab)
    ══════════════════════════════════════════════════════════════════════ */

    private void autocompletarMencion() {
        String texto = campoMensaje.getText();
        int pos = campoMensaje.getCaretPosition();

        int idx = -1;
        char prefijoEncontrado = '@';
        for (int i = pos - 1; i >= 0; i--) {
            char c = texto.charAt(i);
            if (c == '@' || c == '#') { idx = i; prefijoEncontrado = c; break; }
            if (c == ' ') break;
        }
        if (idx == -1) return;

        // ── Copiar a variables final para poder usarlas en la lambda ──
        final int atIdx      = idx;
        final char prefijo   = prefijoEncontrado;
        final String fragmento = texto.substring(atIdx + 1, pos);

        usuariosConectados.stream()
                .filter(u -> !u.equals(nombre)
                        && u.toLowerCase().startsWith(fragmento.toLowerCase()))
                .findFirst()
                .ifPresent(u -> {
                    String nuevo = texto.substring(0, atIdx)
                            + prefijo + u + " "
                            + texto.substring(pos);
                    campoMensaje.setText(nuevo);
                    campoMensaje.positionCaret(atIdx + u.length() + 2);
                });
    }

    /* ══════════════════════════════════════════════════════════════════════
       GESTIÓN DE SESIÓN
    ══════════════════════════════════════════════════════════════════════ */

    private void gestionarNickDuplicado() {
        try { if (socket != null) socket.close(); } catch (IOException ignored) {}

        Platform.runLater(() -> {
            // Ocultar la ventana principal mientras se elige otro nick
            stagePrincipal.hide();

            String nuevo = pedirNombre(stagePrincipal, "Ese nick ya está en uso. Elige otro.");
            if (nuevo == null) { Platform.exit(); return; }

            nombre = nuevo;
            nombreUsuarioHeader.setText(nombre);
            stagePrincipal.setTitle("ChatUp — " + nombre);

            if (!conectar()) {
                mostrarAlerta("No se pudo reconectar.");
                Platform.exit();
                return;
            }

            stagePrincipal.show();
            escucharServidor();
        });
    }

    private void volverAPedirNombre() {
        try {
            if (salida != null) salida.println("*****");
            if (socket != null) socket.close();
        } catch (IOException ignored) {}

        Platform.runLater(() -> {
            stagePrincipal.hide();
            String nuevo = pedirNombre(stagePrincipal, null);
            if (nuevo == null) { Platform.exit(); return; }

            nombre = nuevo;
            vistaActiva = "#general";
            mensajesPorVista.clear();
            misCanales.clear();
            todosCanales.clear();
            misDMs.clear();
            miembrosCanales.clear();
            noLeidos.clear();
            usuariosConectados.clear();
            coloresUsuarios.clear();
            misCanales.add("general");
            todosCanales.add("general");
            mensajesPorVista.put("#general", new ArrayList<>());
            miembrosCanales.put("general", new LinkedHashSet<>());

            nombreUsuarioHeader.setText(nombre);
            stagePrincipal.setTitle("ChatUp — " + nombre);
            areaChat.getChildren().clear();
            while (panelUsuarios.getChildren().size() > 2)
                panelUsuarios.getChildren().remove(2);

            if (!conectar()) {
                mostrarAlerta("No se pudo reconectar.");
                Platform.exit();
                return;
            }
            refrescarSidebar();
            stagePrincipal.show();
            escucharServidor();
        });
    }

    /* ══════════════════════════════════════════════════════════════════════
       DIÁLOGO DE LOGIN
    ══════════════════════════════════════════════════════════════════════ */

    private String pedirNombre(Stage owner, String aviso) {
        Stage dialog = new Stage();
        dialog.initOwner(owner);
        dialog.initModality(Modality.APPLICATION_MODAL);
        dialog.setResizable(false);

        InputStream iconIs = getClass().getResourceAsStream("logo_chatUp.png");
        if (iconIs != null) dialog.getIcons().add(new Image(iconIs));

        ImageView logoGrande = new ImageView();
        InputStream isL = getClass().getResourceAsStream("logo_chatUp.png");
        if (isL != null) logoGrande.setImage(new Image(isL));
        logoGrande.setFitHeight(64);
        logoGrande.setPreserveRatio(true);

        Label titulo = new Label("Bienvenido a ChatUp");
        titulo.setFont(Font.font("Segoe UI", FontWeight.BOLD, 22));
        titulo.setStyle("-fx-text-fill: #2f3640;");

        Label sub = new Label("Introduce tu nombre para entrar");
        sub.setFont(Font.font("Segoe UI", 13));
        sub.setStyle("-fx-text-fill: " + C_MUTED + ";");

        Label lblAviso = new Label(aviso != null ? "⚠  " + aviso : "");
        lblAviso.setStyle("-fx-text-fill: #e74c3c; -fx-font-size: 12;");
        lblAviso.setVisible(aviso != null);
        lblAviso.setManaged(aviso != null);

        Label lblNick = new Label("NICKNAME");
        lblNick.setFont(Font.font("Segoe UI", FontWeight.BOLD, 10));
        lblNick.setStyle("-fx-text-fill: " + C_MUTED + ";");

        TextField campo = new TextField();
        campo.setPromptText("@tu-nombre");
        campo.setPrefHeight(46);
        campo.setFont(Font.font("Segoe UI", 14));
        campo.setStyle("""
                -fx-background-color: #f4f1f8;
                -fx-background-radius: 12;
                -fx-border-radius: 12;
                -fx-border-color: #e8e0f0;
                -fx-border-width: 1.5;
                -fx-padding: 0 14;
                -fx-focus-color: transparent;
                -fx-faint-focus-color: transparent;
                """);

        Button btnEntrar = new Button("Conectar  →");
        btnEntrar.setPrefHeight(46);
        btnEntrar.setMaxWidth(Double.MAX_VALUE);
        btnEntrar.setFont(Font.font("Segoe UI", FontWeight.BOLD, 14));
        btnEntrar.setStyle("""
                -fx-background-color: #8e44ad;
                -fx-text-fill: white;
                -fx-background-radius: 12;
                -fx-cursor: hand;
                """);

        Label lblO = new Label("o continuar como");
        lblO.setFont(Font.font("Segoe UI", 12));
        lblO.setStyle("-fx-text-fill: " + C_MUTED + ";");
        HBox oBox = new HBox(lblO);
        oBox.setAlignment(Pos.CENTER);

        Button btnAnonimo = new Button("👤  Anónimo");
        btnAnonimo.setPrefHeight(42);
        btnAnonimo.setMaxWidth(Double.MAX_VALUE);
        btnAnonimo.setFont(Font.font("Segoe UI", 13));
        btnAnonimo.setStyle("""
                -fx-background-color: transparent;
                -fx-text-fill: #8e44ad;
                -fx-background-radius: 12;
                -fx-border-color: #e8e0f0;
                -fx-border-width: 1.5;
                -fx-cursor: hand;
                """);

        final String[] resultado = {null};
        btnEntrar.setOnAction(e -> {
            if (!campo.getText().isBlank()) {
                resultado[0] = campo.getText().trim();
                dialog.close();
            }
        });
        btnAnonimo.setOnAction(e -> {
            resultado[0] = "Anonimo" + contadorAnonimos++;
            dialog.close();
        });
        campo.setOnAction(e -> btnEntrar.fire());

        VBox form = new VBox(10, lblNick, campo, btnEntrar, oBox, btnAnonimo);
        form.setFillWidth(true);

        VBox tarjeta = new VBox(18, logoGrande, titulo, sub, lblAviso, form);
        tarjeta.setAlignment(Pos.CENTER);
        tarjeta.setPadding(new Insets(36, 32, 32, 32));
        tarjeta.setPrefWidth(380);
        tarjeta.setStyle("""
                -fx-background-color: white;
                -fx-background-radius: 22;
                """);
        tarjeta.setEffect(new DropShadow(28, Color.rgb(142, 68, 173, 0.15)));

        StackPane raiz = new StackPane(tarjeta);
        raiz.setPadding(new Insets(24));
        raiz.setStyle("-fx-background-color: #f4f1f8;");

        dialog.setScene(new Scene(raiz, 440, aviso != null ? 520 : 490));
        dialog.setTitle("ChatUp");
        dialog.centerOnScreen();
        dialog.showAndWait();
        return resultado[0];
    }

    /* ══════════════════════════════════════════════════════════════════════
       UTILIDADES
    ══════════════════════════════════════════════════════════════════════ */

    private StackPane crearAvatar(String user, double radio) {
        Color color = coloresUsuarios.computeIfAbsent(
                user, u -> Color.hsb(Math.random() * 360, 0.55, 0.75));
        Circle c = new Circle(radio, color);
        c.setEffect(new DropShadow(4, Color.rgb(0, 0, 0, 0.15)));
        Label icono = new Label("👤");
        icono.setTextFill(Color.WHITE);
        icono.setFont(Font.font(radio * 0.85));
        return new StackPane(c, icono);
    }

    private String colorToHex(Color c) {
        return String.format("#%02X%02X%02X",
                (int)(c.getRed()   * 255),
                (int)(c.getGreen() * 255),
                (int)(c.getBlue()  * 255));
    }

    private String getMiembrosTexto(String canal) {
        int n = miembrosCanales.getOrDefault(canal, new HashSet<>()).size();
        return n + " " + (n == 1 ? "miembro" : "miembros");
    }

    private void pulirScrollPane(ScrollPane sp) {
        sp.lookupAll(".scroll-bar").forEach(n -> {
            ScrollBar b = (ScrollBar) n;
            b.setStyle("-fx-background-color: transparent;");
            b.setPrefWidth(4); b.setMinWidth(4); b.setMaxWidth(4);
        });
        sp.lookupAll(".track").forEach(t ->
                t.setStyle("-fx-background-color: transparent;"));
        sp.lookupAll(".thumb").forEach(t -> t.setStyle("""
                -fx-background-color: rgba(142,68,173,0.2);
                -fx-background-radius: 6;
                """));
        sp.lookupAll(".increment-button, .decrement-button").forEach(b ->
                b.setStyle("-fx-background-color: transparent; -fx-padding: 0;"));
    }

    private void mostrarAlerta(String msg) {
        Alert a = new Alert(Alert.AlertType.ERROR, msg, ButtonType.OK);
        a.setTitle("ChatUp"); a.setHeaderText(null); a.showAndWait();
    }

    public static void main(String[] args) { launch(args); }
}