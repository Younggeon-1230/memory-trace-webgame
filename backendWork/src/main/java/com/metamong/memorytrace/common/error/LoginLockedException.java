package com.metamong.memorytrace.common.error;

/** 로그인 실패가 반복되어 잠긴 아이디 (401). 계정이 있는지는 알리지 않는다. */
public class LoginLockedException extends ApiException {

    public static final String MESSAGE = "로그인에 여러 번 실패했습니다. 5분 뒤 다시 시도해 주세요.";

    public LoginLockedException() {
        super(ErrorCode.UNAUTHORIZED, MESSAGE);
    }
}
