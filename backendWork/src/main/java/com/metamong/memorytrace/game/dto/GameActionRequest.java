package com.metamong.memorytrace.game.dto;

/** 게임 행동 요청의 공통 모양. 행동마다 가지지 않는 대상은 null이다. */
public interface GameActionRequest {

    String requestId();

    default Long clueId() {
        return null;
    }

    default Long caseSuspectId() {
        return null;
    }
}
