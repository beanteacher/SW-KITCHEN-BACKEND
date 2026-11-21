package com.swkitchen.estimate.service;

import com.swkitchen.common.dto.ErrorResponse;
import com.swkitchen.common.exception.AppException;
import com.swkitchen.common.exception.ErrorCode;
import com.swkitchen.common.storage.AttachmentType;
import com.swkitchen.common.storage.EstimateFileStorage;
import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.domain.EstimateRequestFile;
import com.swkitchen.estimate.dto.EstimateDto;
import com.swkitchen.estimate.repository.EstimateRequestFileRepository;
import com.swkitchen.estimate.repository.EstimateRequestRepository;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.repository.AccountRepository;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** 고객의 견적 요청. 첨부를 먼저 올려 키를 받아 두고, 요청서를 보낼 때 그 키를 넣는다 */
@Service
@RequiredArgsConstructor
@Transactional
public class EstimateService {

    private final EstimateRequestRepository requestRepository;
    private final EstimateRequestFileRepository fileRepository;
    private final AccountRepository accountRepository;
    private final EstimateFileStorage fileStorage;

    public EstimateDto.FileUploadResponse uploadFile(Long customerId, MultipartFile file) {
        byte[] content = read(file);
        AttachmentType type = AttachmentType.detect(content);
        String key = fileStorage.upload(content, type, customerId);

        return new EstimateDto.FileUploadResponse(key, file.getOriginalFilename(), content.length);
    }

    public EstimateDto.Response create(Long customerId, EstimateDto.CreateRequest request) {
        List<EstimateDto.FileRequest> files = request.filesOrEmpty();
        List<Long> sizes = storedSizes(customerId, files);

        Account customer = accountRepository.getReferenceById(customerId);
        EstimateRequest estimateRequest = requestRepository.save(EstimateRequest.create(customer, request.toSheet(LocalDateTime.now())));
        for (int i = 0; i < files.size(); i++) {
            EstimateDto.FileRequest file = files.get(i);
            fileRepository.save(EstimateRequestFile.create(estimateRequest, file.key(), file.originalName(), sizes.get(i).intValue(), i + 1));
        }
        requestRepository.flush();

        return EstimateDto.Response.from(estimateRequest);
    }

    // 키는 이 고객이 올린 파일이어야 한다. 크기는 화면이 보낸 값을 믿지 않고 저장소에서 읽는다
    private List<Long> storedSizes(Long customerId, List<EstimateDto.FileRequest> files) {
        List<Long> sizes = new ArrayList<>();
        List<ErrorResponse.FieldError> errors = new ArrayList<>();
        for (int i = 0; i < files.size(); i++) {
            EstimateFileStorage.StoredFile stored = fileStorage.find(files.get(i).key())
                .filter(found -> customerId.equals(found.ownerId()))
                .orElse(null);
            if (stored == null) {
                errors.add(new ErrorResponse.FieldError("files[%d].key".formatted(i), ErrorCode.FILE_NOT_FOUND.getMessage()));
                continue;
            }
            sizes.add(stored.sizeBytes());
        }
        if (!errors.isEmpty()) {
            throw new AppException(ErrorCode.FILE_NOT_FOUND, errors);
        }
        return sizes;
    }

    private static byte[] read(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
