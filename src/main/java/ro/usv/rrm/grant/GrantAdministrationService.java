package ro.usv.rrm.grant;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ro.usv.rrm.common.error.ApiException;
import ro.usv.rrm.grant.dto.CreateGrantRequest;
import ro.usv.rrm.grant.dto.GrantMemberResponse;
import ro.usv.rrm.grant.dto.GrantResponse;
import ro.usv.rrm.grant.dto.UpdateGrantRequest;
import ro.usv.rrm.user.UserService;

/** Administrarea granturilor și a membrilor. */
@Service
@RequiredArgsConstructor
public class GrantAdministrationService {

  private final GrantRepository grants;
  private final GrantService grantService;
  private final GrantMembershipRepository memberships;
  private final UserService users;
  private final Clock clock;

  /** Creează grantul și îi acordă coordonatorului rolul cu scopul grantului. */
  @Transactional
  public GrantResponse create(CreateGrantRequest request) {
    validatePeriod(request.dataStart(), request.dataSfarsit());
    users.getUser(request.coordonatorId());
    var grant = new Grant();
    grant.setCode(request.cod().strip());
    grant.setCoordinatorId(request.coordonatorId());
    grant.setAllocatedHours(request.oreAlocate());
    grant.setStartDate(request.dataStart());
    grant.setEndDate(request.dataSfarsit());
    long id = grants.saveAndFlush(grant).getId();
    memberships.assignCoordinator(id, request.coordonatorId());
    return grantService.findById(id);
  }

  /** Actualizează grantul sub aceeași blocare folosită la crearea rezervărilor. */
  @Transactional
  public GrantResponse update(long id, UpdateGrantRequest request) {
    GrantResponse balance = grantService.getBalanceForUpdate(id);
    Grant grant = grants.findById(id).orElseThrow();
    if (request.dataSfarsit() != null) {
      validatePeriod(grant.getStartDate(), request.dataSfarsit());
      grant.setEndDate(request.dataSfarsit());
    }
    if (request.oreAlocate() != null) {
      if (request.oreAlocate().compareTo(balance.oreConsumate()) < 0) {
        throw ApiException.businessRule(
            "ORE_SUB_CONSUM", "Orele alocate nu pot fi mai puține decât orele consumate.");
      }
      grant.setAllocatedHours(request.oreAlocate());
    }
    if (request.coordonatorId() != null
        && !request.coordonatorId().equals(grant.getCoordinatorId())) {
      users.getUser(request.coordonatorId());
      memberships.removeCoordinator(id, grant.getCoordinatorId());
      memberships.assignCoordinator(id, request.coordonatorId());
      grant.setCoordinatorId(request.coordonatorId());
    }
    grants.flush();
    return grantService.findById(id);
  }

  /** Listează membrii în ordinea numelui. */
  @Transactional(readOnly = true)
  public List<GrantMemberResponse> members(long grantId) {
    requireGrant(grantId);
    return memberships.findMembers(grantId);
  }

  /** Adaugă un utilizator existent ca membru. */
  @Transactional
  public GrantMemberResponse addMember(long grantId, long userId) {
    requireGrant(grantId);
    String name = users.getUser(userId).getName();
    LocalDate joinedOn = LocalDate.now(clock.withZone(ZoneId.of("Europe/Bucharest")));
    if (!memberships.addMember(grantId, userId, joinedOn)) {
      throw ApiException.conflict("MEMBRU_EXISTENT", "Utilizatorul este deja membru al grantului.");
    }
    return new GrantMemberResponse(userId, name, joinedOn);
  }

  /** Elimină apartenența la grant fără a modifica rezervările. */
  @Transactional
  public void removeMember(long grantId, long userId) {
    requireGrant(grantId);
    if (!memberships.removeMember(grantId, userId)) {
      throw ApiException.notFound("MEMBRU_INEXISTENT", "Utilizatorul nu este membru al grantului.");
    }
  }

  private void requireGrant(long id) {
    if (!grants.existsById(id)) {
      throw ApiException.notFound("GRANT_INEXISTENT", "Grantul cu id-ul " + id + " nu există.");
    }
  }

  private static void validatePeriod(LocalDate start, LocalDate end) {
    if (end.isBefore(start)) {
      throw ApiException.badRequest(
          "PERIOADA_GRANT_INVALIDA",
          "Data de sfârșit a grantului trebuie să fie cel puțin data de început.");
    }
  }
}
