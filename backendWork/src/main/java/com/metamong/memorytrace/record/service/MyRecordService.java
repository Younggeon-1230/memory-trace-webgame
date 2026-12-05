package com.metamong.memorytrace.record.service;

import com.metamong.memorytrace.cases.entity.CaseFile;
import com.metamong.memorytrace.cases.repository.CaseFileRepository;
import com.metamong.memorytrace.common.error.NotSessionOwnerException;
import com.metamong.memorytrace.common.error.ResourceNotFoundException;
import com.metamong.memorytrace.common.error.SessionInProgressException;
import com.metamong.memorytrace.common.web.PageResponse;
import com.metamong.memorytrace.game.entity.PlaySession;
import com.metamong.memorytrace.game.entity.SessionStatus;
import com.metamong.memorytrace.game.repository.PlaySessionRepository;
import com.metamong.memorytrace.record.dto.ActionLogResponse;
import com.metamong.memorytrace.record.dto.CaseRecordSummaryResponse;
import com.metamong.memorytrace.record.dto.SessionRecordResponse;
import com.metamong.memorytrace.record.repository.MyRecordQueryRepository;
import com.metamong.memorytrace.record.repository.MyRecordQueryRepository.ClueCount;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 마이페이지. 로그인한 회원의 기록만 읽으며, 사건의 공개·검증 상태와 관계없이 보여 준다 (7.5). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MyRecordService {

    private final MyRecordQueryRepository records;
    private final CaseFileRepository caseFileRepository;
    private final PlaySessionRepository playSessionRepository;

    /** 공개 중인 사건 전부와, 내 수사(진행 중 포함)가 있는 비공개 사건 (D17) */
    public List<CaseRecordSummaryResponse> summary(Long userId) {
        Map<Long, List<PlaySession>> mine = records.findAllSessions(userId).stream()
                .collect(Collectors.groupingBy(session -> session.getCaseFile().getId()));
        Set<Long> published = caseFileRepository.findPublished().stream()
                .map(CaseFile::getId)
                .collect(Collectors.toSet());
        return caseFileRepository.findAll(Sort.by("displayOrder", "id")).stream()
                .filter(caseFile -> published.contains(caseFile.getId()) || mine.containsKey(caseFile.getId()))
                .map(caseFile -> CaseRecordSummaryResponse.of(
                        caseFile, mine.getOrDefault(caseFile.getId(), List.of())))
                .toList();
    }

    public PageResponse<SessionRecordResponse> sessions(Long userId, Long caseId, int page, int size) {
        // DB의 시작 위치(int)를 넘는 페이지는 첫 페이지로 개수만 세고 빈 목록을 돌려준다
        boolean beyond = (long) page * size > Integer.MAX_VALUE;
        Page<PlaySession> found = records.findSessions(userId, caseId, PageRequest.of(beyond ? 0 : page, size));
        List<PlaySession> sessions = beyond ? List.of() : found.getContent();
        if (sessions.isEmpty()) {
            return new PageResponse<>(List.of(), page, size, found.getTotalElements());
        }
        Map<Long, Long> collected = byId(records.countCollectedSceneClues(
                sessions.stream().map(PlaySession::getId).toList()));
        Map<Long, Long> total = byId(records.countSceneClues(
                sessions.stream().map(session -> session.getCaseFile().getId()).distinct().toList()));
        return new PageResponse<>(sessions.stream()
                .map(session -> SessionRecordResponse.of(session,
                        collected.getOrDefault(session.getId(), 0L).intValue(),
                        total.getOrDefault(session.getCaseFile().getId(), 0L).intValue()))
                .toList(), page, size, found.getTotalElements());
    }

    /** 존재(404) → 소유자(403) → 종료 여부(409). 진행 중에는 거절 기록으로 미수집 단서 이름이 드러날 수 있다 (D10). */
    public List<ActionLogResponse> timeline(Long userId, Long sessionId) {
        PlaySession session = playSessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("수사 기록을 찾을 수 없습니다."));
        if (!session.getUser().getId().equals(userId)) {
            throw new NotSessionOwnerException();
        }
        if (session.getStatus() == SessionStatus.IN_PROGRESS) {
            throw new SessionInProgressException();
        }
        return records.findTimeline(sessionId).stream().map(ActionLogResponse::of).toList();
    }

    private static Map<Long, Long> byId(List<ClueCount> counts) {
        return counts.stream().collect(Collectors.toMap(ClueCount::id, ClueCount::count));
    }
}
