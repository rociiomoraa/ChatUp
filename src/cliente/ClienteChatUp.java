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

    // Contenedor vertical donde se irán añadiendo los mensajes del chat
    private VBox areaChat;

    // Campo de texto donde el usuario escribe los mensajes
    private TextField campoMensaje;

    // Referencia al Stage principal para poder ocultarlo y mostrarlo al cerrar sesión
    private Stage stagePrincipal;

    // Label del header que muestra el nombre del usuario conectado
    // Se guarda como atributo para poder actualizarlo al cambiar de usuario
    private Label nombreUsuarioHeader;

    // Socket de conexión con el servidor
    private Socket socket;

    // Flujo de entrada para recibir mensajes del servidor
    private BufferedReader entrada;

    // Flujo de salida para enviar mensajes al servidor
    private PrintWriter salida;

    // Panel lateral donde se muestran los usuarios conectados
    private VBox panelUsuarios;

    // Nombre del usuario actual
    private String nombre;

    // Contador para generar nombres únicos de usuarios anónimos
    private static int contadorAnonimos = 1;

    // Mapa que asocia cada usuario con un color para su avatar
    private final Map<String, Color> coloresUsuarios = new HashMap<>();

    @Override
    public void start(Stage stage) {

        // Guardo el Stage principal para poder reutilizarlo al cerrar sesión
        this.stagePrincipal = stage;

        // Se solicita el nombre del usuario antes de iniciar el chat
        nombre = pedirNombre(stage);

        // Si el usuario cancela el diálogo, se cierra la aplicación
        if (nombre == null) {
            Platform.exit();
            return;
        }

        // Se establece la conexión con el servidor
        conectar();

        /* =========================
           ROOT
        ========================= */

        // BorderPane como contenedor raíz para estructurar la interfaz
        BorderPane root = new BorderPane();

        // Color de fondo general de la aplicación
        root.setStyle("-fx-background-color: #e9ecef;");

        /* =========================
           HEADER
        ========================= */

        // Imagen del logo de la aplicación
        ImageView logo = new ImageView();

        // Se carga el logo desde los recursos
        InputStream is = getClass().getResourceAsStream("logo_chatUp.png");
        if (is != null) {
            logo.setImage(new Image(is));
        }

        // Ajuste del tamaño del logo manteniendo la proporción
        logo.setFitHeight(26);
        logo.setPreserveRatio(true);

        // Título textual de la aplicación
        Label titulo = new Label("ChatUp");
        titulo.setFont(Font.font("Segoe UI", 18));
        titulo.setStyle("-fx-font-weight: bold;");

        // Contenedor horizontal para el logo y el título
        HBox tituloConLogo = new HBox(10, logo, titulo);
        tituloConLogo.setAlignment(Pos.CENTER_LEFT);

        // Avatar del usuario en el header
        StackPane avatarHeader = crearAvatar(nombre, 14);

        // Label que muestra el nombre del usuario en el header
        nombreUsuarioHeader = new Label(nombre);
        nombreUsuarioHeader.setFont(Font.font("Segoe UI", 14));
        nombreUsuarioHeader.setStyle("-fx-font-weight: bold;");

        // Contenedor del avatar y el nombre del usuario (lado derecho del header)
        HBox headerDerecha = new HBox(8, avatarHeader, nombreUsuarioHeader);
        headerDerecha.setAlignment(Pos.CENTER_RIGHT);

        // Espaciador para separar la parte izquierda y derecha del header
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        // Header completo con título a la izquierda y usuario a la derecha
        HBox header = new HBox(15, tituloConLogo, spacer, headerDerecha);
        header.setPadding(new Insets(14, 22, 14, 22));
        header.setAlignment(Pos.CENTER_LEFT);

        // Estilo visual del header
        header.setStyle("""
                -fx-background-color: #ffffff;
                -fx-background-radius: 18;
                """);

        // Sombra para dar efecto de tarjeta elevada
        header.setEffect(new DropShadow(12, Color.rgb(0, 0, 0, 0.15)));

        // Margen exterior del header dentro del BorderPane
        BorderPane.setMargin(header, new Insets(15));

        // Se coloca el header en la parte superior
        root.setTop(header);

        /* =========================
           PANEL CHATS
        ========================= */

        // Panel lateral izquierdo que simula la lista de chats
        VBox panelChats = new VBox(12);
        panelChats.setPadding(new Insets(20));
        panelChats.setPrefWidth(240);

        // Estilo visual del panel
        panelChats.setStyle("""
                -fx-background-color: #ffffff;
                -fx-background-radius: 18;
                """);

        panelChats.setEffect(new DropShadow(12, Color.rgb(0, 0, 0, 0.15)));

        // Título del panel de chats
        Label lblChats = new Label("Chats");
        lblChats.setFont(Font.font("Segoe UI", 16));
        lblChats.setStyle("-fx-font-weight: bold;");

        panelChats.getChildren().add(lblChats);

        // Chats de ejemplo para completar el diseño visual
        panelChats.getChildren().addAll(
                chatFake("Chat general", true),
                chatFake("Laura", false),
                chatFake("Marcos", false),
                chatFake("Trabajo Servicios", true),
                chatFake("DAM 2º", true)
        );

        /* =========================
           PIZARRA
        ========================= */

        // Contenedor donde se muestran los mensajes del chat
        areaChat = new VBox(12);
        areaChat.setPadding(new Insets(20));

        // ScrollPane para permitir desplazamiento vertical
        ScrollPane chatScroll = new ScrollPane(areaChat);
        chatScroll.setFitToWidth(true);

        // Eliminación de fondos por defecto para integrar el diseño
        chatScroll.setStyle("""
                    -fx-background-color: transparent;
                    -fx-background: transparent;
                    -fx-padding: 0;
                """);

        // Auto-scroll al final cuando se añaden nuevos mensajes
        chatScroll.vvalueProperty().bind(areaChat.heightProperty());

        // Contenedor visual de la pizarra del chat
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

        // Campo donde el usuario escribe los mensajes
        campoMensaje = new TextField();
        campoMensaje.setPromptText("Escribe un mensaje...");
        campoMensaje.setPrefHeight(42);

        // El campo ocupa todo el ancho disponible
        HBox.setHgrow(campoMensaje, Priority.ALWAYS);

        // Estilo personalizado del campo de texto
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

        // Botón para enviar el mensaje
        Button btnEnviar = new Button("Enviar");
        btnEnviar.setPrefHeight(42);
        btnEnviar.setStyle("""
                -fx-background-color: #8e44ad;
                -fx-text-fill: white;
                -fx-background-radius: 12;
                """);

        // Botón para salir del chat (cerrar sesión)
        Button btnSalir = new Button("Salir");
        btnSalir.setPrefHeight(42);
        btnSalir.setStyle("""
                -fx-background-color: #f39c12;
                -fx-text-fill: white;
                -fx-background-radius: 12;
                """);

        // Evento de envío al pulsar el botón
        btnEnviar.setOnAction(e -> enviarMensaje());

        // Permite enviar el mensaje pulsando Enter
        campoMensaje.setOnAction(e -> enviarMensaje());

        // Cierra la sesión y vuelve a pedir nombre
        btnSalir.setOnAction(e -> volverAPedirNombre());

        // Contenedor de la barra de escritura
        HBox barraEscritura = new HBox(10, campoMensaje, btnEnviar, btnSalir);
        barraEscritura.setPadding(new Insets(14));
        barraEscritura.setAlignment(Pos.CENTER);

        // Estilo visual de la barra inferior
        barraEscritura.setStyle("""
                -fx-background-color: #ffffff;
                -fx-background-radius: 18;
                """);

        barraEscritura.setEffect(new DropShadow(12, Color.rgb(0, 0, 0, 0.15)));

       /* =========================
   ZONA DERECHA
========================= */

// Contenedor vertical que agrupa la pizarra del chat y la barra de escritura
// Representa la parte principal de interacción del usuario
        VBox zonaDerecha = new VBox(12, pizarra, barraEscritura);

// La pizarra ocupa todo el espacio vertical disponible,
// mientras que la barra de escritura mantiene su tamaño fijo
        VBox.setVgrow(pizarra, Priority.ALWAYS);

/* =========================
   PANEL USUARIOS CONECTADOS
========================= */

// Panel lateral derecho que muestra los usuarios conectados al chat
        panelUsuarios = new VBox(12);
        panelUsuarios.setPadding(new Insets(20));
        panelUsuarios.setPrefWidth(220);

// Estilo visual del panel de usuarios
        panelUsuarios.setStyle("""
        -fx-background-color: #ffffff;
        -fx-background-radius: 18;
        """);

// Sombra para mantener coherencia visual con el resto de paneles
        panelUsuarios.setEffect(new DropShadow(12, Color.rgb(0, 0, 0, 0.15)));

// Título del panel de usuarios conectados
        Label lblUsuarios = new Label("En línea");
        lblUsuarios.setFont(Font.font("Segoe UI", 16));
        lblUsuarios.setStyle("-fx-font-weight: bold;");

// Se añade el título al panel
        panelUsuarios.getChildren().add(lblUsuarios);

/* =========================
   CENTRO
========================= */

// Contenedor central que agrupa:
// - panel de chats (izquierda)
// - zona principal de chat (centro)
// - panel de usuarios (derecha)
        HBox centro = new HBox(15, panelChats, zonaDerecha, panelUsuarios);

// Márgenes exteriores del contenido central
        centro.setPadding(new Insets(0, 15, 15, 15));

// La zona derecha (chat) se expande para ocupar el espacio sobrante
        HBox.setHgrow(zonaDerecha, Priority.ALWAYS);

// Se coloca el contenedor central en el centro del BorderPane
        root.setCenter(centro);

/* =========================
   STAGE
========================= */

// Título de la ventana que incluye el nombre del usuario actual
        stage.setTitle("ChatUp — " + nombre);

// Se asigna la escena principal con un tamaño inicial
        stage.setScene(new Scene(root, 1000, 620));

// Icono de la ventana de la aplicación
        stage.getIcons().add(
                new javafx.scene.image.Image(
                        getClass().getResourceAsStream("logo_chatUp.png")
                )
        );

// Se muestra la ventana principal
        stage.show();

// Ajustes visuales del ScrollPane ejecutados cuando la escena ya está cargada
        Platform.runLater(() -> {

            // Personalización de la barra de scroll
            chatScroll.lookupAll(".scroll-bar").forEach(node -> {
                ScrollBar bar = (ScrollBar) node;

                bar.setStyle("""
                    -fx-background-color: transparent;
                """);

                // Barra de scroll más fina
                bar.setPrefWidth(6);
                bar.setMinWidth(6);
                bar.setMaxWidth(6);
            });

            // Eliminación del fondo del track
            chatScroll.lookupAll(".track").forEach(track -> {
                track.setStyle("""
                    -fx-background-color: transparent;
                """);
            });

            // Estilo del thumb (parte móvil de la barra)
            chatScroll.lookupAll(".thumb").forEach(thumb -> {
                thumb.setStyle("""
                    -fx-background-color: rgba(0, 0, 0, 0.25);
                    -fx-background-radius: 6;
                """);
            });

            // Ocultar botones de incremento y decremento
            chatScroll.lookupAll(".increment-button, .decrement-button").forEach(btn -> {
                btn.setStyle("""
                    -fx-background-color: transparent;
                    -fx-padding: 0;
                """);
            });
        });

// Se inicia el hilo que escucha los mensajes del servidor
        escucharServidor();
    }

