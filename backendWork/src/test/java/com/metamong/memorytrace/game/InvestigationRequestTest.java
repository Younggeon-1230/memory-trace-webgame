package com.metamong.memorytrace.game;

import static org.assertj.core.api.Assertions.assertThat;

import com.metamong.memorytrace.game.dto.InvestigationRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 조사 요청의 입력 검증 (docs/api_spec.md 0장의 requestId 규칙). DB 없이 실행한다. */
class InvestigationRequestTest {

    private static final String VALID_ID = "8f1c2a3b-4d5e-4f60-9a1b-2c3d4e5f6a7b";

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeFactory() {
        factory.close();
    }

    @Test
    void acceptsUuidV4AndNormalizesToLowerCase() {
        InvestigationRequest request = new InvestigationRequest(VALID_ID.toUpperCase(), 20L);

        assertThat(messages(request)).isEmpty();
        assertThat(request.requestId()).isEqualTo(VALID_ID);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {
            "", " ", "abc",
            // 버전이 4가 아님
            "8f1c2a3b-4d5e-1f60-9a1b-2c3d4e5f6a7b",
            // variant가 8·9·a·b가 아님
            "8f1c2a3b-4d5e-4f60-7a1b-2c3d4e5f6a7b",
            // 16진수가 아닌 글자, 길이, 앞뒤 공백, 붙임표 없음
            "8f1c2a3b-4d5e-4f60-9a1b-2c3d4e5f6a7g",
            "8f1c2a3b-4d5e-4f60-9a1b-2c3d4e5f6a7",
            " 8f1c2a3b-4d5e-4f60-9a1b-2c3d4e5f6a7b",
            "8f1c2a3b-4d5e-4f60-9a1b-2c3d4e5f6a7b\n",
            "8f1c2a3b4d5e4f609a1b2c3d4e5f6a7b",
    })
    void rejectsMissingOrNonV4RequestId(String requestId) {
        assertThat(messages(new InvestigationRequest(requestId, 20L))).containsExactly("requestId가 필요합니다.");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, -1})
    void rejectsMissingOrNonPositiveClueId(Long clueId) {
        assertThat(messages(new InvestigationRequest(VALID_ID, clueId))).containsExactly("조사할 곳을 확인해 주세요.");
    }

    private static List<String> messages(InvestigationRequest request) {
        return validator.validate(request).stream().map(ConstraintViolation::getMessage).toList();
    }
}
