package servidor;

import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * ════════════════════════════════════════════════════════════════════
 *  GeneradorUsuarios — Utilidad para crear el fichero de usuarios
 * ════════════════════════════════════════════════════════════════════
 *
 * Ejecutar UNA SOLA VEZ para generar el fichero usuarios.txt
 * con las passwords ya hasheadas con SHA-256.
 *
 * Formato del fichero generado:
 *   nick:hashSHA256:rol
 *
 * Roles disponibles:
 *   moderador → puede banear usuarios y suspender canales
 *   ordinario → usuario normal del chat
 *
 * SEGURIDAD: las passwords NUNCA se guardan en texto plano.
 * Solo se almacena el hash SHA-256 de cada una.
 */
public class GeneradorUsuarios {

    // ── Ruta donde se guarda el fichero ───────────────────────────────────
    // Ajusta esta ruta a la ubicación de tu proyecto
    private static final String RUTA = "src/servidor/usuarios.txt";

    /**
     * Convierte una cadena de texto a su hash SHA-256 en formato hexadecimal.
     * Es el mismo método que usa InfoHilos para comparar al hacer login.
     *
     * @param texto Texto a hashear (la password en plano)
     * @return Hash SHA-256 como String hexadecimal de 64 caracteres
     */
    public static String hashSHA256(String texto) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(texto.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 no disponible", e);
        }
    }

    /**
     * Genera el fichero usuarios.txt con los usuarios predefinidos.
     * Las passwords se hashean antes de escribirlas.
     */
    public static void generarFichero() {

        // ── Usuarios a crear: {nick, passwordEnPlano, rol} ────────────────
        String[][] usuarios = {
                {"rocio",  "rocio123",   "moderador"},
                {"paco",    "paco123",     "moderador"},
                {"kiko",    "kiko123",     "moderador"},
                {"marcos", "marcos123",  "ordinario"},
                {"david",  "david123",   "ordinario"},
                {"lucia",  "lucia123",   "ordinario"},
        };

        try (PrintWriter pw = new PrintWriter(new FileWriter(RUTA))) {

            // Cabecera informativa (las líneas con # se ignoran al leer)
            pw.println("# ChatUp — Fichero de usuarios");
            pw.println("# Formato: nick:hashSHA256:rol");
            pw.println("# Generado automáticamente — NO editar manualmente");
            pw.println("# Roles: moderador | ordinario");
            pw.println();

            for (String[] u : usuarios) {
                String nick     = u[0];
                String password = u[1];
                String rol      = u[2];
                String hash     = hashSHA256(password);

                pw.println(nick + ":" + hash + ":" + rol);

                // Mostrar en consola para verificar (solo durante la generación)
                System.out.println("✔ Usuario creado: " + nick +
                        " | rol: " + rol +
                        " | pass: " + password +
                        " | hash: " + hash.substring(0, 16) + "...");
            }

            System.out.println("\nFichero generado en: " + RUTA);

        } catch (IOException e) {
            System.err.println("Error al generar el fichero: " + e.getMessage());
        }
    }

    public static void main(String[] args) {
        generarFichero();
    }
}