package com.swkitchen.estimate.service;

import com.swkitchen.common.dto.ErrorResponse;
import com.swkitchen.common.dto.PageResponse;
import com.swkitchen.common.exception.AppException;
import com.swkitchen.common.exception.ErrorCode;
import com.swkitchen.common.storage.AttachmentType;
import com.swkitchen.common.storage.EstimateFileStorage;
import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.domain.EstimateRequestFile;
import com.swkitchen.estimate.domain.EstimateStatus;
import com.swkitchen.estimate.dto.EstimateDto;
import com.swkitchen.estimate.repository.EstimateRequestFileRepository;
import com.swkitchen.estimate.repository.EstimateRequestRepository;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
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

    @Transactional(readOnly = true)
    public URI fileUrl(Long customerId, Long id, Long fileId) {
        EstimateRequest estimateRequest = requestRepository.findByIdAndCustomerId(id, customerId)
            .orElseThrow(() -> new AppException(ErrorCode.ESTIMATE_NOT_FOUND));
        EstimateRequestFile file = estimateRequest.getFiles().stream()
            .filter(found -> found.getId().equals(fileId))
            .findFirst()
            .orElseThrow(() -> new AppException(ErrorCode.ESTIMATE_FILE_NOT_FOUND));

        return fileStorage.presignedUrl(file.getFileKey(), file.getOriginalName());
    }

    // 남긴 첨부는 번호를 그대로 두고 순서만 맞춘다. 빠진 파일은 저장이 끝난 뒤 저장소에서도 지운다 (저장이 실패하면 남겨 둔다)
    // 행을 잠가 담당자가 맡는 것과 엇갈리지 않게 하고, 화면이 연 때의 version 으로 다른 기기에서 먼저 고친 것을 덮어쓰지 않게 한다
    // 저장소 확인은 잠그기 전에 해서 잠그는 시간을 줄인다
    public EstimateDto.Response update(Long customerId, Long id, EstimateDto.UpdateRequest request) {
        List<EstimateDto.FileRequest> files = request.filesOrEmpty();
        List<Long> sizes = storedSizes(customerId, files);
        EstimateRequest estimateRequest = requestRepository.findWithLockByIdAndCustomerId(id, customerId)
            .orElseThrow(() -> new AppException(ErrorCode.ESTIMATE_NOT_FOUND));
        checkEditable(estimateRequest.getStatus());
        if (estimateRequest.getVersion() != request.version()) {
            throw new AppException(ErrorCode.ESTIMATE_MODIFIED);
        }

        estimateRequest.changeSheet(request.toSheet(estimateRequest.getSheet().getCustomAgreedAt()));
        Map<String, EstimateRequestFile> current = estimateRequest.getFiles().stream()
            .collect(Collectors.toMap(EstimateRequestFile::getFileKey, Function.identity()));
        for (int i = 0; i < files.size(); i++) {
            EstimateDto.FileRequest file = files.get(i);
            EstimateRequestFile kept = current.remove(file.key());
            if (kept != null) {
                kept.changeSortOrder(i + 1);
                continue;
            }
            fileRepository.save(EstimateRequestFile.create(estimateRequest, file.key(), file.originalName(), sizes.get(i).intValue(), i + 1));
        }
        current.values().forEach(removed -> {
            estimateRequest.removeFile(removed);
            fileRepository.delete(removed);
        });
        requestRepository.increaseVersion(estimateRequest);
        requestRepository.flush();
        deleteAfterCommit(List.copyOf(current.keySet()));

        return EstimateDto.Response.from(estimateRequest);
    }

    // 잡아 둔 수량 되돌리기는 견적 완료에서 수량을 잡는 기능을 만들 때 함께 넣는다
    public EstimateDto.Response cancel(Long customerId, Long id) {
        EstimateRequest estimateRequest = requestRepository.findWithLockByIdAndCustomerId(id, customerId)
            .orElseThrow(() -> new AppException(ErrorCode.ESTIMATE_NOT_FOUND));
        if (estimateRequest.getStatus() == EstimateStatus.ORDERED || estimateRequest.getStatus() == EstimateStatus.CANCELED) {
            throw new AppException(ErrorCode.ESTIMATE_NOT_EDITABLE);
        }

        estimateRequest.cancel(LocalDateTime.now());
        requestRepository.flush();

        return EstimateDto.Response.from(estimateRequest);
    }

    // 관리자는 모든 견적을, 담당자는 견적 요청과 자기가 맡은 견적만 본다
    @Transactional(readOnly = true)
    public PageResponse<EstimateDto.AdminSummaryResponse> searchAdmin(Long staffId, EstimateDto.AdminSearchRequest request, Pageable pageable) {
        Long assignedTo = accountRepository.getReferenceById(staffId).getRole() == Role.ADMIN ? null : staffId;

        return PageResponse.from(
            requestRepository.searchAdmin(request, assignedTo, pageable).map(EstimateDto.AdminSummaryResponse::from));
    }

    @Transactional(readOnly = true)
    public EstimateDto.CountResponse countRequested() {
        return new EstimateDto.CountResponse(requestRepository.countByStatus(EstimateStatus.REQUESTED));
    }

    @Transactional(readOnly = true)
    public PageResponse<EstimateDto.SummaryResponse> searchMine(Long customerId, Pageable pageable) {
        return PageResponse.from(
            requestRepository.findCustomerPage(customerId, pageable).map(EstimateDto.SummaryResponse::from));
    }

    @Transactional(readOnly = true)
    public EstimateDto.Response getMine(Long customerId, Long id) {
        EstimateRequest request = requestRepository.findByIdAndCustomerId(id, customerId)
            .orElseThrow(() -> new AppException(ErrorCode.ESTIMATE_NOT_FOUND));

        return EstimateDto.Response.from(request);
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

    // 담당자가 맡은 뒤에는 요청서를 고치지 않는다. 바뀐 값은 담당자가 견적서에 적는다
    private static void checkEditable(EstimateStatus status) {
        switch (status) {
            case REQUESTED -> {
            }
            case ASSIGNED, QUOTED -> throw new AppException(ErrorCode.ESTIMATE_ALREADY_ASSIGNED);
            case ORDERED, CANCELED -> throw new AppException(ErrorCode.ESTIMATE_NOT_EDITABLE);
        }
    }

    private void deleteAfterCommit(List<String> keys) {
        if (keys.isEmpty()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                keys.forEach(fileStorage::delete);
            }
        });
    }

    private static byte[] read(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
