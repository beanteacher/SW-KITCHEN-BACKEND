package com.swkitchen.common.storage;

import com.swkitchen.common.exception.AppException;
import com.swkitchen.common.exception.ErrorCode;
import java.util.Arrays;
import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 올릴 수 있는 이미지 형식. 확장자·브라우저가 보낸 형식은 바꿔 보낼 수 있어 믿지 않고 파일 앞부분으로 판별한다 */
@Getter
@RequiredArgsConstructor
public enum ImageType {

    JPG("jpg", "image/jpeg"),
    PNG("png", "image/png"),
    WEBP("webp", "image/webp");

    private static final byte[] JPG_HEAD = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] PNG_HEAD = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    // WEBP 는 RIFF + 파일 길이 4바이트 + WEBP
    private static final byte[] RIFF = {'R', 'I', 'F', 'F'};
    private static final byte[] WEBP_MARK = {'W', 'E', 'B', 'P'};

    private final String extension;
    private final String contentType;

    public static ImageType detect(byte[] content) {
        return find(content).orElseThrow(() -> new AppException(ErrorCode.IMAGE_INVALID_TYPE));
    }

    /** 이미지가 아니면 비어 있다. 이미지 말고 다른 형식도 받는 곳(견적 첨부)이 쓴다 */
    public static Optional<ImageType> find(byte[] content) {
        if (startsWith(content, 0, JPG_HEAD)) {
            return Optional.of(JPG);
        }
        if (startsWith(content, 0, PNG_HEAD)) {
            return Optional.of(PNG);
        }
        if (startsWith(content, 0, RIFF) && startsWith(content, 8, WEBP_MARK)) {
            return Optional.of(WEBP);
        }
        return Optional.empty();
    }

    private static boolean startsWith(byte[] content, int offset, byte[] head) {
        return content.length >= offset + head.length
            && Arrays.equals(content, offset, offset + head.length, head, 0, head.length);
    }
}
