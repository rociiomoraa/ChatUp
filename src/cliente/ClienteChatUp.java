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
import javafx.scene.text.Font;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.control.ScrollBar;

import java.io.InputStream;

import java.io.*;
import java.net.Socket;
import java.util.HashMap;
import java.util.Map;

public class ClienteChatUp extends Application {

    private VBox areaChat;
    private TextField campoMensaje;

    private Stage stagePrincipal;
    private Label nombreUsuarioHeader;

    private Socket socket;
    private BufferedReader entrada;
    private PrintWriter salida;

    private VBox panelUsuarios;

    private String nombre;
    private static int contadorAnonimos = 1;
    private final Map<String, Color> coloresUsuarios = new HashMap<>();

    @Override
    public void start(Stage stage) {
        this.stagePrincipal = stage;

        nombre = pedirNombre(stage);
        if (nombre == null) {
            Platform.exit();
            return;
        }
        conectar();


        /* =========================
           ROOT
        ========================= */
        BorderPane root = new BorderPane();
        root.setStyle("-fx-background-color: #e9ecef;");

        /* =========================
           HEADER
        ========================= */
        ImageView logo = new ImageView();
        InputStream is = getClass().getResourceAsStream("logo_chatUp.png");
        if (is != null) {
            logo.setImage(new Image(is));
        }
        logo.setFitHeight(26);
        logo.setPreserveRatio(true);

        Label titulo = new Label("ChatUp");
        titulo.setFont(Font.font("Segoe UI", 18));
        titulo.setStyle("-fx-font-weight: bold;");

        HBox tituloConLogo = new HBox(10, logo, titulo);
        tituloConLogo.setAlignment(Pos.CENTER_LEFT);

        StackPane avatarHeader = crearAvatar(nombre, 14);

        nombreUsuarioHeader = new Label(nombre);
        nombreUsuarioHeader.setFont(Font.font("Segoe UI", 14));
        nombreUsuarioHeader.setStyle("-fx-font-weight: bold;");

        HBox headerDerecha = new HBox(8, avatarHeader, nombreUsuarioHeader);
        headerDerecha.setAlignment(Pos.CENTER_RIGHT);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox header = new HBox(15, tituloConLogo, spacer, headerDerecha);
        header.setPadding(new Insets(14, 22, 14, 22));
        header.setAlignment(Pos.CENTER_LEFT);
        header.setStyle("""
                -fx-background-color: #ffffff;
                -fx-background-radius: 18;
                """);
        header.setEffect(new DropShadow(12, Color.rgb(0, 0, 0, 0.15)));

        BorderPane.setMargin(header, new Insets(15));
        root.setTop(header);

        /* =========================
           PANEL CHATS (IZQUIERDA)
        ========================= */
        VBox panelChats = new VBox(12);
        panelChats.setPadding(new Insets(20));
        panelChats.setPrefWidth(240);
        panelChats.setStyle("""
                -fx-background-color: #ffffff;
                -fx-background-radius: 18;
                """);
        panelChats.setEffect(new DropShadow(12, Color.rgb(0, 0, 0, 0.15)));

        Label lblChats = new Label("Chats");
        lblChats.setFont(Font.font("Segoe UI", 16));
        lblChats.setStyle("-fx-font-weight: bold;");

        panelChats.getChildren().add(lblChats);

        // Chats falsos con mismo tamaño + avatar
        panelChats.getChildren().addAll(
                chatFake("Chat general", true),
                chatFake("Laura", false),
                chatFake("Marcos", false),
                chatFake("Trabajo Servicios", true),
                chatFake("DAM 2º", true)
        );

        /* =========================
           PIZARRA (DERECHA ARRIBA)
        ========================= */
        areaChat = new VBox(12);
        areaChat.setPadding(new Insets(20));

        ScrollPane chatScroll = new ScrollPane(areaChat);
        chatScroll.setFitToWidth(true);
        chatScroll.setStyle("""
                    -fx-background-color: transparent;
                    -fx-background: transparent;
                    -fx-padding: 0;
                """);

        chatScroll.vvalueProperty().bind(areaChat.heightProperty());

        VBox pizarra = new VBox(chatScroll);
        pizarra.setPadding(new Insets(10));
        pizarra.setStyle("""
                -fx-background-color: #ffffff;
                -fx-background-radius: 18;
                """);
        pizarra.setEffect(new DropShadow(12, Color.rgb(0, 0, 0, 0.15)));
        VBox.setVgrow(chatScroll, Priority.ALWAYS);

        /* =========================
           BARRA ESCRIBIR
        ========================= */
        campoMensaje = new TextField();
        campoMensaje.setPromptText("Escribe un mensaje...");
        campoMensaje.setPrefHeight(42);
        HBox.setHgrow(campoMensaje, Priority.ALWAYS);
        campoMensaje.setStyle("""
                    -fx-background-color: white;
                    -fx-background-radius: 18;
                
                    -fx-border-radius: 18;
                    -fx-border-color: #dcdde1;
                    -fx-border-width: 1;
                
                    -fx-focus-color: transparent;
                    -fx-faint-focus-color: transparent;
                
                    -fx-highlight-fill: transparent;
                    -fx-highlight-text-fill: black;
                
                    -fx-padding: 0 14;
                """);

        Button btnEnviar = new Button("Enviar");
        btnEnviar.setPrefHeight(42);
        btnEnviar.setStyle("""
                -fx-background-color: #8e44ad;
                -fx-text-fill: white;
                -fx-background-radius: 12;
                """);

        Button btnSalir = new Button("Salir");
        btnSalir.setPrefHeight(42);
        btnSalir.setStyle("""
                -fx-background-color: #f39c12;
                -fx-text-fill: white;
                -fx-background-radius: 12;
                """);


        btnEnviar.setOnAction(e -> enviarMensaje());
        campoMensaje.setOnAction(e -> enviarMensaje());
        btnSalir.setOnAction(e -> volverAPedirNombre());

        HBox barraEscritura = new HBox(10, campoMensaje, btnEnviar, btnSalir);
        barraEscritura.setPadding(new Insets(14));
        barraEscritura.setAlignment(Pos.CENTER);
        barraEscritura.setStyle("""
                -fx-background-color: #ffffff;
                -fx-background-radius: 18;
                """);
        barraEscritura.setEffect(new DropShadow(12, Color.rgb(0, 0, 0, 0.15)));

        /* =========================
           ZONA DERECHA
        ========================= */
        VBox zonaDerecha = new VBox(12, pizarra, barraEscritura);
        VBox.setVgrow(pizarra, Priority.ALWAYS);

        /* =========================
           PANEL USUARIOS CONECTADOS
        ========================= */
        panelUsuarios = new VBox(12);
        panelUsuarios.setPadding(new Insets(20));
        panelUsuarios.setPrefWidth(220);
        panelUsuarios.setStyle("""
                -fx-background-color: #ffffff;
                -fx-background-radius: 18;
                """);
        panelUsuarios.setEffect(new DropShadow(12, Color.rgb(0, 0, 0, 0.15)));

        Label lblUsuarios = new Label("En línea");
        lblUsuarios.setFont(Font.font("Segoe UI", 16));
        lblUsuarios.setStyle("-fx-font-weight: bold;");

        panelUsuarios.getChildren().add(lblUsuarios);

        /* =========================
           CENTRO
        ========================= */
        HBox centro = new HBox(15, panelChats, zonaDerecha, panelUsuarios);
        centro.setPadding(new Insets(0, 15, 15, 15));
        HBox.setHgrow(zonaDerecha, Priority.ALWAYS);

        root.setCenter(centro);

        /* =========================
           STAGE
        ========================= */
        stage.setTitle("ChatUp — " + nombre);
        stage.setScene(new Scene(root, 1000, 620));

        stage.getIcons().add(
                new javafx.scene.image.Image(
                        getClass().getResourceAsStream("logo_chatUp.png")
                )
        );

        stage.show();

        Platform.runLater(() -> {

            chatScroll.lookupAll(".scroll-bar").forEach(node -> {
                ScrollBar bar = (ScrollBar) node;

                bar.setStyle("""
                            -fx-background-color: transparent;
                        """);

                bar.setPrefWidth(6);
                bar.setMinWidth(6);
                bar.setMaxWidth(6);
            });

            chatScroll.lookupAll(".track").forEach(track -> {
                track.setStyle("""
                            -fx-background-color: transparent;
                        """);
            });

            chatScroll.lookupAll(".thumb").forEach(thumb -> {
                thumb.setStyle("""
                            -fx-background-color: rgba(0, 0, 0, 0.25);
                            -fx-background-radius: 6;
                        """);
            });

            chatScroll.lookupAll(".increment-button, .decrement-button").forEach(btn -> {
                btn.setStyle("""
                            -fx-background-color: transparent;
                            -fx-padding: 0;
                        """);
            });
        });


        escucharServidor();
    }

