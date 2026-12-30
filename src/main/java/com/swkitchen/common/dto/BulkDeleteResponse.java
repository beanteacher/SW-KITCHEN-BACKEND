package com.swkitchen.common.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.swkitchen.common.exception.ErrorCode;
import java.util.List;

/** 일괄 삭제 결과. 실패한 항목은 요청 순서대로 담는다 */
public record BulkDeleteResponse(int deletedCount, List<Failure> failed) {

    public BulkDeleteResponse {
        failed = List.copyOf(failed);
    }

    @JsonProperty("failedCount")
    public int failedCount() {
        return failed.size();
    }

    public record Failure(Long id, String name, String code, String message) {

        public static Failure of(Long id, String name, ErrorCode code, String message) {
            return new Failure(id, name, code.name(), message);
        }
    }
}
