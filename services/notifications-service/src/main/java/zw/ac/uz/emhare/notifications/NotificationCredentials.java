package zw.ac.uz.emhare.notifications;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * @author Tinashe K
 */
@Component
final class NotificationCredentials {
  private final SecretKey key;
  private final SecureRandom random = new SecureRandom();

  NotificationCredentials(
      @Value("${emhare.notifications.key-file:/run/notification-keys/channel.key}") String path)
      throws IOException {
    var file = Path.of(path);
    if (!Files.exists(file)) {
      key = null;
      return;
    }
    byte[] bytes = Files.readAllBytes(file);
    if (bytes.length != 32) throw new IllegalStateException("Invalid notification credential key.");
    key = new SecretKeySpec(bytes, "AES");
    Arrays.fill(bytes, (byte) 0);
  }

  boolean available() {
    return key != null;
  }

  private Cipher cipher(int mode, String context, byte[] nonce) throws GeneralSecurityException {
    if (!available())
      throw new IllegalStateException("Notification credential storage is unavailable.");
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(mode, key, new GCMParameterSpec(128, nonce));
    cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
    return cipher;
  }

  String protect(String context, String value) {
    byte[] nonce = new byte[12];
    random.nextBytes(nonce);
    try {
      byte[] data =
          cipher(Cipher.ENCRYPT_MODE, context, nonce)
              .doFinal(value.getBytes(StandardCharsets.UTF_8));
      return Base64.getEncoder()
          .encodeToString(ByteBuffer.allocate(12 + data.length).put(nonce).put(data).array());
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Unable to store notification credential.");
    }
  }

  String reveal(String context, String value) {
    try {
      byte[] data = Base64.getDecoder().decode(value);
      return new String(
          cipher(Cipher.DECRYPT_MODE, context, Arrays.copyOf(data, 12))
              .doFinal(data, 12, data.length - 12),
          StandardCharsets.UTF_8);
    } catch (GeneralSecurityException | IllegalArgumentException e) {
      throw new IllegalStateException("Unable to open notification credential.");
    }
  }
}