    /* =========================
       CHAT FAKE CON AVATAR
    ========================= */
    private HBox chatFake(String nombreChat, boolean esGrupo) {

        Color colorAvatar = esGrupo
                ? Color.web("#8e44ad")   // morado logo (grupos)
                : Color.web("#f39c12");  // naranja logo (privados)

        Circle circulo = new Circle(16, colorAvatar);
        Label icono = new Label(esGrupo ? "👥" : "👤");
        icono.setTextFill(Color.WHITE);
        icono.setFont(Font.font(12));

        StackPane avatar = new StackPane(circulo, icono);

        Label nombre = new Label(nombreChat);
        nombre.setFont(Font.font("Segoe UI", 13));
        nombre.setStyle("-fx-text-fill: #2f3640;");

        HBox contenedor = new HBox(10, avatar, nombre);
        contenedor.setAlignment(Pos.CENTER_LEFT);
        contenedor.setPadding(new Insets(10));
        contenedor.setPrefHeight(48);
        contenedor.setPrefWidth(190);
        contenedor.setStyle("""
                -fx-background-color: #f1f2f6;
                -fx-background-radius: 12;
                """);

        return contenedor;
    }

    /* =========================
       AVATAR MENSAJES
    ========================= */
    private StackPane crearAvatar(String user, double radio) {
        Color color = coloresUsuarios.computeIfAbsent(
                user,
                u -> Color.hsb(Math.random() * 360, 0.6, 0.8)
        );

        Circle c = new Circle(radio, color);
        Label icono = new Label("👤");
        icono.setTextFill(Color.WHITE);
        icono.setFont(Font.font(13));

        return new StackPane(c, icono);
    }

