package ro.usv.rrm.resource;

import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import ro.usv.rrm.common.web.PageResponse;
import ro.usv.rrm.resource.dto.ChangeResourceStatusRequest;
import ro.usv.rrm.resource.dto.ChangeResourceStatusResponse;
import ro.usv.rrm.resource.dto.CreateResourceRequest;
import ro.usv.rrm.resource.dto.ResourceResponse;

/**
 * CRUD-ul catalogului de resurse (tag-ul {@code Resurse} din contract). Citirea este permisă
 * oricărui utilizator autentificat; modificările doar Responsabilului laboratorului resursei și
 * Administratorului de sistem.
 */
@RestController
@RequestMapping("/resources")
@RequiredArgsConstructor
public class ResourceController {

  private final ResourceService resourceService;
  private final ResourceImages images;

  @GetMapping
  public PageResponse<ResourceResponse> getResources(
      @RequestParam(required = false) String q,
      @RequestParam(required = false) Long categorieId,
      @RequestParam(required = false) Long laboratorId,
      @RequestParam(required = false) ResourceStatus stare,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate disponibilLa,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return resourceService.search(
        new ResourceFilter(q, categorieId, laboratorId, stare, disponibilLa), page, size);
  }

  @GetMapping("/{resourceId}")
  public ResourceResponse getResource(@PathVariable Long resourceId) {
    return resourceService.findById(resourceId);
  }

  @GetMapping("/{resourceId}/image")
  public ResponseEntity<byte[]> getResourceImage(@PathVariable Long resourceId) {
    ResourceImages.Image image = images.get(resourceId);
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .contentType(MediaType.parseMediaType(image.contentType()))
        .body(image.bytes());
  }

  @PostMapping
  @PreAuthorize("@access.canManageLaboratory(#request.laboratorId())")
  public ResponseEntity<ResourceResponse> createResource(
      @Valid @RequestBody CreateResourceRequest request) {
    ResourceResponse created = resourceService.create(request);
    URI location =
        ServletUriComponentsBuilder.fromCurrentRequest()
            .path("/{id}")
            .buildAndExpand(created.id())
            .toUri();
    return ResponseEntity.created(location).body(created);
  }

  /** Trebuie drepturi și pe laboratorul actual al resursei, și pe cel nou (dacă se mută). */
  @PutMapping("/{resourceId}")
  @PreAuthorize(
      "@resourceAccess.canManage(#resourceId)"
          + " and @access.canManageLaboratory(#request.laboratorId())")
  public ResourceResponse updateResource(
      @PathVariable Long resourceId, @Valid @RequestBody CreateResourceRequest request) {
    return resourceService.update(resourceId, request);
  }

  @DeleteMapping("/{resourceId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("@resourceAccess.canManage(#resourceId)")
  public void deleteResource(@PathVariable Long resourceId) {
    resourceService.delete(resourceId);
  }

  @PatchMapping("/{resourceId}/status")
  @PreAuthorize("@resourceAccess.canManage(#resourceId)")
  public ChangeResourceStatusResponse changeResourceStatus(
      @PathVariable Long resourceId, @Valid @RequestBody ChangeResourceStatusRequest request) {
    return resourceService.changeStatus(resourceId, request);
  }
}
