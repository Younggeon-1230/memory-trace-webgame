package com.metamong.memorytrace.game.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.util.Locale;

/** 현장 조사 요청. requestId는 소문자로 바꾼 값을 검사하고 저장·비교한다 (docs/api_spec.md 0장). */
public record InvestigationRequest(
        @NotNull(message = InvestigationRequest.REQUEST_ID_MESSAGE)
        @Pattern(regexp = InvestigationRequest.UUID_V4, message = InvestigationRequest.REQUEST_ID_MESSAGE)
        String requestId,

        @NotNull(message = InvestigationRequest.CLUE_ID_MESSAGE)
        @Positive(message = InvestigationRequest.CLUE_ID_MESSAGE)
        Long clueId) implements GameActionRequest {

    static final String UUID_V4 = "^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$";
    static final String REQUEST_ID_MESSAGE = "requestId가 필요합니다.";
    static final String CLUE_ID_MESSAGE = "조사할 곳을 확인해 주세요.";

    public InvestigationRequest {
        requestId = requestId == null ? null : requestId.toLowerCase(Locale.ROOT);
    }
}