    /* =========================
       RESTO
    ========================= */
    private String pedirNombre(Stage owner) {
        Stage dialog = new Stage();
        dialog.initOwner(owner);
        dialog.initModality(Modality.APPLICATION_MODAL);
        dialog.setResizable(false);

        dialog.getIcons().add(
                new Image(getClass().getResourceAsStream("logo_chatUp.png"))
        );

        Label titulo = new Label("Bienvenido a ChatUp");
        titulo.setFont(Font.font("Segoe UI", 20));
        titulo.setStyle("""
                -fx-font-weight: bold;
                -fx-text-fill: #2f3640;
                """);

        Label subtitulo = new Label("Introduce tu nombre o entra como anónimo");
        subtitulo.setFont(Font.font("Segoe UI", 13));
        subtitulo.setStyle("-fx-text-fill: #636e72;");

        TextField campo = new TextField();
        campo.setPromptText("Tu nombre...");
        campo.setPrefHeight(44);
        campo.setFont(Font.font("Segoe UI", 14));
        campo.setStyle("""
                -fx-background-radius: 18;
                -fx-border-radius: 18;
                -fx-border-color: #dcdde1;
                -fx-padding: 0 14;
                """);

        Button btnEntrar = new Button("Entrar");
        btnEntrar.setPrefHeight(44);
        btnEntrar.setMaxWidth(Double.MAX_VALUE);
        btnEntrar.setFont(Font.font("Segoe UI", 14));
        btnEntrar.setStyle("""
                -fx-background-color: #8e44ad;
                -fx-text-fill: white;
                -fx-background-radius: 18;
                """);

        Button btnAnonimo = new Button("Entrar como anónimo");
        btnAnonimo.setPrefHeight(44);
        btnAnonimo.setMaxWidth(Double.MAX_VALUE);
        btnAnonimo.setFont(Font.font("Segoe UI", 14));
        btnAnonimo.setStyle("""
                -fx-background-color: #f39c12;
                -fx-text-fill: white;
                -fx-background-radius: 18;
                """);

        final String[] nombreFinal = new String[1];

        btnEntrar.setOnAction(e -> {
            if (!campo.getText().isBlank()) {
                nombreFinal[0] = campo.getText().trim();
                dialog.close();
            }
        });

        btnAnonimo.setOnAction(e -> {
            nombreFinal[0] = "Anonimo" + contadorAnonimos++;
            dialog.close();
        });

        campo.setOnAction(e -> btnEntrar.fire());

        VBox tarjeta = new VBox(
                14,
                titulo,
                subtitulo,
                campo,
                btnEntrar,
                btnAnonimo
        );

        tarjeta.setAlignment(Pos.CENTER);
        tarjeta.setPadding(new Insets(26));
        tarjeta.setPrefWidth(340);
        tarjeta.setStyle("""
                -fx-background-color: white;
                -fx-background-radius: 20;
                """);
        tarjeta.setEffect(new DropShadow(20, Color.rgb(0, 0, 0, 0.15)));

        StackPane root = new StackPane(tarjeta);
        root.setPadding(new Insets(20));
        root.setStyle("-fx-background-color: #f1f2f6;");

        Scene scene = new Scene(root, 420, 320);
        dialog.setScene(scene);
        dialog.setTitle("ChatUp");

        dialog.centerOnScreen();
        dialog.showAndWait();

        return nombreFinal[0];
    }

