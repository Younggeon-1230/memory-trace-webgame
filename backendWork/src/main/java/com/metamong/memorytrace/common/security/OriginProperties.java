package com.metamong.memorytrace.common.security;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 운영에서 상태를 바꾸는 요청을 허용할 Origin 목록 (docs/backend_design.md 5.3).
 * 비어 있거나 형식이 틀리면 만들 수 없으므로 서버가 시작하지 않는다.
 */
@ConfigurationProperties("app.security")
public record OriginProperties(List<String> allowedOrigins) {

    public OriginProperties {
        if (allowedOrigins == null || allowedOrigins.isEmpty()) {
            throw new IllegalArgumentException(
                    "app.security.allowed-origins(APP_SECURITY_ALLOWED_ORIGINS)가 비어 있습니다.");
        }
        allowedOrigins = List.copyOf(allowedOrigins);
        allowedOrigins.forEach(origin -> normalize(origin).orElseThrow(() -> new IllegalArgumentException(
                "app.security.allowed-origins는 scheme://host[:port] 형식이어야 합니다: " + origin)));
    }

    /** 비교용으로 정규화한 허용 목록 */
    public Set<String> normalizedOrigins() {
        return allowedOrigins.stream()
                .map(origin -> normalize(origin).orElseThrow())
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * scheme과 host는 소문자로, 생략한 포트는 기본 포트로 맞춘다.
     * http(s)가 아니거나 사용자 정보·경로·쿼리·조각이 있으면 비어 있다.
     */
    static Optional<String> normalize(String origin) {
        try {
            URI uri = new URI(origin);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if (!(scheme.equals("http") || scheme.equals("https"))
                    || uri.getHost() == null || uri.getRawUserInfo() != null
                    || !uri.getRawPath().isEmpty() || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || uri.getRawAuthority().endsWith(":") || uri.getPort() > 65535) {
                return Optional.empty();
            }
            int port = uri.getPort() != -1 ? uri.getPort() : scheme.equals("http") ? 80 : 443;
            return Optional.of(scheme + "://" + uri.getHost().toLowerCase(Locale.ROOT) + ":" + port);
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
    }
}
