package com.metamong.memorytrace.game.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.util.Locale;

/** 증거 배제 요청. requestId의 규칙은 조사와 같다. */
public record ExclusionRequest(
        @NotNull(message = InvestigationRequest.REQUEST_ID_MESSAGE)
        @Pattern(regexp = InvestigationRequest.UUID_V4, message = InvestigationRequest.REQUEST_ID_MESSAGE)
        String requestId,

        @NotNull(message = ExclusionRequest.CLUE_ID_MESSAGE)
        @Positive(message = ExclusionRequest.CLUE_ID_MESSAGE)
        Long clueId,

        @NotNull(message = ExclusionRequest.SUSPECT_ID_MESSAGE)
        @Positive(message = ExclusionRequest.SUSPECT_ID_MESSAGE)
        Long caseSuspectId) implements GameActionRequest {

    static final String CLUE_ID_MESSAGE = "증거를 선택해 주세요.";
    static final String SUSPECT_ID_MESSAGE = "용의자를 선택해 주세요.";

    public ExclusionRequest {
        requestId = requestId == null ? null : requestId.toLowerCase(Locale.ROOT);
    }
}
