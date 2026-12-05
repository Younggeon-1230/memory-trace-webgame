package com.metamong.memorytrace.record.controller;

import com.metamong.memorytrace.auth.service.UserPrincipal;
import com.metamong.memorytrace.common.web.PageResponse;
import com.metamong.memorytrace.record.dto.ActionLogResponse;
import com.metamong.memorytrace.record.dto.CaseRecordSummaryResponse;
import com.metamong.memorytrace.record.dto.SessionRecordResponse;
import com.metamong.memorytrace.record.service.MyRecordService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me")
@RequiredArgsConstructor
public class MyRecordController {

    private final MyRecordService myRecordService;

    @GetMapping("/summary")
    public List<CaseRecordSummaryResponse> summary(@AuthenticationPrincipal UserPrincipal principal) {
        return myRecordService.summary(principal.getUserId());
    }

    @GetMapping("/sessions")
    public PageResponse<SessionRecordResponse> sessions(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) @Positive Long caseId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(100) int size) {
        return myRecordService.sessions(principal.getUserId(), caseId, page, size);
    }

    @GetMapping("/sessions/{sessionId}/actions")
    public List<ActionLogResponse> actions(@AuthenticationPrincipal UserPrincipal principal,
                                           @PathVariable Long sessionId) {
        return myRecordService.timeline(principal.getUserId(), sessionId);
    }
}
