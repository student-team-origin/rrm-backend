package ro.usv.rrm.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import ro.usv.rrm.common.config.LoginLimitProperties;
import ro.usv.rrm.common.error.ApiException;

class LoginAttemptServiceTest {

  private static final String EMAIL = "andrei.popescu@student.usv.ro";
  private static final String IP = "10.0.0.1";

  private final MovableClock clock = new MovableClock(Instant.parse("2026-12-08T10:00:00Z"));
  private LoginAttemptService attempts;

  @BeforeEach
  void setUp() {
    attempts =
        new LoginAttemptService(
            new LoginLimitProperties(5, Duration.ofMinutes(15), 20, Duration.ofMinutes(1)), clock);
  }

  @Test
  void checkEmail_afterFiveFailures_throws429() {
    failTimes(5);

    assertTooMany(() -> attempts.checkEmail(EMAIL), "15 minute");
  }

  @Test
  void checkEmail_afterFourFailures_allowsLogin() {
    failTimes(4);

    assertThatCode(() -> attempts.checkEmail(EMAIL)).doesNotThrowAnyException();
  }

  @Test
  void checkEmail_lockedEmail_messageShowsRemainingMinutes() {
    failTimes(5);
    clock.advance(Duration.ofMinutes(14).plusSeconds(10));

    assertTooMany(() -> attempts.checkEmail(EMAIL), "un minut");
  }

  @Test
  void checkEmail_after15Minutes_unlocksAndStartsFromZero() {
    failTimes(5);
    clock.advance(Duration.ofMinutes(15));

    assertThatCode(() -> attempts.checkEmail(EMAIL)).doesNotThrowAnyException();
    // După deblocare, o singură greșeală nu blochează din nou contul.
    attempts.recordFailure(EMAIL);
    assertThatCode(() -> attempts.checkEmail(EMAIL)).doesNotThrowAnyException();
  }

  @Test
  void recordSuccess_resetsFailureCounter() {
    failTimes(4);
    attempts.recordSuccess(EMAIL);
    failTimes(4);

    assertThatCode(() -> attempts.checkEmail(EMAIL)).doesNotThrowAnyException();
  }

  @Test
  void recordFailure_oldFailures_areNotCounted() {
    failTimes(4);
    clock.advance(Duration.ofMinutes(16));
    attempts.recordFailure(EMAIL);

    assertThatCode(() -> attempts.checkEmail(EMAIL)).doesNotThrowAnyException();
  }

  @Test
  void checkEmail_otherEmail_isNotBlocked() {
    failTimes(5);

    assertThatCode(() -> attempts.checkEmail("alt.student@student.usv.ro"))
        .doesNotThrowAnyException();
  }

  @Test
  void checkIp_moreThan20RequestsInAMinute_throws429() {
    for (int i = 0; i < 20; i++) {
      attempts.checkIp(IP);
    }

    assertTooMany(() -> attempts.checkIp(IP), "un minut");
    assertThatCode(() -> attempts.checkIp("10.0.0.2")).doesNotThrowAnyException();
  }

  @Test
  void checkIp_nextMinute_allowsRequestsAgain() {
    for (int i = 0; i < 20; i++) {
      attempts.checkIp(IP);
    }
    clock.advance(Duration.ofMinutes(1));

    assertThatCode(() -> attempts.checkIp(IP)).doesNotThrowAnyException();
  }

  private void failTimes(int times) {
    for (int i = 0; i < times; i++) {
      attempts.recordFailure(EMAIL);
    }
  }

  private static void assertTooMany(Runnable action, String wait) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            ApiException.class,
            e -> {
              assertThat(e.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
              assertThat(e.getCode()).isEqualTo("PREA_MULTE_INCERCARI");
              assertThat(e.getMessage()).contains(wait);
            });
  }

  /** Ceas pe care testul îl poate da înainte, ca să verifice deblocarea după 15 minute. */
  private static final class MovableClock extends Clock {
    private Instant now;

    MovableClock(Instant start) {
      this.now = start;
    }

    void advance(Duration duration) {
      now = now.plus(duration);
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }
}
