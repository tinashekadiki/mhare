package zw.ac.uz.emhare.finance.payment.provider;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.util.Map;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

/**
 * @author Tinashe K
 */
class PaymentCredentialStoreTest {
  @Test
  void protectsUpdatesAcrossRestartsAndRejectsWrongKeyOrMethod(@TempDir Path folder)
      throws Exception {
    var path = folder.resolve("payment.key");
    var unavailable = new PaymentCredentialStore(path.toString());
    assertFalse(unavailable.available());
    var values = Map.of("password", "test value = + & 1");
    assertThrows(IllegalStateException.class, () -> unavailable.protect("ECOCASH", values));
    Files.write(path, new byte[4]);
    assertThrows(IllegalStateException.class, () -> new PaymentCredentialStore(path.toString()));
    Files.write(path, new java.security.SecureRandom().generateSeed(32));
    var store = new PaymentCredentialStore(path.toString());
    var first = store.protect("ECOCASH", values);
    assertNotEquals(first, store.protect("ECOCASH", values));
    assertEquals(values, new PaymentCredentialStore(path.toString()).read("ECOCASH", first));
    assertThrows(IllegalStateException.class, () -> store.read("IVERI", first));
    Files.write(path, new java.security.SecureRandom().generateSeed(32));
    var changed = new PaymentCredentialStore(path.toString());
    assertThrows(IllegalStateException.class, () -> changed.read("ECOCASH", first));
  }
}
