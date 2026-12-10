package zw.ac.uz.emhare.documentsreporting.handbook;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.documentsreporting.integration.CoreIdentityClient;

/** Reads the editorial handbook from non-public service resources. @author Tinashe K */
@Service
public class BusinessHelpLibrary {
  private static final Set<String> AUDIENCES = Set.of("staff", "student", "applicant");
  private static final Pattern FILE =
      Pattern.compile("/(?:[a-z0-9][a-z0-9-]*/){1,2}[a-z0-9][a-z0-9-]*\\.[a-z]+");
  private static final Map<String, MediaType> TYPES =
      Map.of(
          "html",
          MediaType.TEXT_HTML,
          "css",
          MediaType.valueOf("text/css"),
          "png",
          MediaType.IMAGE_PNG,
          "jpg",
          MediaType.IMAGE_JPEG,
          "pdf",
          MediaType.APPLICATION_PDF);
  private final ObjectMapper mapper;
  private final CoreIdentityClient identity;
  private final List<Topic> topics;

  public BusinessHelpLibrary(ObjectMapper mapper, CoreIdentityClient identity) throws IOException {
    this.mapper = mapper;
    this.identity = identity;
    topics =
        Arrays.asList(
            mapper.readValue(
                new ClassPathResource("handbook/business-help.json").getContentAsByteArray(),
                Topic[].class));
  }

  public record Guide(String path, String title) {}

  public record Illustration(String file, String alt, String caption) {}

  public record Article(
      String id,
      String title,
      String path,
      List<String> steps,
      String outcome,
      List<String> detailRoutes,
      Illustration illustration) {}

  public record Topic(
      String id,
      String title,
      String audience,
      String owner,
      String reviewedOn,
      String summary,
      String troubleshooting,
      List<Guide> guides,
      List<Article> processes) {}

  public record Asset(MediaType mediaType, byte[] contents) {}

  public Asset read(String audience, String file, Authentication user) throws IOException {
    if (!AUDIENCES.contains(audience)) throw missing();
    boolean staff = audience.equals("staff");
    if (staff && !identity.canUseStaffHelp(user))
      throw new AccessDeniedException("Staff portal access is required.");
    var visible =
        staff ? topics : topics.stream().filter(t -> t.audience().equals(audience)).toList();
    if (file.equals("/catalogue.json"))
      return new Asset(MediaType.APPLICATION_JSON, mapper.writeValueAsBytes(visible));
    if (!FILE.matcher(file).matches()) throw missing();
    boolean handbook =
        file.equals("/styles/guide.css")
            || visible.stream()
                .flatMap(t -> t.guides().stream())
                .anyMatch(g -> file.startsWith("/" + g.path().split("/", 2)[0] + "/"));
    boolean illustration =
        visible.stream()
            .flatMap(t -> t.processes().stream())
            .map(Article::illustration)
            .filter(java.util.Objects::nonNull)
            .anyMatch(i -> file.equals("/illustrations/" + i.file()));
    if (!handbook && !illustration) throw missing();
    MediaType mediaType = TYPES.get(file.substring(file.lastIndexOf('.') + 1));
    var resource = new ClassPathResource("handbook" + file);
    if (mediaType == null || !resource.exists()) throw missing();
    return new Asset(mediaType, resource.getContentAsByteArray());
  }

  private static ResponseStatusException missing() {
    return new ResponseStatusException(HttpStatus.NOT_FOUND, "Guide file not found.");
  }
}
