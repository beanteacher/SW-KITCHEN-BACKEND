package com.swkitchen.common.storage;

import com.swkitchen.common.exception.AppException;
import com.swkitchen.common.exception.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 견적 요청에 첨부할 수 있는 형식: 사진(JPG·PNG·WEBP)과 도면(PDF). 이미지처럼 파일 앞부분으로 판별한다 */
@Getter
@RequiredArgsConstructor
public enum AttachmentType {

    JPG("jpg", "image/jpeg"),
    PNG("png", "image/png"),
    WEBP("webp", "image/webp"),
    PDF("pdf", "application/pdf");

    private static final byte[] PDF_HEAD = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    private final String extension;
    private final String contentType;

    public static AttachmentType detect(byte[] content) {
        if (content.length >= PDF_HEAD.length && Arrays.equals(content, 0, PDF_HEAD.length, PDF_HEAD, 0, PDF_HEAD.length)) {
            return PDF;
        }
        return ImageType.find(content)
            .map(image -> valueOf(image.name()))
            .orElseThrow(() -> new AppException(ErrorCode.FILE_INVALID_TYPE));
    }
}
