package ro.usv.rrm.attachment.dto;

import ro.usv.rrm.attachment.Attachment;

/**
 * Atașamentul în API (schema {@code Atasament} din contract).
 *
 * @param id id-ul atașamentului
 * @param numeFisier numele original al fișierului
 * @param url adresa de descărcare
 */
public record AttachmentResponse(Long id, String numeFisier, String url) {

  public static AttachmentResponse from(Attachment attachment, String apiPrefix) {
    return new AttachmentResponse(
        attachment.getId(),
        attachment.getFileName(),
        apiPrefix + "/attachments/" + attachment.getId());
  }
}
