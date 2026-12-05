package com.metamong.memorytrace.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.metamong.memorytrace.MemorytraceApplication;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** T28: SESSION_COOKIE_SECURE=true */
@SpringBootTest(classes = MemorytraceApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"server.address=127.0.0.1", "APP_SECURITY_ALLOWED_ORIGINS=" + ProdServerSupport.ORIGIN,
                "SESSION_COOKIE_SECURE=true"})
@ActiveProfiles({"integration-test", "prod"})
class ProdSecureCookieIntegrationTest extends ProdServerSupport {

    @Test
    @DisplayName("HTTPS 설정을 켜면 세션 쿠키에 Secure가 붙는다")
    void secureCookie() throws Exception {
        assertThat(signUpAndLogin()).contains("HttpOnly", "SameSite=Lax", "Secure");
    }
}
