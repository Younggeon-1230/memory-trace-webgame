package com.metamong.memorytrace.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.metamong.memorytrace.MemorytraceApplication;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** T27·T28: prod 프로필 실제 서버의 Origin 검사와 쿠키 (SESSION_COOKIE_SECURE 기본값) */
@SpringBootTest(classes = MemorytraceApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"server.address=127.0.0.1", "APP_SECURITY_ALLOWED_ORIGINS=" + ProdServerSupport.ORIGIN})
@ActiveProfiles({"integration-test", "prod"})
class ProdSecurityIntegrationTest extends ProdServerSupport {

    @Test
    @DisplayName("Origin 없는 가입·로그인·로그아웃은 403이고 DB는 그대로다")
    void requestsWithoutAllowedOriginAreRejected() throws Exception {
        HttpResponse<String> signup = post("/api/auth/signup", SIGNUP, null, null);

        assertThat(signup.statusCode()).isEqualTo(403);
        assertThat(signup.body()).contains("\"code\":\"FORBIDDEN\"").doesNotContain("allowed.test");
        assertThat(userCount()).isZero();
        assertThat(post("/api/auth/login", LOGIN, "http://evil.test", null).statusCode()).isEqualTo(403);
        assertThat(post("/api/auth/logout", "", null, null).statusCode()).isEqualTo(403);
        assertThat(post("/api/me/tutorial/complete", "", null, null).statusCode()).isEqualTo(403);
    }

    @Test
    @DisplayName("허용 Origin은 통과하고 세션 쿠키는 HttpOnly·SameSite=Lax이며 Secure가 없다")
    void allowedOriginAndDefaultCookie() throws Exception {
        String setCookie = signUpAndLogin();

        assertThat(setCookie).contains("HttpOnly", "SameSite=Lax").doesNotContain("Secure");
        String cookie = setCookie.substring(0, setCookie.indexOf(';'));
        assertThat(post("/api/auth/logout", "", null, cookie).statusCode()).isEqualTo(403);
        assertThat(post("/api/auth/logout", "", ORIGIN, cookie).statusCode()).isEqualTo(204);
    }
}
