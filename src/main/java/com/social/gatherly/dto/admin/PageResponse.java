package com.social.gatherly.dto.admin;

import lombok.Builder;
import lombok.Getter;
import org.springframework.data.domain.Page;

import java.util.List;
import java.util.function.Function;

//공통 페이지네이션 응답
@Getter
@Builder
public class PageResponse<T> {
    private List<T> content;  //현재 페이지 데이터
    private int page;         //현재 페이지 번호 (0부터 시작)
    private int size;         //한 페이지당 개수
    private long total;       //전체 데이터 수
    private int totalPages;   //전체 페이지 수
    private boolean first;    //첫 페이지 여부
    private boolean last;     //마지막 페이지 여부

    public static <E, T> PageResponse<T> of(Page<E> page, Function<E, T> mapper) {
        return of(page, page.getContent().stream().map(mapper).toList());
    }

    //content 를 미리 변환한 경우 (예: 페이지 전체를 한 번에 집계한 뒤 변환)
    public static <T> PageResponse<T> of(Page<?> page, List<T> content) {
        return PageResponse.<T>builder()
                .content(content)
                .page(page.getNumber())
                .size(page.getSize())
                .total(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .first(page.isFirst())
                .last(page.isLast())
                .build();
    }
}
