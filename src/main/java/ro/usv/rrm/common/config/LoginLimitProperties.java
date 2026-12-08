package ro.usv.rrm.common.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Limitele pentru {@code POST /auth/login} (TO-74).
 *
 * @param maxFailures câte parole greșite la rând blochează e-mailul
 * @param lockDuration cât timp rămâne blocat e-mailul
 * @param maxRequestsPerIp câte încercări sunt permise de pe același IP într-o fereastră
 * @param ipWindow fereastra pentru limita pe IP
 */
@ConfigurationProperties("rrm.login-limit")
public record LoginLimitProperties(
    int maxFailures, Duration lockDuration, int maxRequestsPerIp, Duration ipWindow) {}
