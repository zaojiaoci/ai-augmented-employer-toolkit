package io.github.aiaugmentedemployertoolkit.service.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionTokenServiceTest {

    @Test
    void tokenIsStableAndScopedToSession() {
        SessionTokenService service = new SessionTokenService("test-secret");

        String token = service.issue("session-a");

        assertFalse(token.isBlank());
        assertEquals(token, service.issue("session-a"));
        assertTrue(service.verify("session-a", token));
        assertFalse(service.verify("session-b", token));
    }

    @Test
    void rejectsMissingOrWrongToken() {
        SessionTokenService service = new SessionTokenService("test-secret");

        assertFalse(service.verify("session-a", null));
        assertFalse(service.verify("session-a", ""));
        assertFalse(service.verify("session-a", "forged"));
        assertFalse(service.verify(null, service.issue("session-a")));
    }

    @Test
    void differentSecretsProduceDifferentTokens() {
        String first = new SessionTokenService("secret-1").issue("session-a");
        String second = new SessionTokenService("secret-2").issue("session-a");

        assertNotEquals(first, second);
    }
}
