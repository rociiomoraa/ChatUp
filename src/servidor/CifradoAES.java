package servidor;

import javax.crypto.*;
import javax.crypto.spec.*;
import java.security.*;
import java.util.Base64;

/**
 * CifradoAES — Cifrado simétrico AES-256/CBC (UD5 · A8)
 * Usa la Java Cryptography Extension (JCE) como indica la guía UD5.
 * Formato texto cifrado: base64(IV) + ":" + base64(ciphertext)
 */
public class CifradoAES {

    private static final String ALGORITMO      = "AES";
    private static final String TRANSFORMACION = "AES/CBC/PKCS5Padding";
    private static final int    BITS_CLAVE     = 256;

    private final SecretKey clave;

    /** Constructor servidor: genera clave AES-256 nueva al arrancar */
    public CifradoAES() {
        try {
            KeyGenerator kg = KeyGenerator.getInstance(ALGORITMO);
            kg.init(BITS_CLAVE, new SecureRandom());
            this.clave = kg.generateKey();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("AES-256 no disponible", e);
        }
    }

    /** Constructor cliente: reconstruye la clave desde los bytes recibidos del servidor */
    public CifradoAES(byte[] claveBytes) {
        this.clave = new SecretKeySpec(claveBytes, ALGORITMO);
    }

    // ── Texto (mensajes privados) ─────────────────────────────────────────

    /** Cifra texto. Devuelve "base64(IV):base64(ciphertext)" */
    public String cifrar(String texto) {
        try {
            byte[] iv = new byte[16];
            new SecureRandom().nextBytes(iv);
            Cipher c = Cipher.getInstance(TRANSFORMACION);
            c.init(Cipher.ENCRYPT_MODE, clave, new IvParameterSpec(iv));
            byte[] enc = c.doFinal(texto.getBytes("UTF-8"));
            return Base64.getEncoder().encodeToString(iv)
                    + ":" + Base64.getEncoder().encodeToString(enc);
        } catch (Exception e) {
            return texto; // fallback: no rompe el chat
        }
    }

    /** Descifra un texto cifrado con cifrar() */
    public String descifrar(String cifrado) {
        try {
            String[] p = cifrado.split(":", 2);
            if (p.length != 2) return cifrado;
            byte[] iv  = Base64.getDecoder().decode(p[0]);
            byte[] enc = Base64.getDecoder().decode(p[1]);
            Cipher c = Cipher.getInstance(TRANSFORMACION);
            c.init(Cipher.DECRYPT_MODE, clave, new IvParameterSpec(iv));
            return new String(c.doFinal(enc), "UTF-8");
        } catch (Exception e) {
            return cifrado;
        }
    }

    // ── Bytes (archivos) ─────────────────────────────────────────────────

    /** Cifra bytes de un archivo. Devuelve IV(16 bytes) + ciphertext */
    public byte[] cifrarBytes(byte[] datos) {
        try {
            byte[] iv = new byte[16];
            new SecureRandom().nextBytes(iv);
            Cipher c = Cipher.getInstance(TRANSFORMACION);
            c.init(Cipher.ENCRYPT_MODE, clave, new IvParameterSpec(iv));
            byte[] enc = c.doFinal(datos);
            byte[] resultado = new byte[16 + enc.length];
            System.arraycopy(iv,  0, resultado,  0, 16);
            System.arraycopy(enc, 0, resultado, 16, enc.length);
            return resultado;
        } catch (Exception e) {
            return datos;
        }
    }

    /** Descifra bytes cifrados con cifrarBytes() */
    public byte[] descifrarBytes(byte[] datosCifrados) {
        try {
            if (datosCifrados.length < 17) return datosCifrados;
            byte[] iv  = new byte[16];
            byte[] enc = new byte[datosCifrados.length - 16];
            System.arraycopy(datosCifrados,  0, iv,  0, 16);
            System.arraycopy(datosCifrados, 16, enc, 0, enc.length);
            Cipher c = Cipher.getInstance(TRANSFORMACION);
            c.init(Cipher.DECRYPT_MODE, clave, new IvParameterSpec(iv));
            return c.doFinal(enc);
        } catch (Exception e) {
            return datosCifrados;
        }
    }

    /** Devuelve la clave en Base64 para enviarla al cliente */
    public String claveEnBase64() {
        return Base64.getEncoder().encodeToString(clave.getEncoded());
    }
}