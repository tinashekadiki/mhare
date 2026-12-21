package zw.ac.uz.emhare.documentsreporting.document;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.multipdf.PDFMergerUtility;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.projection.PublishedOfferLetterProjectionRepository;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.projection.model.PublishedOfferLetterProjection;

/**
 * Exports current published originals, in deterministic order, without mutating them. @author
 * Tinashe K
 */
@Service
public class OfferLetterExportService {
  private static final int MAX_BYTES = 64 * 1024 * 1024;
  private final PublishedOfferLetterProjectionRepository publications;
  private final S3Client storage;
  private final String bucket;

  public OfferLetterExportService(
      PublishedOfferLetterProjectionRepository publications,
      S3Client storage,
      DocumentsStorageProperties properties) {
    this.publications = publications;
    this.storage = storage;
    this.bucket = properties.bucket();
  }

  public record Preview(int count) {}

  public record ExportFile(
      byte[] bytes,
      String contentType,
      String fileName,
      String checksumSha256,
      int documentCount,
      String sourceDigest) {}

  public Preview preview(UUID intake, UUID programme) {
    return new Preview(
        publications.countByIntakeIdAndProgrammeIdAndCurrentPublicationTrueAndOfferStatusNot(
            intake, programme, "WITHDRAWN"));
  }

  private List<PublishedOfferLetterProjection> current(UUID intake, UUID programme) {
    return publications
        .findTop2001ByIntakeIdAndProgrammeIdAndCurrentPublicationTrueAndOfferStatusNotOrderByApplicantNameAscApplicationNumberAscIdAsc(
            intake, programme, "WITHDRAWN");
  }

  static final class ExportLimit extends IllegalStateException {
    ExportLimit(String detail) {
      super(detail);
    }
  }

  static String filename(UUID intake, UUID programme, String format) {
    return "offer-letters-" + intake + "-" + programme + ("ZIP".equals(format) ? ".zip" : ".pdf");
  }

  private static String contentType(String format) {
    return "ZIP".equals(format) ? "application/zip" : "application/pdf";
  }

  ExportFile render(
      UUID intake, UUID programme, String format, BiConsumer<Integer, Integer> progress) {
    var letters = current(intake, programme);
    if (letters.isEmpty()) throw new ExportLimit("No current published letters are available.");
    if (letters.size() > 2000) throw new ExportLimit("A bundle may contain up to 2,000 letters.");
    var output = new BoundedBuffer();
    boolean archive = "ZIP".equals(format);
    var merger = new PDFMergerUtility();
    int remaining = MAX_BYTES;
    progress.accept(0, letters.size());
    try (var zip = archive ? new ZipOutputStream(output) : null) {
      for (int index = 0; index < letters.size(); index++) {
        var letter = letters.get(index);
        var document = letter.getGeneratedDocument();
        if (document.getStatus() != GeneratedDocument.Status.STORED
            || document.getDocumentType() != GeneratedDocument.DocumentType.OFFER_LETTER)
          throw new IllegalStateException("A published offer is unavailable.");
        byte[] bytes =
            read(
                document.getStorageBucket(),
                document.getStorageKey(),
                document.getStorageObjectVersion(),
                document.getChecksumSha256(),
                remaining);
        remaining -= bytes.length;
        if (archive) {
          zip.putNextEntry(
              new ZipEntry(
                  sanitize(letter.getApplicationNumber())
                      + "-"
                      + sanitize(letter.getOfferNumber())
                      + ".pdf"));
          zip.write(bytes);
          zip.closeEntry();
        } else merger.addSource(new RandomAccessReadBuffer(bytes));
        if ((index + 1) % 10 == 0) progress.accept(index + 1, letters.size());
      }
      if (!archive) {
        merger.setDestinationStream(output);
        merger.mergeDocuments(IOUtils.createTempFileOnlyStreamCache());
      }
    } catch (IOException error) {
      throw new IllegalStateException("Published offer letters could not be combined.", error);
    }
    byte[] bytes = output.toByteArray();
    return new ExportFile(
        bytes,
        contentType(format),
        filename(intake, programme, format),
        sha256(bytes),
        letters.size(),
        fingerprint(letters));
  }

  private static String fingerprint(List<PublishedOfferLetterProjection> letters) {
    var source = new StringBuilder();
    for (var row : letters) {
      var document = row.getGeneratedDocument();
      source
          .append(row.getId())
          .append(':')
          .append(document.getId())
          .append(':')
          .append(document.getStatus())
          .append(':')
          .append(document.getChecksumSha256())
          .append(';');
    }
    return sha256(source.toString().getBytes(StandardCharsets.UTF_8));
  }

  private byte[] read(String bucketName, String key, String version, String expected, int limit) {
    var request = GetObjectRequest.builder().bucket(bucketName).key(key).versionId(version).build();
    try (var object = storage.getObject(request)) {
      byte[] bytes = object.readNBytes(limit + 1);
      checkSize(bytes.length, limit);
      if (!sha256(bytes).equalsIgnoreCase(expected))
        throw new IllegalStateException("An offer document failed checksum verification.");
      return bytes;
    } catch (IOException ex) {
      throw new IllegalStateException("Cannot read offer letters.", ex);
    }
  }

  private static void checkSize(int length, int remaining) {
    if (length > remaining)
      throw new ExportLimit("The published letters or resulting bundle exceed the 64 MiB limit.");
  }

  private static final class BoundedBuffer extends ByteArrayOutputStream {
    @Override
    public void write(byte[] data, int offset, int length) {
      checkSize(length, MAX_BYTES - count);
      super.write(data, offset, length);
    }

    @Override
    public void write(int data) {
      checkSize(1, MAX_BYTES - count);
      super.write(data);
    }
  }

  private String key(UUID id) {
    return "temporary/offer-letter-exports/" + id;
  }

  String store(UUID id, ExportFile file) {
    return storage
        .putObject(
            PutObjectRequest.builder()
                .bucket(bucket)
                .key(key(id))
                .contentType(file.contentType())
                .metadata(Map.of("sha256", file.checksumSha256()))
                .build(),
            RequestBody.fromBytes(file.bytes()))
        .versionId();
  }

  ExportFile download(
      OfferLetterExportJobs.Job job, String version, String checksum, String sourceDigest) {
    if (!fingerprint(current(job.intakeId(), job.programmeId())).equals(sourceDigest))
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "Published offers have changed. Request a new bundle.");
    byte[] bytes = read(bucket, key(job.id()), version, checksum, MAX_BYTES);
    return new ExportFile(
        bytes, contentType(job.format()), job.filename(), checksum, job.total(), sourceDigest);
  }

  void remove(UUID id, String version) {
    // A crash between PUT and recording its version must not leave private bytes behind.
    if (version == null) {
      try {
        version =
            storage
                .headObject(HeadObjectRequest.builder().bucket(bucket).key(key(id)).build())
                .versionId();
      } catch (S3Exception failure) {
        if (failure.statusCode() == 404) return;
        throw failure;
      }
    }
    storage.deleteObject(
        DeleteObjectRequest.builder().bucket(bucket).key(key(id)).versionId(version).build());
  }

  private String sanitize(String value) {
    String clean = value.replaceAll("[^A-Za-z0-9._-]", "-").replaceAll("-+", "-");
    return clean.substring(0, Math.min(clean.length(), 100));
  }

  private static String sha256(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException missing) {
      throw new IllegalStateException("SHA-256 is unavailable.", missing);
    }
  }
}
