package ro.usv.rrm.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ro.usv.rrm.auth.dto.LoginResponse;

/** Finalizează autentificarea SSO din frontend. */
@RestController
@RequestMapping("/auth/sso")
@Profile("sso")
@RequiredArgsConstructor
public class UniversitySsoController {

  private final UniversitySsoExchange exchange;
  private final UniversitySsoService sso;

  @PostMapping("/exchange")
  ResponseEntity<LoginResponse> exchange(
      @Valid @RequestBody ExchangeRequest body, HttpServletRequest request) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(sso.login(exchange.consume(request, body.code())));
  }

  record ExchangeRequest(@NotNull UUID code) {}
}
