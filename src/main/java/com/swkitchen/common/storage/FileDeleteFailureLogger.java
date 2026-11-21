package com.swkitchen.common.storage;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * DB 에서는 지웠는데 저장소(S3)에서 지우지 못한 파일을 따로 모은다. logback-spring.xml 이 이 클래스의 기록을
 * logs/file-delete-failures.log 에 한 줄에 파일 하나씩 남기고, 이 키들을 보고 S3 에서 지운다
 */
@Slf4j
@Component
public class FileDeleteFailureLogger {

    public void record(String key, RuntimeException cause) {
        log.error("key={} reason={}", key, cause.toString());
    }
}
