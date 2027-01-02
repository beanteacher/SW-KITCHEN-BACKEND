package com.swkitchen.estimate.service;

import com.swkitchen.common.dto.ErrorResponse;
import com.swkitchen.common.dto.PageResponse;
import com.swkitchen.common.exception.AppException;
import com.swkitchen.common.exception.ErrorCode;
import com.swkitchen.common.storage.AttachmentType;
import com.swkitchen.common.storage.EstimateFileStorage;
import com.swkitchen.common.storage.FileDeleteFailureLogger;
import com.swkitchen.estimate.domain.Address;
import com.swkitchen.estimate.domain.Estimate;
import com.swkitchen.estimate.domain.EstimateItem;
import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.domain.EstimateRequestFile;
import com.swkitchen.estimate.domain.EstimateStatus;
import com.swkitchen.estimate.domain.ItemType;
import com.swkitchen.estimate.domain.KitchenSpec;
import com.swkitchen.estimate.dto.EstimateDto;
import com.swkitchen.estimate.repository.EstimateItemRepository;
import com.swkitchen.estimate.repository.EstimateRepository;
import com.swkitchen.estimate.repository.EstimateRequestFileRepository;
import com.swkitchen.estimate.repository.EstimateRequestRepository;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.AccountIdentity;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountIdentityRepository;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.order.domain.OrderStatus;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.repository.SalesOrderItemRepository;
import com.swkitchen.order.repository.SalesOrderRepository;
import com.swkitchen.order.service.OrderService;
import com.swkitchen.product.domain.ProductOption;
import com.swkitchen.product.repository.ProductOptionRepository;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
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
    private final AccountIdentityRepository identityRepository;
    private final EstimateRepository estimateRepository;
    private final EstimateItemRepository itemRepository;
    private final ProductOptionRepository optionRepository;
    private final SalesOrderRepository orderRepository;
    private final SalesOrderItemRepository orderItemRepository;
    private final OrderService orderService;
    private final EstimateFileStorage fileStorage;
    private final FileDeleteFailureLogger fileDeleteFailureLogger;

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

        return EstimateDto.Response.of(estimateRequest, null, null);
    }

    @Transactional(readOnly = true)
    public URI fileUrl(Long customerId, Long id, Long fileId) {
        EstimateRequest estimateRequest = requestRepository.findByIdAndCustomerId(id, customerId)
            .orElseThrow(() -> new AppException(ErrorCode.ESTIMATE_NOT_FOUND));

        return presignedUrl(estimateRequest, fileId);
    }

    @Transactional(readOnly = true)
    public URI fileUrlForStaff(Long staffId, Long id, Long fileId) {
        EstimateRequest estimateRequest = requestRepository.findById(id)
            .orElseThrow(() -> new AppException(ErrorCode.ESTIMATE_NOT_FOUND));
        checkVisible(staffId, estimateRequest);

        return presignedUrl(estimateRequest, fileId);
    }

    private URI presignedUrl(EstimateRequest estimateRequest, Long fileId) {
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

        return EstimateDto.Response.of(estimateRequest, null, null);
    }

    public EstimateDto.Response cancel(Long customerId, Long id) {
        EstimateRequest estimateRequest = requestRepository.findWithLockByIdAndCustomerId(id, customerId)
            .orElseThrow(() -> new AppException(ErrorCode.ESTIMATE_NOT_FOUND));
        if (!estimateRequest.isCancelableByCustomer()) {
            throw new AppException(ErrorCode.ESTIMATE_NOT_EDITABLE);
        }
        Estimate estimate = cancel(estimateRequest);

        return EstimateDto.Response.of(estimateRequest, estimate, null);
    }

    // 직원 취소. 견적 요청은 모든 직원이, 그 밖에는 맡은 담당자와 관리자만 취소한다. 결제 중인 견적 주문도 함께 끝낸다
    public EstimateDto.AdminResponse cancelByStaff(Long staffId, Long id) {
        EstimateRequest estimateRequest = requestRepository.findWithLockById(id)
            .orElseThrow(() -> new AppException(ErrorCode.ESTIMATE_NOT_FOUND));
        checkVisible(staffId, estimateRequest);
        cancel(estimateRequest);
        orderService.endForCanceledEstimate(accountRepository.getReferenceById(staffId), id);

        // 맡기 전에 취소하면 그 뒤로는 관리자만 보지만, 취소한 직원에게는 결과를 돌려준다
        return adminResponse(estimateRequest);
    }

    // 견적 요청은 REQUESTED로 조회한다. 그 외 상태에서 담당자는 자기가 맡은 견적만 본다
    @Transactional(readOnly = true)
    public PageResponse<EstimateDto.AdminSummaryResponse> searchAdmin(Long staffId, EstimateDto.AdminSearchRequest request, Pageable pageable) {
        boolean admin = accountRepository.getReferenceById(staffId).getRole() == Role.ADMIN;
        if (!admin && request.staffId() != null) {
            throw new AppException(ErrorCode.FORBIDDEN);
        }

        Long assignedTo = request.staffId();
        if (!admin && request.status() != EstimateStatus.REQUESTED) {
            assignedTo = staffId;
        }

        return PageResponse.from(
            requestRepository.searchAdmin(request, assignedTo, pageable).map(EstimateDto.AdminSummaryResponse::from));
    }

    // 맡지 못했으면 이유를 나눠 알린다. 다른 직원이 먼저 맡았거나, 그사이 고객이 취소했다
    public void assign(Long staffId, Long id) {
        if (requestRepository.assign(id, staffId, LocalDateTime.now()) == 1) {
            return;
        }
        EstimateStatus status = requestRepository.findById(id)
            .map(EstimateRequest::getStatus)
            .orElseThrow(() -> new AppException(ErrorCode.ESTIMATE_NOT_FOUND));
        throw new AppException(status == EstimateStatus.CANCELED ? ErrorCode.ESTIMATE_NOT_EDITABLE : ErrorCode.ESTIMATE_ALREADY_ASSIGNED);
    }

    // 휴대폰 번호는 누가 맡은 뒤에만 보인다. 소셜로만 가입해 본인확인 정보가 없는 고객은 비어 있다
    // 주문이 된 견적은 주문을 처리하는 모든 직원이 주문 상세 [견적서 조회]로 읽는다 (주문에는 담당자가 없다)
    @Transactional(readOnly = true)
    public EstimateDto.AdminResponse getAdmin(Long staffId, Long id) {
        EstimateRequest request = requestRepository.findById(id)
            .orElseThrow(() -> new AppException(ErrorCode.ESTIMATE_NOT_FOUND));
        if (!orderRepository.existsByEstimateRequestIdAndStatusNotIn(id, OrderStatus.HIDDEN)) {
            checkVisible(staffId, request);
        }

        return adminResponse(request);
    }

    // 한 트랜잭션이라 수량이 모자라거나 하나라도 실패하면 견적서·품목·잡아 둔 수량이 모두 요청 전과 같다
    // 잠금 순서는 늘 견적 요청 → 제품 옵션(id 순)이다
    public EstimateDto.AdminResponse complete(Long staffId, Long id, EstimateDto.CompleteRequest request) {
        EstimateRequest estimateRequest = requestRepository.findWithLockById(id)
            .orElseThrow(() -> new AppException(ErrorCode.ESTIMATE_NOT_FOUND));
        checkVisible(staffId, estimateRequest);
        if (estimateRequest.getStatus() != EstimateStatus.ASSIGNED && estimateRequest.getStatus() != EstimateStatus.QUOTED) {
            throw new AppException(ErrorCode.ESTIMATE_NOT_EDITABLE);
        }
        // 고객이 결제하는 동안 금액이 바뀌지 않게 한다. [결제하기]도 같은 견적 행을 먼저 잠가 둘이 겹치지 않는다
        if (orderRepository.existsByEstimateRequestIdAndStatusIn(id, OrderStatus.AWAITING_PAYMENT)) {
            throw new AppException(ErrorCode.ESTIMATE_PAYMENT_IN_PROGRESS);
        }
        Estimate estimate = estimateRepository.findByEstimateRequestId(id).orElse(null);
        LocalDateTime lastCompletedAt = estimate == null ? null : estimate.lastCompletedAt();
        if (!Objects.equals(lastCompletedAt, request.basedOn())) {
            throw new AppException(ErrorCode.ESTIMATE_MODIFIED);
        }

        List<EstimateItem> before = estimate == null ? List.of() : List.copyOf(estimate.getItems());
        Map<Long, EstimateItem> kept = keptItems(before, request.items());
        Map<Long, ProductOption> options = lockOptions(before, request.items());
        Map<Long, Integer> oldReserved = reservedByOption(before);
        Map<Long, Integer> newReserved = newReservedByOption(request.items(), kept, options);
        checkStock(request.items(), kept, options, oldReserved, newReserved);
        changeReserved(oldReserved, newReserved);

        // DB 는 마이크로초까지 저장한다. 응답과 다음 basedOn 이 맞도록 같은 정밀도로 자른다
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
        Account staff = accountRepository.getReferenceById(staffId);
        KitchenSpec kitchen = KitchenSpec.of(request.storeArea(), request.kitchenArea(), request.gasType(), request.powerType());
        Address address = Address.of(request.zipCode(), request.address(), request.addressDetail());
        long total = totalAmount(request.items(), kept, options);
        if (estimate == null) {
            estimate = estimateRepository.save(
                Estimate.create(estimateRequest, kitchen, address, request.deliveryDate(), request.staffComment(), total, staff, now));
            estimateRequest.quote();
        } else {
            estimate.revise(kitchen, address, request.deliveryDate(), request.staffComment(), total, staff, now);
        }
        saveItems(estimate, before, kept, options, request.items());

        return adminResponse(estimateRequest);
    }

    // 맡은 견적만 바꾼다. 견적 요청은 아직 아무도 맡지 않았고, 주문 완료·취소는 끝난 견적이다
    public EstimateDto.AdminResponse changeStaff(Long id, EstimateDto.StaffChangeRequest request) {
        EstimateRequest estimateRequest = requestRepository.findWithLockById(id)
            .orElseThrow(() -> new AppException(ErrorCode.ESTIMATE_NOT_FOUND));
        if (estimateRequest.getStatus() != EstimateStatus.ASSIGNED && estimateRequest.getStatus() != EstimateStatus.QUOTED) {
            throw new AppException(ErrorCode.ESTIMATE_NOT_EDITABLE);
        }
        Account staff = accountRepository.findById(request.staffId())
            .filter(account -> account.getRole() != Role.CUSTOMER && !account.isSuspended())
            .orElseThrow(() -> new AppException(ErrorCode.STAFF_NOT_FOUND));

        estimateRequest.changeStaff(staff);
        requestRepository.flush();

        return adminResponse(estimateRequest);
    }

    // 내가 맡았거나 관리자면 견적서를 고치러 갈 수 있다
    @Transactional(readOnly = true)
    public EstimateDto.ReservationsResponse findReservations(Long staffId, Long optionId) {
        boolean admin = accountRepository.getReferenceById(staffId).getRole() == Role.ADMIN;
        List<EstimateDto.ReservationResponse> estimates = requestRepository.findReservations(optionId).stream()
            .map(row -> {
                boolean mine = row.staffId().equals(staffId);
                return EstimateDto.ReservationResponse.of(row, admin || mine, mine);
            })
            .toList();

        return new EstimateDto.ReservationsResponse(estimates, orderItemRepository.sumPendingCartQty(optionId));
    }

    /**
     * 회원 탈퇴 트랜잭션에서 계정을 지우기 전에 부른다.
     * 잡아 둔 수량을 되돌리고, 삭제한 견적의 첨부 파일은 탈퇴가 저장된 뒤 지운다.
     * 주문이 가리키는 견적은 취소로 바꾸고 고객 연결만 끊어 남긴다. 주문 완료 상태는 유지한다.
     */
    public void deleteForWithdrawal(Long customerId) {
        List<EstimateRequest> requests = requestRepository.findWithLockByCustomerIdAndStatusNotOrderById(customerId, EstimateStatus.ORDERED);
        List<EstimateRequest> removed = new ArrayList<>();
        List<Estimate> estimates = new ArrayList<>();
        Map<Long, Integer> reserved = new HashMap<>();
        for (EstimateRequest request : requests) {
            Estimate estimate = estimateRepository.findByEstimateRequestId(request.getId()).orElse(null);
            // 주문하거나 취소하면 예약이 풀리므로 견적 완료 상태에만 잡아 둔 수량이 있다.
            if (request.getStatus() == EstimateStatus.QUOTED && estimate != null) {
                reservedByOption(estimate.getItems()).forEach((optionId, qty) -> reserved.merge(optionId, qty, Integer::sum));
            }
            if (orderRepository.existsByEstimateRequestId(request.getId())) {
                if (request.getStatus() != EstimateStatus.CANCELED) {
                    request.cancel(LocalDateTime.now());
                }
                request.detachCustomer();
            } else {
                removed.add(request);
                if (estimate != null) {
                    estimates.add(estimate);
                }
            }
        }
        changeReserved(reserved, Map.of());
        delete(removed, estimates);
        requestRepository.findByCustomerIdAndStatus(customerId, EstimateStatus.ORDERED).forEach(EstimateRequest::detachCustomer);
    }

    // 지운 주문의 견적 중 고객 연결이 끊기고 다른 주문도 가리키지 않는 견적만 지운다
    public void deleteDetachedUnreferenced(Collection<Long> requestIds) {
        List<EstimateRequest> requests = requestRepository.findAllById(requestIds).stream()
            .filter(request -> request.getCustomer() == null && !orderRepository.existsByEstimateRequestId(request.getId()))
            .toList();
        List<Estimate> estimates = requests.stream()
            .map(request -> estimateRepository.findByEstimateRequestId(request.getId()).orElse(null))
            .filter(Objects::nonNull)
            .toList();
        delete(requests, estimates);
    }

    private void delete(List<EstimateRequest> requests, List<Estimate> estimates) {
        List<String> fileKeys = new ArrayList<>();
        for (Estimate estimate : estimates) {
            itemRepository.deleteAll(estimate.getItems());
            estimateRepository.delete(estimate);
        }
        for (EstimateRequest request : requests) {
            request.getFiles().forEach(file -> fileKeys.add(file.getFileKey()));
            fileRepository.deleteAll(request.getFiles());
            requestRepository.delete(request);
        }
        requestRepository.flush();
        deleteAfterCommit(fileKeys);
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
        Estimate estimate = estimateRepository.findByEstimateRequestId(id).orElse(null);
        Long orderId = orderRepository.findFirstByEstimateRequestIdAndStatusIn(id, OrderStatus.PLACED)
            .map(SalesOrder::getId)
            .orElse(null);

        return EstimateDto.Response.of(request, estimate, orderId);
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

    private EstimateDto.AdminResponse adminResponse(EstimateRequest request) {
        String name = request.getCustomer() == null
            ? orderRepository.findFirstByEstimateRequestIdOrderByIdDesc(request.getId()).map(SalesOrder::getOrdererName).orElse(null)
            : request.getCustomer().getName();
        String phone = request.getCustomer() == null || request.getStatus() == EstimateStatus.REQUESTED ? null : identityRepository.findById(request.getCustomer().getId())
            .map(AccountIdentity::getPhone)
            .orElse(null);
        Estimate estimate = estimateRepository.findByEstimateRequestId(request.getId()).orElse(null);

        return EstimateDto.AdminResponse.of(request, name, phone, estimate);
    }

    // 주문 완료·이미 취소면 막는다. 견적서에 잡아 둔 재고품·중고품 수량을 되돌린다
    /**
     * 직원이 견적 주문을 취소하면 그 견적도 취소한다. 입금 전(견적 완료)이면 견적이 잡아 둔 수량을 되돌리고,
     * 결제 뒤(주문 완료)면 잡아 둔 수량은 결제 때 이미 판매로 넘겼다. 견적 행은 부르는 쪽이 먼저 잠근다
     */
    public void cancelForCanceledOrder(EstimateRequest estimateRequest) {
        if (estimateRequest.getStatus() == EstimateStatus.QUOTED) {
            estimateRepository.findByEstimateRequestId(estimateRequest.getId())
                .ifPresent(estimate -> changeReserved(reservedByOption(estimate.getItems()), Map.of()));
        }
        estimateRequest.cancel(LocalDateTime.now());
    }

    private Estimate cancel(EstimateRequest estimateRequest) {
        if (estimateRequest.getStatus() == EstimateStatus.ORDERED || estimateRequest.getStatus() == EstimateStatus.CANCELED) {
            throw new AppException(ErrorCode.ESTIMATE_NOT_EDITABLE);
        }
        Estimate estimate = estimateRepository.findByEstimateRequestId(estimateRequest.getId()).orElse(null);
        if (estimate != null) {
            changeReserved(reservedByOption(estimate.getItems()), Map.of());
        }
        estimateRequest.cancel(LocalDateTime.now());
        requestRepository.flush();
        return estimate;
    }

    // 같은 품목 번호를 두 번 보내면 두 번째는 이 견적서의 품목이 아닌 것으로 본다
    private static Map<Long, EstimateItem> keptItems(List<EstimateItem> before, List<EstimateDto.ItemRequest> items) {
        Map<Long, EstimateItem> byId = before.stream().collect(Collectors.toMap(EstimateItem::getId, Function.identity()));
        Map<Long, EstimateItem> kept = new HashMap<>();
        List<ErrorResponse.FieldError> errors = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            Long itemId = items.get(i).id();
            if (itemId == null) {
                continue;
            }
            EstimateItem item = byId.remove(itemId);
            if (item == null) {
                errors.add(new ErrorResponse.FieldError("items[%d].id".formatted(i), ErrorCode.ESTIMATE_ITEM_NOT_IN_ESTIMATE.getMessage()));
                continue;
            }
            kept.put(itemId, item);
        }
        if (!errors.isEmpty()) {
            throw new AppException(ErrorCode.ESTIMATE_ITEM_NOT_IN_ESTIMATE, errors);
        }
        return kept;
    }

    // 예전 품목과 새로 넣는 품목의 옵션을 모두 id 순으로 잠근다. 신제품 옵션도 잠기지만 견적 몇 줄이라 문제없다
    private Map<Long, ProductOption> lockOptions(List<EstimateItem> before, List<EstimateDto.ItemRequest> items) {
        Set<Long> ids = new TreeSet<>();
        before.stream()
            .filter(item -> item.getProductOption() != null)
            .forEach(item -> ids.add(item.getProductOption().getId()));
        items.stream()
            .filter(item -> item.id() == null && item.productOptionId() != null)
            .forEach(item -> ids.add(item.productOptionId()));
        Map<Long, ProductOption> options = ids.isEmpty() ? Map.of() : optionRepository.findWithLockByIdInOrderById(ids).stream()
            .collect(Collectors.toMap(ProductOption::getId, Function.identity()));

        List<ErrorResponse.FieldError> errors = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            EstimateDto.ItemRequest item = items.get(i);
            if (item.id() == null && item.productOptionId() != null && !options.containsKey(item.productOptionId())) {
                errors.add(new ErrorResponse.FieldError("items[%d].productOptionId".formatted(i), ErrorCode.OPTION_NOT_FOUND.getMessage()));
            }
        }
        if (!errors.isEmpty()) {
            throw new AppException(ErrorCode.OPTION_NOT_FOUND, errors);
        }
        return options;
    }

    // 잡아 두는 것은 재고품·중고품뿐이다. 구분은 품목을 넣을 때의 판매 구분이다
    private static Map<Long, Integer> reservedByOption(List<EstimateItem> items) {
        Map<Long, Integer> reserved = new HashMap<>();
        items.stream()
            .filter(item -> isReserved(item.getItemType()))
            .forEach(item -> reserved.merge(item.getProductOption().getId(), item.getQuantity(), Integer::sum));
        return reserved;
    }

    private static Map<Long, Integer> newReservedByOption(
            List<EstimateDto.ItemRequest> items,
            Map<Long, EstimateItem> kept,
            Map<Long, ProductOption> options) {
        Map<Long, Integer> reserved = new HashMap<>();
        for (EstimateDto.ItemRequest item : items) {
            Long optionId = optionIdOf(item, kept);
            if (optionId != null && isReserved(itemTypeOf(item, kept, options))) {
                reserved.merge(optionId, item.quantity(), Integer::sum);
            }
        }
        return reserved;
    }

    // 남은 수량은 이 견적이 가질 수 있는 수량(보이는 수량 + 이 견적이 이미 잡아 둔 수량)이다
    private static void checkStock(
            List<EstimateDto.ItemRequest> items,
            Map<Long, EstimateItem> kept,
            Map<Long, ProductOption> options,
            Map<Long, Integer> oldReserved,
            Map<Long, Integer> newReserved) {
        List<ErrorResponse.FieldError> errors = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            Long optionId = optionIdOf(items.get(i), kept);
            if (optionId == null || !newReserved.containsKey(optionId)) {
                continue;
            }
            Integer visible = options.get(optionId).visibleQty();
            int available = (visible == null ? 0 : visible) + oldReserved.getOrDefault(optionId, 0);
            if (newReserved.get(optionId) > available) {
                errors.add(new ErrorResponse.FieldError("items[%d].quantity".formatted(i), "남은 수량 %d".formatted(available)));
            }
        }
        if (!errors.isEmpty()) {
            throw new AppException(ErrorCode.ESTIMATE_STOCK_SHORT, errors);
        }
    }

    // 견적 완료에서는 이미 잠근 옵션을 다시 읽는다. 취소는 여기서 처음 잠근다
    private void changeReserved(Map<Long, Integer> oldReserved, Map<Long, Integer> newReserved) {
        Set<Long> ids = new TreeSet<>(oldReserved.keySet());
        ids.addAll(newReserved.keySet());
        if (ids.isEmpty()) {
            return;
        }
        for (ProductOption option : optionRepository.findWithLockByIdInOrderById(ids)) {
            int delta = newReserved.getOrDefault(option.getId(), 0) - oldReserved.getOrDefault(option.getId(), 0);
            if (delta != 0) {
                option.changeReservedQty(delta);
            }
        }
    }

    private static long totalAmount(List<EstimateDto.ItemRequest> items, Map<Long, EstimateItem> kept, Map<Long, ProductOption> options) {
        long total = 0;
        for (EstimateDto.ItemRequest item : items) {
            total += (long) item.quantity() * unitPriceOf(item, kept, options);
        }
        return total;
    }

    // (견적서, 줄 번호)가 겹치면 안 돼서 먼저 음수로 비켜 두고, 품명·규격순으로 1부터 다시 매긴다
    private void saveItems(
            Estimate estimate,
            List<EstimateItem> before,
            Map<Long, EstimateItem> kept,
            Map<Long, ProductOption> options,
            List<EstimateDto.ItemRequest> items) {
        before.stream()
            .filter(item -> !kept.containsKey(item.getId()))
            .forEach(item -> {
                estimate.removeItem(item);
                itemRepository.delete(item);
            });
        for (int i = 0; i < items.size(); i++) {
            EstimateDto.ItemRequest item = items.get(i);
            int tempLineNo = -(i + 1);
            EstimateItem keptItem = item.id() == null ? null : kept.get(item.id());
            if (keptItem != null) {
                keptItem.changeLineNo(tempLineNo);
                keptItem.changeQuantity(item.quantity());
                if (keptItem.getItemType() == ItemType.CUSTOM && item.isCustom()) {
                    keptItem.changeCustom(item.itemName(), item.spec(), item.unitPrice());
                }
            } else if (item.productOptionId() != null) {
                itemRepository.save(EstimateItem.catalog(estimate, tempLineNo, options.get(item.productOptionId()), item.quantity()));
            } else {
                itemRepository.save(EstimateItem.custom(estimate, tempLineNo, item.itemName(), item.spec(), item.quantity(), item.unitPrice()));
            }
        }
        itemRepository.flush();

        ItemTextComparator textOrder = new ItemTextComparator();
        List<EstimateItem> sorted = estimate.getItems().stream()
            .sorted(Comparator.comparing(EstimateItem::getItemName, textOrder)
                .thenComparing(EstimateItem::getSpec, textOrder))
            .toList();
        for (int i = 0; i < sorted.size(); i++) {
            sorted.get(i).changeLineNo(i + 1);
        }
        itemRepository.flush();
    }

    private static Long optionIdOf(EstimateDto.ItemRequest item, Map<Long, EstimateItem> kept) {
        if (item.id() == null) {
            return item.productOptionId();
        }
        ProductOption option = kept.get(item.id()).getProductOption();
        return option == null ? null : option.getId();
    }

    private static ItemType itemTypeOf(EstimateDto.ItemRequest item, Map<Long, EstimateItem> kept, Map<Long, ProductOption> options) {
        if (item.id() != null) {
            return kept.get(item.id()).getItemType();
        }
        if (item.productOptionId() != null) {
            return ItemType.from(options.get(item.productOptionId()).getProduct().getSalesType());
        }
        return ItemType.CUSTOM;
    }

    // 카탈로그 품목은 넣을 때 고정한 단가(새로 넣으면 지금 판매가), 주문제작품은 담당자가 적은 단가다
    private static int unitPriceOf(EstimateDto.ItemRequest item, Map<Long, EstimateItem> kept, Map<Long, ProductOption> options) {
        if (item.id() != null) {
            EstimateItem keptItem = kept.get(item.id());
            return keptItem.getItemType() == ItemType.CUSTOM && item.isCustom() ? item.unitPrice() : keptItem.getUnitPrice();
        }
        if (item.productOptionId() != null) {
            return options.get(item.productOptionId()).getPrice().getSalePrice();
        }
        return item.unitPrice();
    }

    private static boolean isReserved(ItemType itemType) {
        return itemType == ItemType.STOCK || itemType == ItemType.USED;
    }

    // 견적 요청은 모든 직원이 본다. 그 밖에는 맡은 담당자와 관리자만 본다
    private void checkVisible(Long staffId, EstimateRequest request) {
        if (request.getStatus() == EstimateStatus.REQUESTED || accountRepository.getReferenceById(staffId).getRole() == Role.ADMIN) {
            return;
        }
        if (request.getStaff() == null || !request.getStaff().getId().equals(staffId)) {
            throw new AppException(ErrorCode.ESTIMATE_NOT_ASSIGNED_TO_ME);
        }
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
                keys.forEach(EstimateService.this::deleteQuietly);
            }
        });
    }

    // 저장은 이미 끝나 되돌릴 수 없으니 응답은 그대로 준다. 못 지운 키는 따로 모아 나중에 지운다
    private void deleteQuietly(String key) {
        try {
            fileStorage.delete(key);
        } catch (RuntimeException e) {
            fileDeleteFailureLogger.record(key, e);
        }
    }

    private static byte[] read(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
