package zw.ac.uz.emhare.admissions.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import zw.ac.uz.emhare.admissions.application.ApplicantRefereeInvitationService;
import zw.ac.uz.emhare.admissions.application.ApplicantRefereeInvitationViews.PublicReferenceRequest;

/** Verifies multipart letter binding and the public invitation response. @author Tinashe K */
class ApplicantRefereeLetterContractTest {
  private final ApplicantRefereeInvitationService invitations =
      mock(ApplicantRefereeInvitationService.class);
  private final MockMvc http =
      MockMvcBuilders.standaloneSetup(new ApplicantRefereeReferenceController(invitations)).build();
  private static final String LETTER_ENDPOINT = "/api/admissions/referee-references/{token}/letter";

  @Test
  void bindsTheNamedFileAndReturnsTheInvitationReceipt() throws Exception {
    byte[] content = "A confidential reference".getBytes(StandardCharsets.UTF_8);
    var file = new MockMultipartFile("file", "reference.pdf", "application/pdf", content);
    when(invitations.uploadLetter(eq("test-token"), any(Resource.class)))
        .thenAnswer(
            call -> {
              Resource uploaded = call.getArgument(1);
              assertThat(uploaded.getFilename()).isEqualTo("reference.pdf");
              try (var input = uploaded.getInputStream()) {
                assertThat(input.readAllBytes()).isEqualTo(content);
              }
              return new PublicReferenceRequest(
                  "Applicant",
                  "A-1",
                  "Postgraduate",
                  "Referee",
                  "College",
                  "OPENED",
                  null,
                  null,
                  true,
                  "reference.pdf");
            });
    http.perform(multipart(LETTER_ENDPOINT, "test-token").file(file))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.letterRequired").value(true))
        .andExpect(jsonPath("$.letterFileName").value("reference.pdf"))
        .andExpect(jsonPath("$.referenceDocumentId").doesNotExist());
  }

  @Test
  void missingFileIsRejectedBeforeContactingTheInvitationService() throws Exception {
    http.perform(multipart(LETTER_ENDPOINT, "test-token")).andExpect(status().isBadRequest());
    verifyNoInteractions(invitations);
  }
}
