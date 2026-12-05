package com.metamong.memorytrace.common.web;

import java.util.List;

/** 페이지 응답. Spring의 Page를 직접 직렬화하지 않는다 (docs/backend_design.md 4.12). */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements) {
}
