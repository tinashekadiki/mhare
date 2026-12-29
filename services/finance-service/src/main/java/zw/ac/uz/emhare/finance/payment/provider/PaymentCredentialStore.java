package zw.ac.uz.emhare.finance.payment.provider;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * @author Tinashe K
 */
@Component
public final class PaymentCredentialStore {
  private static final int NONCE_SIZE = 12;
  private final SecureRandom random = new SecureRandom();
  private final SecretKeySpec key;

  public PaymentCredentialStore(
      @Value("${emhare.payments.key-file:/run/payment-keys/payment.key}") String location)
      throws IOException {
    var path = Path.of(location);
    if (!Files.exists(path)) {
      key = null;
      return;
    }
    var bytes = Files.readAllBytes(path);
    if (bytes.length != 32)
      throw new IllegalStateException("Invalid Finance credential key length.");
    key = new SecretKeySpec(bytes, "AES");
    Arrays.fill(bytes, (byte) 0);
  }

  public boolean available() {
    return key != null;
  }

  private Cipher cipher(int mode, String method, byte[] nonce) throws GeneralSecurityException {
    if (!available()) throw new IllegalStateException("The Finance credential key is unavailable.");
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(mode, key, new GCMParameterSpec(128, nonce));
    cipher.updateAAD(
        ("finance.application-payments.v1." + method).getBytes(StandardCharsets.UTF_8));
    return cipher;
  }

  String protect(String method, Map<String, String> values) {
    try {
      var nonce = new byte[NONCE_SIZE];
      random.nextBytes(nonce);
      var properties = new Properties();
      properties.putAll(values);
      var buffer = new ByteArrayOutputStream();
      properties.store(buffer, null);
      var encrypted = cipher(Cipher.ENCRYPT_MODE, method, nonce).doFinal(buffer.toByteArray());
      return Base64.getEncoder()
          .encodeToString(
              ByteBuffer.allocate(NONCE_SIZE + encrypted.length).put(nonce).put(encrypted).array());
    } catch (GeneralSecurityException | IOException failure) {
      throw new IllegalStateException("Cannot protect payment settings.");
    }
  }

  Map<String, String> read(String method, String encoded) {
    if (encoded == null) return Map.of();
    try {
      var bytes = Base64.getDecoder().decode(encoded);
      var nonce = Arrays.copyOf(bytes, NONCE_SIZE);
      var decrypted =
          cipher(Cipher.DECRYPT_MODE, method, nonce)
              .doFinal(bytes, NONCE_SIZE, bytes.length - NONCE_SIZE);
      var values = new Properties();
      values.load(new ByteArrayInputStream(decrypted));
      var result = new HashMap<String, String>();
      values.forEach((name, value) -> result.put(name.toString(), value.toString()));
      return result;
    } catch (GeneralSecurityException | IOException | IllegalArgumentException failure) {
      throw new IllegalStateException(
          "Cannot unlock payment settings. Check the original Finance key.");
    }
  }
}
