package ro.usv.rrm.attachment;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ro.usv.rrm.resource.ResourceAccess;

/** Drepturile pe atașamente: le poate modifica cine poate modifica resursa lor. */
@Component("attachmentAccess")
@RequiredArgsConstructor
public class AttachmentAccess {

  private final AttachmentRepository attachmentRepository;
  private final ResourceAccess resourceAccess;

  /** Pentru un atașament inexistent întoarce {@code true}, ca răspunsul să fie 404, nu 403. */
  @Transactional(readOnly = true)
  public boolean canManage(Long attachmentId) {
    return attachmentRepository
        .findResourceIdById(attachmentId)
        .map(resourceAccess::canManage)
        .orElse(true);
  }
}
