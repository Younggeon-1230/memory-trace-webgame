package com.metamong.memorytrace.common;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.metamong.memorytrace.common.config.SecurityConfig;
import com.metamong.memorytrace.common.security.JsonAccessDeniedHandler;
import com.metamong.memorytrace.common.security.JsonAuthenticationEntryPoint;
import com.metamong.memorytrace.common.security.SecurityErrorWriter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/** T29: 화면 경로의 새로고침. 프론트 빌드 대신 테스트용 static/index.html을 쓴다. */
@WebMvcTest(controllers = SpaRoutingTest.NoController.class)
@Import({SecurityConfig.class, SecurityErrorWriter.class,
        JsonAuthenticationEntryPoint.class, JsonAccessDeniedHandler.class})
class SpaRoutingTest {

    static class NoController {
    }

    @Autowired
    private MockMvc mockMvc;

    @ParameterizedTest
    @ValueSource(strings = {"/login", "/cases", "/play/3", "/result/15", "/mypage", "/unknown/path"})
    @DisplayName("화면 경로는 로그인 없이 index.html")
    void screenPathsReturnIndex(String path) throws Exception {
        mockMvc.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("spa-test-index")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/scenes/none.webp", "/assets/none.js", "/play/none.png"})
    @DisplayName("없는 파일은 index.html이 아닌 404")
    void missingFilesAreNotFound(String path) throws Exception {
        mockMvc.perform(get(path))
                .andExpect(status().isNotFound())
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("spa-test-index"))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api", "/api/xxx", "/api/sessions/1/xxx"})
    @DisplayName("없는 API는 GET·POST 모두 JSON 404")
    void missingApiIsJsonNotFound(String path) throws Exception {
        mockMvc.perform(get(path).with(user("tester")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(post(path).with(user("tester")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
}
