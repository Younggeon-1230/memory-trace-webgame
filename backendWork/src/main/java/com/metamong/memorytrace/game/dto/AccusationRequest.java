package com.metamong.memorytrace.game.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.util.Locale;

/** 최종 지목 요청. requestId의 규칙은 조사와 같다. */
public record AccusationRequest(
        @NotNull(message = InvestigationRequest.REQUEST_ID_MESSAGE)
        @Pattern(regexp = InvestigationRequest.UUID_V4, message = InvestigationRequest.REQUEST_ID_MESSAGE)
        String requestId,

        @NotNull(message = ExclusionRequest.SUSPECT_ID_MESSAGE)
        @Positive(message = ExclusionRequest.SUSPECT_ID_MESSAGE)
        Long caseSuspectId) implements GameActionRequest {

    public AccusationRequest {
        requestId = requestId == null ? null : requestId.toLowerCase(Locale.ROOT);
    }
}
