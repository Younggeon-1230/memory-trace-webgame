package com.metamong.memorytrace.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.metamong.memorytrace.testdb.IntegrationTestSupport;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

/** prod 프로필의 실제 서버(임의 포트)와 테스트 DB를 쓰는 기반. 만든 회원은 지운다. */
abstract class ProdServerSupport extends IntegrationTestSupport {

    static final String ORIGIN = "http://allowed.test:8080";
    static final String LOGIN_ID = "prod_origin_user";
    static final String SIGNUP = """
            {"loginId":"prod_origin_user","password":"pass1234!","nickname":"운영탐정"}""";
    static final String LOGIN = """
            {"loginId":"prod_origin_user","password":"pass1234!"}""";

    private final HttpClient client = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;
    @Autowired
    private DataSource dataSource;

    @AfterEach
    void removeOwnUser() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            verifyTestDatabase(connection);
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("DELETE FROM users WHERE login_id = '" + LOGIN_ID + "'");
            }
        }
    }

    int userCount() {
        return new JdbcTemplate(dataSource).queryForObject(
                "SELECT COUNT(*) FROM users WHERE login_id = ?", Integer.class, LOGIN_ID);
    }

    HttpResponse<String> post(String path, String json, String origin, String cookie)
            throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json));
        if (origin != null) {
            request.header("Origin", origin);
        }
        if (cookie != null) {
            request.header("Cookie", cookie);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    /** 가입하고 로그인해 세션 쿠키의 Set-Cookie 값을 돌려준다. */
    String signUpAndLogin() throws IOException, InterruptedException {
        assertThat(post("/api/auth/signup", SIGNUP, ORIGIN, null).statusCode()).isEqualTo(201);
        HttpResponse<String> login = post("/api/auth/login", LOGIN, ORIGIN, null);
        assertThat(login.statusCode()).isEqualTo(200);
        return login.headers().allValues("Set-Cookie").stream()
                .filter(value -> value.startsWith("JSESSIONID="))
                .findFirst()
                .orElseThrow();
    }
}
