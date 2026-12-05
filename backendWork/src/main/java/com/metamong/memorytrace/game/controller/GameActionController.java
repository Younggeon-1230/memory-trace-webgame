package com.metamong.memorytrace.game.controller;

import com.metamong.memorytrace.auth.service.UserPrincipal;
import com.metamong.memorytrace.game.dto.AccusationRequest;
import com.metamong.memorytrace.game.dto.ActionResponse;
import com.metamong.memorytrace.game.dto.ExclusionRequest;
import com.metamong.memorytrace.game.dto.InvestigationRequest;
import com.metamong.memorytrace.game.service.GameActionFacade;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class GameActionController {

    private final GameActionFacade gameActionFacade;

    /** REJECTED도 오류가 아니라 200이다. */
    @PostMapping("/api/sessions/{sessionId}/investigations")
    public ActionResponse investigate(@AuthenticationPrincipal UserPrincipal principal,
                                      @PathVariable Long sessionId,
                                      @Valid @RequestBody InvestigationRequest request) {
        return gameActionFacade.investigate(principal.getUserId(), sessionId, request);
    }

    @PostMapping("/api/sessions/{sessionId}/exclusions")
    public ActionResponse exclude(@AuthenticationPrincipal UserPrincipal principal,
                                  @PathVariable Long sessionId,
                                  @Valid @RequestBody ExclusionRequest request) {
        return gameActionFacade.exclude(principal.getUserId(), sessionId, request);
    }

    @PostMapping("/api/sessions/{sessionId}/accusations")
    public ActionResponse accuse(@AuthenticationPrincipal UserPrincipal principal,
                                 @PathVariable Long sessionId,
                                 @Valid @RequestBody AccusationRequest request) {
        return gameActionFacade.accuse(principal.getUserId(), sessionId, request);
    }
}
