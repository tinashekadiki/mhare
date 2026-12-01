package zw.ac.uz.emhare.documentsreporting.document;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.URI;
import org.junit.jupiter.api.Test;

/**
 * @author Tinashe K
 */
class DocumentsStoragePublicUrlTest {
  @Test
  void preservesTheSignedObjectPathAndQueryThroughThePublicProxy() throws Exception {
    var url = URI.create("http://rustfs:9000/docs/a%20b/a%2Bb?X-Amz-Signature=abc%2Fdef").toURL();
    var prefix = "https://events.uz.ac.zw/mhare/storage";
    var storage = new DocumentsStorageProperties("", "", "", "", "", true, 300, 10, prefix);
    assertEquals(prefix + url.getFile(), storage.downloadUrl(url));
    var direct = new DocumentsStorageProperties("", "", "", "", "", true, 300, 10);
    assertEquals(url.toString(), direct.downloadUrl(url));
  }
}
