package com.metamong.memorytrace.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.metamong.memorytrace.auth.entity.User;
import com.metamong.memorytrace.auth.repository.UserRepository;
import com.metamong.memorytrace.auth.service.UserPrincipal;
import com.metamong.memorytrace.testdb.IntegrationTestSupport;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** 튜토리얼 완료 처리 (docs/tutorial_design.md 14). 모든 변경은 롤백한다. */
@AutoConfigureMockMvc
@Transactional
class TutorialIntegrationTest extends IntegrationTestSupport {

    private static final String PATH = "/api/me/tutorial/complete";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository users;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("새 회원은 기록이 없고, 완료하면 시각이 남으며, 다시 호출해도 최초 시각이 유지된다")
    void completeKeepsFirstTime() throws Exception {
        User user = users.saveAndFlush(
                User.signUp("tutorial_user", "not-used-in-this-test", "연습탐정", LocalDateTime.of(2026, 12, 5, 9, 0)));
        assertThat(completedAt(user)).isNull();
        expectCompleted(user, false);

        complete(user);
        assertThat(completedAt(user)).isNotNull();

        jdbc.update("UPDATE users SET tutorial_completed_at = '2026-12-01 10:00:00' WHERE user_id = ?", user.getId());
        complete(user);

        assertThat(completedAt(user)).isEqualTo(LocalDateTime.of(2026, 12, 1, 10, 0));
        // 로그인할 때의 세션 값이 아니라 DB의 현재 값을 보낸다
        expectCompleted(user, true);
    }

    @Test
    void anonymousIsRejected() throws Exception {
        mockMvc.perform(post(PATH)).andExpect(status().isUnauthorized());
    }

    private void expectCompleted(User user, boolean expected) throws Exception {
        mockMvc.perform(get("/api/auth/me").with(SecurityMockMvcRequestPostProcessors.user(UserPrincipal.from(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tutorialCompleted").value(expected));
    }

    private void complete(User user) throws Exception {
        mockMvc.perform(post(PATH).with(SecurityMockMvcRequestPostProcessors.user(UserPrincipal.from(user))))
                .andExpect(status().isNoContent());
    }

    private LocalDateTime completedAt(User user) {
        return jdbc.queryForObject("SELECT tutorial_completed_at FROM users WHERE user_id = ?",
                LocalDateTime.class, user.getId());
    }
}
