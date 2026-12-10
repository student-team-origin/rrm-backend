package ro.usv.rrm.user;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ro.usv.rrm.common.error.ApiException;
import ro.usv.rrm.common.web.PageResponse;
import ro.usv.rrm.user.dto.UserResponse;

/** Citirea utilizatorilor și a rolurilor lor. Drepturile se verifică în {@link UserController}. */
@Service
@RequiredArgsConstructor
public class UserService {

  static final int MAX_PAGE_SIZE = 100;

  private final UserRepository userRepository;

  /**
   * Caută utilizatorii după rol și text (nume sau e-mail), ordonați după nume.
   *
   * @param page numărul paginii, de la 0
   * @param size dimensiunea paginii, între 1 și {@value #MAX_PAGE_SIZE}
   */
  @Transactional(readOnly = true)
  public PageResponse<UserResponse> search(Role role, String text, int page, int size) {
    return PageResponse.from(
        userRepository.findAll(UserSpecifications.matching(role, text), pageRequest(page, size)),
        UserResponse::from);
  }

  /**
   * Ca {@link #search}, dar doar conturile active și doar id-ul, numele și e-mailul fiecăruia: ce
   * vede Coordonatorul de grant când caută pe cine să adauge ca membru.
   */
  @Transactional(readOnly = true)
  public PageResponse<UserResponse> searchActive(Role role, String text, int page, int size) {
    return PageResponse.from(
        userRepository.findAll(
            UserSpecifications.matching(role, text).and(UserSpecifications.active()),
            pageRequest(page, size)),
        UserResponse::summary);
  }

  /** Pagina cerută, ordonată după nume; dimensiunea se limitează la {@value #MAX_PAGE_SIZE}. */
  private static PageRequest pageRequest(int page, int size) {
    return PageRequest.of(
        Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE), Sort.by("name").and(Sort.by("id")));
  }

  /**
   * Întoarce utilizatorul cu rolurile sale.
   *
   * @throws ApiException 404 {@code UTILIZATOR_INEXISTENT} dacă utilizatorul nu există
   */
  @Transactional(readOnly = true)
  public UserResponse findById(long id) {
    return UserResponse.from(getUser(id));
  }

  /**
   * Entitatea utilizatorului, pentru asocierile din alte module (ex. aprobatorul unei decizii).
   *
   * @throws ApiException 404 {@code UTILIZATOR_INEXISTENT} dacă utilizatorul nu există
   */
  @Transactional(readOnly = true)
  public User getUser(long id) {
    return userRepository
        .findById(id)
        .orElseThrow(() ->
            ApiException.notFound(
                "UTILIZATOR_INEXISTENT", "Utilizatorul cu id-ul " + id + " nu există."));
  }
}
