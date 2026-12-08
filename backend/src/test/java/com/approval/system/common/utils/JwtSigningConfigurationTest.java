package com.approval.system.common.utils;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class JwtSigningConfigurationTest {
    @Test
    void refusesMissingShortAndDocumentedExampleAtStartup() {
        for (String value : new String[]{"", "short", "your-secret-key-256-bits-or-longer"}) {
            assertThatThrownBy(() -> new JwtUtils(value, 60000))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("JWT_SECRET");
        }
    }

    @Test
    void configuredKeySignsAndValidatesExistingClaims() {
        JwtUtils jwt = new JwtUtils(java.util.UUID.randomUUID().toString(), 60000);
        String token = jwt.generateToken(7L, "tester");
        assertThat(jwt.getUserIdFromToken(token)).isEqualTo(7L);
        assertThat(jwt.getUsernameFromToken(token)).isEqualTo("tester");
    }
}
