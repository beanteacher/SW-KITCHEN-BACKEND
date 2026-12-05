package com.swkitchen.common.storage;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/**
 * 견적 요청 첨부를 S3 의 estimates/ 아래에 올린다. 공개 주소가 없고, 볼 때마다 서버가 권한을 보고 짧은 주소를 준다.
 * 요청서를 보낼 때 남이 올린 파일 키를 넣지 못하게, 올린 계정을 파일 정보(metadata)에 적어 둔다
 */
@Component
@RequiredArgsConstructor
public class EstimateFileStorage {

    // 키 모양({폴더}{UUID}.{확장자})은 요청 검사(@StorageKey)도 함께 쓴다
    public static final String FOLDER = "estimates/";
    private static final String OWNER = "owner";
    private static final Duration URL_TTL = Duration.ofMinutes(5);

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final StorageProperties properties;

    public record StoredFile(long sizeBytes, Long ownerId) {
    }

    /** 올린 파일의 키(예: estimates/{UUID}.pdf)를 돌려준다 */
    public String upload(byte[] content, AttachmentType type, Long ownerId) {
        String key = FOLDER + UUID.randomUUID() + "." + type.getExtension();
        PutObjectRequest request = PutObjectRequest.builder()
            .bucket(properties.bucket())
            .key(key)
            .contentType(type.getContentType())
            .metadata(Map.of(OWNER, ownerId.toString()))
            .build();
        s3Client.putObject(request, RequestBody.fromBytes(content));
        return key;
    }

    /** 없는 키면 비어 있다 */
    public Optional<StoredFile> find(String key) {
        try {
            HeadObjectResponse head = s3Client.headObject(request -> request
                .bucket(properties.bucket())
                .key(key));
            String owner = head.metadata().get(OWNER);
            return Optional.of(new StoredFile(head.contentLength(), owner == null ? null : Long.valueOf(owner)));
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        }
    }

    public void delete(String key) {
        s3Client.deleteObject(request -> request
            .bucket(properties.bucket())
            .key(key));
    }

    /** 5분 동안만 열리는 주소. 브라우저가 올린 때의 파일 이름으로 보여주고 저장하게 한다 */
    public URI presignedUrl(String key, String originalName) {
        String disposition = ContentDisposition.inline()
            .filename(originalName, StandardCharsets.UTF_8)
            .build()
            .toString();
        return URI.create(s3Presigner.presignGetObject(request -> request
                .signatureDuration(URL_TTL)
                .getObjectRequest(object -> object
                    .bucket(properties.bucket())
                    .key(key)
                    .responseContentDisposition(disposition)))
            .url()
            .toString());
    }
}