    private void conectar() {
        try {
            socket = new Socket("127.0.0.1", 5000);
            entrada = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            salida = new PrintWriter(socket.getOutputStream(), true);
            salida.println("NOMBRE:" + nombre);
        } catch (IOException e) {
            mostrarMensajeSistema("No se pudo conectar al servidor");
        }
    }

    private void actualizarUsuariosConectados(String usuario, boolean conectado) {
        Platform.runLater(() -> {
            if (conectado) {

                // si ya existe, no lo añadimos
                if (panelUsuarios.lookup("#user-" + usuario) != null) return;

                StackPane avatar = crearAvatar(usuario, 14);

                Label nombreLbl = new Label(usuario);
                nombreLbl.setFont(Font.font("Segoe UI", 13));
                nombreLbl.setStyle("-fx-text-fill: #2f3640;");

                HBox fila = new HBox(10, avatar, nombreLbl);
                fila.setAlignment(Pos.CENTER_LEFT);

                fila.setId("user-" + usuario);
                panelUsuarios.getChildren().add(fila);

            } else {
                panelUsuarios.getChildren().removeIf(
                        n -> ("user-" + usuario).equals(n.getId())
                );
            }
        });
    }


    private void enviarMensaje() {
        if (salida == null) return;

        String texto = campoMensaje.getText().trim();

        if (texto.equals("*****")) {
            volverAPedirNombre();
            return;
        }

        if (!texto.isEmpty()) {
            salida.println(texto);
            campoMensaje.clear();
        }
    }


    private void escucharServidor() {
        if (entrada == null) return;

        Thread hilo = new Thread(() -> {
            try {
                String linea;
                while ((linea = entrada.readLine()) != null) {

                    if (linea.startsWith("USERS:")) {
                        String lista = linea.substring(6);
                        if (!lista.isBlank()) {
                            for (String user : lista.split(",")) {
                                actualizarUsuariosConectados(user.trim(), true);
                            }
                        }
                    } else if (linea.startsWith("JOIN:")) {
                        String user = linea.substring(5).trim();
                        actualizarUsuariosConectados(user, true);
                        Platform.runLater(() ->
                                mostrarMensajeSistema(user + " se ha conectado")
                        );
                    } else if (linea.startsWith("LEAVE:")) {
                        String user = linea.substring(6).trim();
                        actualizarUsuariosConectados(user, false);
                        Platform.runLater(() ->
                                mostrarMensajeSistema(user + " se ha desconectado")
                        );
                    } else if (linea.startsWith("MSG:")) {
                        String contenido = linea.substring(4);
                        String[] partes = contenido.split(":", 2);
                        if (partes.length == 2) {
                            String user = partes[0].trim();
                            String msg = partes[1].trim();
                            Platform.runLater(() ->
                                    mostrarMensaje(user, msg)
                            );
                        }
                    }
                }
            } catch (IOException ignored) {
            }
        });

        hilo.setDaemon(true);
        hilo.start();
    }

    private void mostrarMensaje(String user, String msg) {
        StackPane avatar = crearAvatar(user, 18);

        Label nombreLbl = new Label(user);
        nombreLbl.setFont(Font.font("Segoe UI", 12));
        nombreLbl.setStyle("""
                -fx-font-weight: bold;
                -fx-text-fill: #2f3640;
                """);

        Label mensajeLbl = new Label(msg);
        mensajeLbl.setWrapText(true);
        mensajeLbl.setStyle("-fx-text-fill: #353b48;");

        VBox texto = new VBox(2, nombreLbl, mensajeLbl);
        HBox fila = new HBox(10, avatar, texto);

        areaChat.getChildren().add(fila);
    }

    private void mostrarMensajeSistema(String texto) {
        Label l = new Label(texto);
        l.setStyle("-fx-text-fill: #7f8c8d; -fx-font-style: italic;");
        HBox box = new HBox(l);
        box.setAlignment(Pos.CENTER);
        box.setPadding(new Insets(8));
        areaChat.getChildren().add(box);
    }

    private void volverAPedirNombre() {

        try {
            if (salida != null) salida.println("*****");
            if (socket != null) socket.close();
        } catch (IOException ignored) {}

        Platform.runLater(() -> {

            stagePrincipal.hide();

            String nuevoNombre = pedirNombre(stagePrincipal);

            if (nuevoNombre == null) {
                Platform.exit();
                return;
            }

            nombre = nuevoNombre;

            nombreUsuarioHeader.setText(nombre);
            stagePrincipal.setTitle("ChatUp — " + nombre);


            areaChat.getChildren().clear();
            panelUsuarios.getChildren().removeIf(n -> n.getId() != null);
            coloresUsuarios.clear();

            campoMensaje.clear();

            conectar();
            stagePrincipal.show();
        });
    }

    public static void main(String[] args) {
        launch(args);
    }
}