/* =========================
   CHAT FAKE CON AVATAR
========================= */

    // Método auxiliar que crea chats de ejemplo para el panel izquierdo
// Se utiliza únicamente con fines visuales
    private HBox chatFake(String nombreChat, boolean esGrupo) {

        // Color del avatar según si es un chat de grupo o privado
        Color colorAvatar = esGrupo
                ? Color.web("#8e44ad")   // morado para grupos
                : Color.web("#f39c12");  // naranja para privados

        // Círculo base del avatar
        Circle circulo = new Circle(16, colorAvatar);

        // Icono diferente según tipo de chat
        Label icono = new Label(esGrupo ? "👥" : "👤");
        icono.setTextFill(Color.WHITE);
        icono.setFont(Font.font(12));

        // Avatar compuesto por círculo + icono
        StackPane avatar = new StackPane(circulo, icono);

        // Nombre del chat
        Label nombre = new Label(nombreChat);
        nombre.setFont(Font.font("Segoe UI", 13));
        nombre.setStyle("-fx-text-fill: #2f3640;");

        // Contenedor del chat fake
        HBox contenedor = new HBox(10, avatar, nombre);
        contenedor.setAlignment(Pos.CENTER_LEFT);
        contenedor.setPadding(new Insets(10));
        contenedor.setPrefHeight(48);
        contenedor.setPrefWidth(190);

        // Estilo visual del chat
        contenedor.setStyle("""
            -fx-background-color: #f1f2f6;
            -fx-background-radius: 12;
            """);

        return contenedor;
    }

