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
import javafx.scene.text.Font;
import javafx.stage.Stage;

import java.io.InputStream;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * Ventana principal del servidor de ChatUp.
 * Se encarga únicamente de:
 *  - Mostrar el estado del servidor
 *  - Iniciar la escucha de conexiones
 *  - Mostrar un registro de actividad
 *
 * La lógica de red se delega en HiloServidorChatUp e InfoHilos.
 */
public class ServidorChatUp extends Application {

    private TextArea areaLog;     // Área donde se muestra el log del servidor
    private Button btnIniciar;    // Botón para iniciar el servidor
    private boolean enMarcha = false;

    private static final int PUERTO = 5000;
    private static final int MAX_CLIENTES = 4;

    private InfoHilos infoh;      // Estado compartido del servidor

    @Override
    public void start(Stage stage) {

        /* =========================
           CABECERA (LOGO + TÍTULO)
        ========================= */

        // Logo de la aplicación
        ImageView logo = new ImageView();
        InputStream is = getClass().getResourceAsStream("logo_chatUp.png");
        if (is != null) {
            logo.setImage(new Image(is));
        }
        logo.setFitHeight(26);
        logo.setPreserveRatio(true);

        // Título principal
        Label titulo = new Label("ChatUp · Servidor");
        titulo.setFont(Font.font("Segoe UI", 18));
        titulo.setStyle("""
                -fx-font-weight: bold;
                -fx-text-fill: #2f3640;
                """);

        // Logo + título alineados horizontalmente
        HBox tituloConLogo = new HBox(10, logo, titulo);
        tituloConLogo.setAlignment(Pos.CENTER_LEFT);

        // Subtítulo informativo
        Label subtitulo = new Label("Estado del servidor");
        subtitulo.setFont(Font.font("Segoe UI", 13));
        subtitulo.setStyle("-fx-text-fill: #636e72;");

        VBox header = new VBox(4, tituloConLogo, subtitulo);
        header.setAlignment(Pos.CENTER_LEFT);

        /* =========================
           CONTROLES DEL SERVIDOR
        ========================= */

        btnIniciar = new Button("Iniciar servidor");
        btnIniciar.setPrefHeight(40);
        btnIniciar.setFont(Font.font("Segoe UI", 14));
        btnIniciar.setStyle("""
                -fx-background-color: #8e44ad;
                -fx-text-fill: white;
                -fx-background-radius: 16;
                """);

        Label lblMax = new Label("Máximo clientes: " + MAX_CLIENTES);
        lblMax.setFont(Font.font("Segoe UI", 12));
        lblMax.setStyle("-fx-text-fill: #636e72;");

        VBox controles = new VBox(8, btnIniciar, lblMax);
        controles.setAlignment(Pos.CENTER_LEFT);

        /* =========================
           REGISTRO DE ACTIVIDAD
        ========================= */

        areaLog = new TextArea();
        areaLog.setEditable(false);
        areaLog.setWrapText(true);
        areaLog.setFont(Font.font("Consolas", 12));
        areaLog.setPrefHeight(200);

        // Estilo para integrarlo visualmente en la tarjeta
        areaLog.setStyle("""
                -fx-background-color: #f8f9fa;
                -fx-background-radius: 14;
                -fx-border-radius: 14;
                -fx-border-color: transparent;
                -fx-focus-color: transparent;
                -fx-faint-focus-color: transparent;
                -fx-highlight-fill: #8e44ad;
                -fx-highlight-text-fill: white;
                """);

        Label lblLog = new Label("Registro de actividad");
        lblLog.setFont(Font.font("Segoe UI", 13));
        lblLog.setStyle("-fx-text-fill: #2f3640;");

        VBox logBox = new VBox(10, lblLog, areaLog);
        logBox.setAlignment(Pos.CENTER_LEFT);

        /* =========================
           TARJETA PRINCIPAL
        ========================= */

        VBox tarjeta = new VBox(18, header, controles, logBox);
        tarjeta.setPadding(new Insets(22));
        tarjeta.setPrefWidth(420);
        tarjeta.setStyle("""
                -fx-background-color: white;
                -fx-background-radius: 20;
                """);
        tarjeta.setEffect(new DropShadow(20, Color.rgb(0, 0, 0, 0.15)));

        /* =========================
           ROOT
        ========================= */

        StackPane root = new StackPane(tarjeta);
        root.setPadding(new Insets(20));
        root.setStyle("-fx-background-color: #f1f2f6;");

        btnIniciar.setOnAction(e -> iniciarServidor());

        Scene scene = new Scene(root, 480, 420);
        stage.setScene(scene);
        stage.setTitle("ChatUp - Servidor");

        // Icono de la ventana (barra superior)
        stage.getIcons().add(
                new Image(getClass().getResourceAsStream("logo_chatUp.png"))
        );

        stage.centerOnScreen();
        stage.show();
    }

    /**
     * Inicia el servidor en un hilo independiente para no bloquear la interfaz.
     */
    private void iniciarServidor() {
        if (enMarcha) return;

        enMarcha = true;
        btnIniciar.setDisable(true);
        log("Iniciando servidor...");

        new Thread(() -> {
            try (ServerSocket servidor = new ServerSocket(PUERTO)) {

                infoh = new InfoHilos(MAX_CLIENTES);
                log("Servidor iniciado en puerto " + PUERTO);

                while (true) {
                    Socket cliente = servidor.accept();

                    if (infoh.chatLleno()) {
                        log("Conexión rechazada: chat lleno");
                        cliente.close();
                        continue;
                    }

                    log("Nueva conexión aceptada");
                    new HiloServidorChatUp(cliente, infoh, this).start();
                }

            } catch (Exception e) {
                log("Error en el servidor");
            }
        }).start();
    }

    /**
     * Añade un mensaje al log desde cualquier hilo de forma segura.
     */
    public void log(String texto) {
        Platform.runLater(() ->
                areaLog.appendText(texto + "\n")
        );
    }

    public static void main(String[] args) {
        launch(args);
    }
}
