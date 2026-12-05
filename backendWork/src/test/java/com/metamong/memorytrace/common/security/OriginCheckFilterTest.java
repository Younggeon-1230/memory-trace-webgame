package com.metamong.memorytrace.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** T27: 운영 Origin 검사 (docs/backend_design.md 5.3) */
class OriginCheckFilterTest {

    private final OriginCheckFilter filter = new OriginCheckFilter(
            new OriginProperties(List.of("http://Example.test:8080", "https://secure.test")),
            new SecurityErrorWriter(new ObjectMapper()));

    @ParameterizedTest
    @ValueSource(strings = {"http://example.test:8080", "HTTP://EXAMPLE.TEST:8080",
            "https://secure.test", "https://secure.test:443"})
    void allowedOriginPasses(String origin) throws Exception {
        assertThat(passes("POST", "/api/auth/login", origin)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "", "http://example.test", "http://example.test:8081",
            "https://example.test:8080", "http://sub.example.test:8080", "http://example.test.evil:8080",
            "http://example.test:8080/", "http://user@example.test:8080", "http://secure.test"})
    void otherOriginIsRejected(String origin) throws Exception {
        assertThat(passes("POST", "/api/auth/login", origin)).isFalse();
    }

    @Test
    @DisplayName("없거나 여러 개면 거절하고, Referer·전달 헤더로 대신하지 않으며, 응답에 허용 값이 없다")
    void missingOrDuplicatedOriginIsRejected() throws Exception {
        for (String method : List.of("POST", "PUT", "PATCH", "DELETE")) {
            assertThat(passes(method, "/api/sessions/1/accusations")).as(method).isFalse();
        }
        assertThat(passes("POST", "/api/auth/logout",
                "http://example.test:8080", "http://example.test:8080")).isFalse();

        MockHttpServletRequest request = request("POST", "/api/auth/logout");
        request.addHeader("Referer", "http://example.test:8080/");
        request.addHeader("Host", "example.test:8080");
        request.addHeader("X-Forwarded-Host", "example.test:8080");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString())
                .contains("\"code\":\"FORBIDDEN\"")
                .doesNotContain("example.test", "secure.test", "allowed-origins");
    }

    @Test
    void readRequestsAndNonApiPathsAreNotChecked() throws Exception {
        assertThat(passes("GET", "/api/cases")).isTrue();
        assertThat(passes("POST", "/other")).isTrue();
    }

    @Test
    @DisplayName("허용 목록이 비었거나 형식이 틀리면 설정을 만들 수 없다")
    void invalidSettingsFail() {
        assertThatThrownBy(() -> new OriginProperties(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new OriginProperties(List.of())).isInstanceOf(IllegalArgumentException.class);
        for (String bad : List.of("", "*", "example.test", "ftp://example.test", "http://example.test/",
                "http://example.test?a=1", "http://example.test#a", "http://*.example.test", "http://example.test:")) {
            assertThatThrownBy(() -> new OriginProperties(List.of(bad)))
                    .as(bad).isInstanceOf(IllegalArgumentException.class);
        }
    }

    private boolean passes(String method, String path, String... origins) throws Exception {
        MockHttpServletRequest request = request(method, path);
        for (String origin : origins) {
            request.addHeader("Origin", origin);
        }
        MockFilterChain chain = new MockFilterChain();
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, chain);
        assertThat(response.getStatus()).isEqualTo(chain.getRequest() != null ? 200 : 403);
        return chain.getRequest() != null;
    }

    private static MockHttpServletRequest request(String method, String path) {
        return new MockHttpServletRequest(method, path);
    }
}
