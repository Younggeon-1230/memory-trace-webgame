package com.metamong.memorytrace.common.security;

import com.metamong.memorytrace.common.error.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 운영 전용 CSRF 방어 (docs/backend_design.md 5.3). /api/** 의 상태 변경 요청은 Origin 헤더가
 * 정확히 하나이고 허용 목록에 있어야 한다. Referer·Host·X-Forwarded-* 로 대신하지 않는다.
 * 빈으로 등록하지 않고 SecurityConfig가 필터 체인에만 넣는다.
 */
@Slf4j
public class OriginCheckFilter extends OncePerRequestFilter {

    private static final Set<String> STATE_CHANGING = Set.of("POST", "PUT", "PATCH", "DELETE");

    private final RequestMatcher apiPaths = PathPatternRequestMatcher.withDefaults().matcher("/api/**");
    private final Set<String> allowedOrigins;
    private final SecurityErrorWriter errorWriter;

    public OriginCheckFilter(OriginProperties properties, SecurityErrorWriter errorWriter) {
        this.allowedOrigins = properties.normalizedOrigins();
        this.errorWriter = errorWriter;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !(STATE_CHANGING.contains(request.getMethod()) && apiPaths.matches(request));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        List<String> origins = Collections.list(request.getHeaders(HttpHeaders.ORIGIN));
        boolean allowed = origins.size() == 1
                && OriginProperties.normalize(origins.get(0)).map(allowedOrigins::contains).orElse(false);
        if (!allowed) {
            // 거절 사유는 로그에만 남긴다. 응답에는 받은 값도 허용 목록도 넣지 않는다.
            log.warn("Origin 거절: {} {} origin={}", request.getMethod(), request.getRequestURI(), origins);
            errorWriter.write(response, ErrorCode.FORBIDDEN);
            return;
        }
        chain.doFilter(request, response);
    }
}
