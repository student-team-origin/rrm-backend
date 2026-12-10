package ro.usv.rrm.attachment;

import java.nio.charset.StandardCharsets;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import ro.usv.rrm.attachment.dto.AttachmentResponse;

/** Atașamentele PDF ale resurselor (TO-37). */
@RestController
@RequiredArgsConstructor
public class AttachmentController {

  private final AttachmentService attachmentService;

  @GetMapping("/resources/{resourceId}/attachments")
  public List<AttachmentResponse> list(@PathVariable Long resourceId) {
    return attachmentService.list(resourceId);
  }

  @PostMapping(
      path = "/resources/{resourceId}/attachments",
      consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("@resourceAccess.canManage(#resourceId)")
  public AttachmentResponse upload(
      @PathVariable Long resourceId, @RequestParam("fisier") MultipartFile file) {
    return attachmentService.upload(resourceId, file);
  }

  @GetMapping("/attachments/{attachmentId}")
  public ResponseEntity<Resource> download(@PathVariable Long attachmentId) {
    var file = attachmentService.download(attachmentId);
    return ResponseEntity.ok()
        .contentType(MediaType.APPLICATION_PDF)
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment()
                .filename(file.fileName(), StandardCharsets.UTF_8)
                .build()
                .toString())
        .body(file.content());
  }

  @DeleteMapping("/attachments/{attachmentId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("@attachmentAccess.canManage(#attachmentId)")
  public void delete(@PathVariable Long attachmentId) {
    attachmentService.delete(attachmentId);
  }
}