/* =========================
   AVATAR MENSAJES
========================= */

    // Crea un avatar para los mensajes del chat
// A cada usuario se le asigna un color aleatorio persistente
    private StackPane crearAvatar(String user, double radio) {

        // Si el usuario no tiene color asignado, se le genera uno
        Color color = coloresUsuarios.computeIfAbsent(
                user,
                u -> Color.hsb(Math.random() * 360, 0.6, 0.8)
        );

        // Círculo base del avatar
        Circle c = new Circle(radio, color);

        // Icono del avatar
        Label icono = new Label("👤");
        icono.setTextFill(Color.WHITE);
        icono.setFont(Font.font(13));

        return new StackPane(c, icono);
    }

/* =========================
   RESTO
========================= */

    // Diálogo modal que solicita el nombre del usuario antes de entrar al chat
    private String pedirNombre(Stage owner) {

        // Nueva ventana modal asociada al Stage principal
        Stage dialog = new Stage();
        dialog.initOwner(owner);
        dialog.initModality(Modality.APPLICATION_MODAL);
        dialog.setResizable(false);

        // Icono del diálogo
        dialog.getIcons().add(
                new Image(getClass().getResourceAsStream("logo_chatUp.png"))
        );

        // Título principal del diálogo
        Label titulo = new Label("Bienvenido a ChatUp");
        titulo.setFont(Font.font("Segoe UI", 20));
        titulo.setStyle("""
            -fx-font-weight: bold;
            -fx-text-fill: #2f3640;
            """);

        // Texto explicativo
        Label subtitulo = new Label("Introduce tu nombre o entra como anónimo");
        subtitulo.setFont(Font.font("Segoe UI", 13));
        subtitulo.setStyle("-fx-text-fill: #636e72;");

        // Campo de texto para el nombre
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

        // Botón para entrar con nombre personalizado
        Button btnEntrar = new Button("Entrar");
        btnEntrar.setPrefHeight(44);
        btnEntrar.setMaxWidth(Double.MAX_VALUE);
        btnEntrar.setFont(Font.font("Segoe UI", 14));
        btnEntrar.setStyle("""
            -fx-background-color: #8e44ad;
            -fx-text-fill: white;
            -fx-background-radius: 18;
            """);

        // Botón para entrar como anónimo
        Button btnAnonimo = new Button("Entrar como anónimo");
        btnAnonimo.setPrefHeight(44);
        btnAnonimo.setMaxWidth(Double.MAX_VALUE);
        btnAnonimo.setFont(Font.font("Segoe UI", 14));
        btnAnonimo.setStyle("""
            -fx-background-color: #f39c12;
            -fx-text-fill: white;
            -fx-background-radius: 18;
            """);

        // Array para poder devolver el nombre desde las lambdas
        final String[] nombreFinal = new String[1];

        // Acción del botón Entrar
        btnEntrar.setOnAction(e -> {
            if (!campo.getText().isBlank()) {
                nombreFinal[0] = campo.getText().trim();
                dialog.close();
            }
        });

        // Acción del botón Anónimo
        btnAnonimo.setOnAction(e -> {
            nombreFinal[0] = "Anonimo" + contadorAnonimos++;
            dialog.close();
        });

        // Permite enviar con Enter
        campo.setOnAction(e -> btnEntrar.fire());

        // Tarjeta central del diálogo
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

        // Fondo del diálogo
        StackPane root = new StackPane(tarjeta);
        root.setPadding(new Insets(20));
        root.setStyle("-fx-background-color: #f1f2f6;");

        // Escena del diálogo
        Scene scene = new Scene(root, 420, 320);
        dialog.setScene(scene);
        dialog.setTitle("ChatUp");

        // Centrar y mostrar el diálogo
        dialog.centerOnScreen();
        dialog.showAndWait();

        // Se devuelve el nombre elegido (o null si se cierra)
        return nombreFinal[0];
    }

    // Establece la conexión con el servidor de chat
    private void conectar() {
        try {
            // Se crea el socket indicando la IP del servidor y el puerto
            socket = new Socket("127.0.0.1", 5000);

            // Flujo de entrada para recibir mensajes del servidor
            entrada = new BufferedReader(new InputStreamReader(socket.getInputStream()));

            // Flujo de salida para enviar mensajes al servidor (autoFlush activado)
            salida = new PrintWriter(socket.getOutputStream(), true);

            // Se envía al servidor el nombre del usuario al conectarse
            salida.println("NOMBRE:" + nombre);

        } catch (IOException e) {
            // Si ocurre un error al conectar, se muestra un mensaje del sistema
            mostrarMensajeSistema("No se pudo conectar al servidor");
        }
    }

    // Actualiza visualmente la lista de usuarios conectados
    private void actualizarUsuariosConectados(String usuario, boolean conectado) {
        // Se asegura que las modificaciones de la interfaz se realicen en el hilo de JavaFX
        Platform.runLater(() -> {
            if (conectado) {

                // Si el usuario ya está en el panel, no se añade de nuevo
                if (panelUsuarios.lookup("#user-" + usuario) != null) return;

                // Se crea el avatar del usuario
                StackPane avatar = crearAvatar(usuario, 14);

                // Label que muestra el nombre del usuario
                Label nombreLbl = new Label(usuario);
                nombreLbl.setFont(Font.font("Segoe UI", 13));
                nombreLbl.setStyle("-fx-text-fill: #2f3640;");

                // Fila que agrupa avatar y nombre
                HBox fila = new HBox(10, avatar, nombreLbl);
                fila.setAlignment(Pos.CENTER_LEFT);

                // Se asigna un id único para poder eliminarlo al desconectarse
                fila.setId("user-" + usuario);

                // Se añade el usuario al panel de usuarios conectados
                panelUsuarios.getChildren().add(fila);

            } else {
                // Si el usuario se desconecta, se elimina su fila del panel
                panelUsuarios.getChildren().removeIf(
                        n -> ("user-" + usuario).equals(n.getId())
                );
            }
        });
    }


    // Envía el mensaje escrito por el usuario al servidor
    private void enviarMensaje() {
        // Si no hay conexión activa, no se envía nada
        if (salida == null) return;

        // Se obtiene el texto introducido en el campo de escritura
        String texto = campoMensaje.getText().trim();

        // Comando especial para cerrar sesión y volver a pedir nombre
        if (texto.equals("*****")) {
            volverAPedirNombre();
            return;
        }

        // Si el mensaje no está vacío, se envía al servidor
        if (!texto.isEmpty()) {
            salida.println(texto);

            // Se limpia el campo de texto tras enviar el mensaje
            campoMensaje.clear();
        }
    }


    // Hilo encargado de escuchar continuamente los mensajes del servidor
    private void escucharServidor() {
        // Si no hay flujo de entrada, no se inicia el hilo
        if (entrada == null) return;

        Thread hilo = new Thread(() -> {
            try {
                String linea;

                // Se leen mensajes del servidor mientras la conexión esté activa
                while ((linea = entrada.readLine()) != null) {

                    // Mensaje con la lista de usuarios conectados
                    if (linea.startsWith("USERS:")) {
                        String lista = linea.substring(6);
                        if (!lista.isBlank()) {
                            for (String user : lista.split(",")) {
                                actualizarUsuariosConectados(user.trim(), true);
                            }
                        }

                        // Aviso de que un usuario se ha conectado
                    } else if (linea.startsWith("JOIN:")) {
                        String user = linea.substring(5).trim();
                        actualizarUsuariosConectados(user, true);
                        Platform.runLater(() ->
                                mostrarMensajeSistema(user + " se ha conectado")
                        );

                        // Aviso de que un usuario se ha desconectado
                    } else if (linea.startsWith("LEAVE:")) {
                        String user = linea.substring(6).trim();
                        actualizarUsuariosConectados(user, false);
                        Platform.runLater(() ->
                                mostrarMensajeSistema(user + " se ha desconectado")
                        );

                        // Mensaje normal enviado por un usuario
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
                // Si se pierde la conexión, el hilo termina silenciosamente
            }
        });

        // Se marca el hilo como daemon para no bloquear el cierre de la aplicación
        hilo.setDaemon(true);
        hilo.start();
    }

    // Muestra un mensaje normal enviado por un usuario en el área de chat
    private void mostrarMensaje(String user, String msg) {

        // Se crea el avatar del usuario que envía el mensaje
        StackPane avatar = crearAvatar(user, 18);

        // Label con el nombre del usuario
        Label nombreLbl = new Label(user);
        nombreLbl.setFont(Font.font("Segoe UI", 12));
        nombreLbl.setStyle("""
                -fx-font-weight: bold;
                -fx-text-fill: #2f3640;
                """);

        // Label con el contenido del mensaje
        Label mensajeLbl = new Label(msg);

        // Permite que el texto del mensaje se ajuste en varias líneas
        mensajeLbl.setWrapText(true);
        mensajeLbl.setStyle("-fx-text-fill: #353b48;");

        // Contenedor vertical que agrupa nombre y mensaje
        VBox texto = new VBox(2, nombreLbl, mensajeLbl);

        // Fila completa del mensaje (avatar + texto)
        HBox fila = new HBox(10, avatar, texto);

        // Se añade el mensaje al área del chat
        areaChat.getChildren().add(fila);
    }

    // Muestra mensajes del sistema (conexiones, desconexiones, avisos)
    private void mostrarMensajeSistema(String texto) {

        // Label con estilo diferenciado para mensajes del sistema
        Label l = new Label(texto);
        l.setStyle("-fx-text-fill: #7f8c8d; -fx-font-style: italic;");

        // Contenedor centrado para el mensaje del sistema
        HBox box = new HBox(l);
        box.setAlignment(Pos.CENTER);
        box.setPadding(new Insets(8));

        // Se añade el mensaje al área del chat
        areaChat.getChildren().add(box);
    }

    // Cierra la sesión actual y vuelve a mostrar el diálogo de inicio de sesión
    private void volverAPedirNombre() {

        try {
            // Se notifica al servidor la salida del usuario
            if (salida != null) salida.println("*****");

            // Se cierra el socket de conexión
            if (socket != null) socket.close();
        } catch (IOException ignored) {}

        Platform.runLater(() -> {

            // Se oculta la ventana principal del chat
            stagePrincipal.hide();

            // Se vuelve a pedir el nombre del usuario
            String nuevoNombre = pedirNombre(stagePrincipal);

            // Si el usuario cancela el diálogo, se cierra la aplicación
            if (nuevoNombre == null) {
                Platform.exit();
                return;
            }

            // Se actualiza el nombre del usuario actual
            nombre = nuevoNombre;

            // Se actualiza el nombre mostrado en el header
            nombreUsuarioHeader.setText(nombre);

            // Se actualiza el título de la ventana
            stagePrincipal.setTitle("ChatUp — " + nombre);

            // Se limpia el área de mensajes del chat
            areaChat.getChildren().clear();

            // Se eliminan los usuarios conectados del panel
            panelUsuarios.getChildren().removeIf(n -> n.getId() != null);

            // Se reinician los colores asociados a los usuarios
            coloresUsuarios.clear();

            // Se limpia el campo de escritura
            campoMensaje.clear();

            // Se vuelve a establecer la conexión con el servidor
            conectar();

            // Se vuelve a mostrar la ventana principal
            stagePrincipal.show();
        });
    }

    // Método principal que lanza la aplicación JavaFX
    public static void main(String[] args) {

        // Inicia el ciclo de vida de la aplicación JavaFX
        launch(args);
    }
}

