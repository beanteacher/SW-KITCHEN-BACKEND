package com.swkitchen.estimate.dto;

import static com.swkitchen.common.validation.StorageKey.Kind.ESTIMATE_FILE;

import com.swkitchen.common.validation.StorageKey;
import com.swkitchen.estimate.domain.Address;
import com.swkitchen.estimate.domain.BusinessType;
import com.swkitchen.estimate.domain.Estimate;
import com.swkitchen.estimate.domain.EstimateItem;
import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.domain.EstimateRequestFile;
import com.swkitchen.estimate.domain.EstimateStatus;
import com.swkitchen.estimate.domain.GasType;
import com.swkitchen.estimate.domain.ItemType;
import com.swkitchen.estimate.domain.KitchenSpec;
import com.swkitchen.estimate.domain.PowerType;
import com.swkitchen.estimate.domain.RequestSheet;
import com.swkitchen.estimate.domain.StoreState;
import com.swkitchen.product.domain.ProductOption;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

public class EstimateDto {


    // ── API 요청·응답 (Request / Response) ──

    // 이름·휴대폰 번호는 받지 않고 회원 정보를 쓴다. 첨부는 먼저 올려 받은 키를 보낸다
    // 시·군·구는 세종특별자치시처럼 없는 곳이 있어 비워도 받는다
    @ValidEstimateRequest
    public record CreateRequest(
            @NotNull(message = "업종을 골라 주세요.") BusinessType businessType,
            @NotNull(message = "가게 상태를 골라 주세요.") StoreState storeState,
            @Size(max = 30, message = "가게 이름은 30자 이하입니다.") String storeName,
            LocalDate openDate,
            @Size(max = 100, message = "주요 메뉴는 100자 이하입니다.") String mainMenu,
            @NotNull(message = "주소를 검색해 주세요.") @Pattern(regexp = "^\\d{5}$", message = "우편번호 형식이 맞지 않습니다.") String zipCode,
            @NotBlank(message = "주소를 검색해 주세요.") @Size(max = 200, message = "주소는 200자 이하입니다.") String address,
            @NotBlank(message = "상세 주소를 입력해 주세요.") @Size(max = 50, message = "상세 주소는 50자 이하입니다.") String addressDetail,
            @NotBlank(message = "주소를 검색해 주세요.") @Size(max = 20, message = "시·도는 20자 이하입니다.") String regionSido,
            @Size(max = 20, message = "시·군·구는 20자 이하입니다.") String regionSigungu,
            @NotNull(message = "층을 골라 주세요.") @Pattern(regexp = "^(B[1-9]|[1-9][0-9]?)$", message = "층은 지하 1~9층, 지상 1~99층입니다.") String floor,
            @NotNull(message = "엘리베이터 이용 여부를 골라 주세요.") Boolean hasElevator,
            Boolean needsDemolition,
            @NotNull(message = "매장 평수를 입력해 주세요.") @DecimalMin(value = "0.1", message = "평수는 0.1~9,999.9평입니다.")
            @DecimalMax(value = "9999.9", message = "평수는 0.1~9,999.9평입니다.")
            @Digits(integer = 4, fraction = 1, message = "평수는 소수 첫째 자리까지입니다.") BigDecimal storeArea,
            @NotNull(message = "주방 평수를 입력해 주세요.") @DecimalMin(value = "0.1", message = "평수는 0.1~9,999.9평입니다.")
            @DecimalMax(value = "9999.9", message = "평수는 0.1~9,999.9평입니다.")
            @Digits(integer = 4, fraction = 1, message = "평수는 소수 첫째 자리까지입니다.") BigDecimal kitchenArea,
            @NotNull(message = "가스 종류를 골라 주세요.") GasType gasType,
            PowerType powerType,
            @NotBlank(message = "요구사항을 입력해 주세요.") @Size(max = 2000, message = "요구사항은 2,000자 이하입니다.") String requirement,
            @Size(max = 50, message = "연락 가능한 시간은 50자 이하입니다.") String contactTime,
            @NotNull(message = "주문제작품 안내에 동의해 주세요.") @AssertTrue(message = "주문제작품 안내에 동의해 주세요.") Boolean customAgreement,
            @Size(max = 10, message = "첨부는 10개까지입니다.")
            List<@NotNull(message = StorageKey.ATTACHMENT_MESSAGE) @Valid FileRequest> files) {

        public RequestSheet toSheet(LocalDateTime agreedAt) {
            return RequestSheet.of(
                businessType,
                storeState,
                storeName,
                openDate,
                mainMenu,
                Address.of(zipCode, address, addressDetail),
                regionSido,
                regionSigungu == null || regionSigungu.isBlank() ? null : regionSigungu,
                floor,
                hasElevator,
                needsDemolition,
                KitchenSpec.of(storeArea, kitchenArea, gasType, powerType),
                requirement,
                agreedAt,
                contactTime);
        }

        public List<FileRequest> filesOrEmpty() {
            return files == null ? List.of() : files;
        }
    }

    // 요청서 수정. 주문제작품 안내 동의는 처음 요청할 때 받아 두어 다시 받지 않는다. 첨부는 남길 것과 새로 올린 것을 함께 보낸다
    // version 은 수정 화면을 열 때 상세에서 받은 값이다
    @ValidEstimateRequest
    public record UpdateRequest(
            @NotNull(message = "요청서를 다시 불러와 주세요.") Integer version,
            @NotNull(message = "업종을 골라 주세요.") BusinessType businessType,
            @NotNull(message = "가게 상태를 골라 주세요.") StoreState storeState,
            @Size(max = 30, message = "가게 이름은 30자 이하입니다.") String storeName,
            LocalDate openDate,
            @Size(max = 100, message = "주요 메뉴는 100자 이하입니다.") String mainMenu,
            @NotNull(message = "주소를 검색해 주세요.") @Pattern(regexp = "^\\d{5}$", message = "우편번호 형식이 맞지 않습니다.") String zipCode,
            @NotBlank(message = "주소를 검색해 주세요.") @Size(max = 200, message = "주소는 200자 이하입니다.") String address,
            @NotBlank(message = "상세 주소를 입력해 주세요.") @Size(max = 50, message = "상세 주소는 50자 이하입니다.") String addressDetail,
            @NotBlank(message = "주소를 검색해 주세요.") @Size(max = 20, message = "시·도는 20자 이하입니다.") String regionSido,
            @Size(max = 20, message = "시·군·구는 20자 이하입니다.") String regionSigungu,
            @NotNull(message = "층을 골라 주세요.") @Pattern(regexp = "^(B[1-9]|[1-9][0-9]?)$", message = "층은 지하 1~9층, 지상 1~99층입니다.") String floor,
            @NotNull(message = "엘리베이터 이용 여부를 골라 주세요.") Boolean hasElevator,
            Boolean needsDemolition,
            @NotNull(message = "매장 평수를 입력해 주세요.") @DecimalMin(value = "0.1", message = "평수는 0.1~9,999.9평입니다.")
            @DecimalMax(value = "9999.9", message = "평수는 0.1~9,999.9평입니다.")
            @Digits(integer = 4, fraction = 1, message = "평수는 소수 첫째 자리까지입니다.") BigDecimal storeArea,
            @NotNull(message = "주방 평수를 입력해 주세요.") @DecimalMin(value = "0.1", message = "평수는 0.1~9,999.9평입니다.")
            @DecimalMax(value = "9999.9", message = "평수는 0.1~9,999.9평입니다.")
            @Digits(integer = 4, fraction = 1, message = "평수는 소수 첫째 자리까지입니다.") BigDecimal kitchenArea,
            @NotNull(message = "가스 종류를 골라 주세요.") GasType gasType,
            PowerType powerType,
            @NotBlank(message = "요구사항을 입력해 주세요.") @Size(max = 2000, message = "요구사항은 2,000자 이하입니다.") String requirement,
            @Size(max = 50, message = "연락 가능한 시간은 50자 이하입니다.") String contactTime,
            @Size(max = 10, message = "첨부는 10개까지입니다.")
            List<@NotNull(message = StorageKey.ATTACHMENT_MESSAGE) @Valid FileRequest> files) {

        public RequestSheet toSheet(LocalDateTime agreedAt) {
            return RequestSheet.of(
                businessType,
                storeState,
                storeName,
                openDate,
                mainMenu,
                Address.of(zipCode, address, addressDetail),
                regionSido,
                regionSigungu == null || regionSigungu.isBlank() ? null : regionSigungu,
                floor,
                hasElevator,
                needsDemolition,
                KitchenSpec.of(storeArea, kitchenArea, gasType, powerType),
                requirement,
                agreedAt,
                contactTime);
        }

        public List<FileRequest> filesOrEmpty() {
            return files == null ? List.of() : files;
        }
    }

    // [견적 완료]. basedOn 은 작성 화면을 열 때 받은 견적서의 수정일(없으면 견적일, 견적서가 없으면 비움)이다
    // 품목 줄 번호는 서버가 품명·규격순으로 매겨 배열 순서는 쓰지 않는다
    public record CompleteRequest(
            LocalDateTime basedOn,
            @NotNull(message = "매장 평수를 입력해 주세요.") @DecimalMin(value = "0.1", message = "평수는 0.1~9,999.9평입니다.")
            @DecimalMax(value = "9999.9", message = "평수는 0.1~9,999.9평입니다.")
            @Digits(integer = 4, fraction = 1, message = "평수는 소수 첫째 자리까지입니다.") BigDecimal storeArea,
            @NotNull(message = "주방 평수를 입력해 주세요.") @DecimalMin(value = "0.1", message = "평수는 0.1~9,999.9평입니다.")
            @DecimalMax(value = "9999.9", message = "평수는 0.1~9,999.9평입니다.")
            @Digits(integer = 4, fraction = 1, message = "평수는 소수 첫째 자리까지입니다.") BigDecimal kitchenArea,
            @NotNull(message = "가스 종류를 골라 주세요.") GasType gasType,
            PowerType powerType,
            @NotNull(message = "주소를 검색해 주세요.") @Pattern(regexp = "^\\d{5}$", message = "우편번호 형식이 맞지 않습니다.") String zipCode,
            @NotBlank(message = "주소를 검색해 주세요.") @Size(max = 200, message = "주소는 200자 이하입니다.") String address,
            @NotBlank(message = "상세 주소를 입력해 주세요.") @Size(max = 50, message = "상세 주소는 50자 이하입니다.") String addressDetail,
            LocalDate deliveryDate,
            @Size(max = 2000, message = "담당자 의견은 2,000자 이하입니다.") String staffComment,
            @NotNull(message = "품목을 넣어 주세요.") @Size(min = 1, max = 100, message = "품목은 1~100줄입니다.")
            List<@NotNull(message = "품목을 넣어 주세요.") @Valid ItemRequest> items) {
    }

    // 이미 있던 품목은 id, 새 카탈로그 품목은 productOptionId, 새 주문제작품은 itemType CUSTOM 으로 보낸다
    // 카탈로그 품목의 품명·규격·단가는 서버가 채워 보내도 쓰지 않는다
    public record ItemRequest(
            Long id,
            Long productOptionId,
            ItemType itemType,
            @Size(max = 100, message = "품명은 100자 이하입니다.") String itemName,
            @Size(max = 50, message = "규격은 50자 이하입니다.") String spec,
            @NotNull(message = "수량을 입력해 주세요.") @Min(value = 1, message = "수량은 1~999입니다.")
            @Max(value = 999, message = "수량은 1~999입니다.") Integer quantity,
            @Min(value = 0, message = "단가는 0~999,999,999원입니다.")
            @Max(value = 999_999_999, message = "단가는 0~999,999,999원입니다.") Integer unitPrice) {

        @AssertTrue(message = "품목을 골라 주세요.")
        public boolean isKindChosen() {
            return id != null || productOptionId != null || isCustom();
        }

        @AssertTrue(message = "주문제작품은 품명·규격·단가를 입력해 주세요.")
        public boolean isCustomFilled() {
            return !isCustom() || (itemName != null && !itemName.isBlank() && spec != null && !spec.isBlank() && unitPrice != null);
        }

        public boolean isCustom() {
            return itemType == ItemType.CUSTOM;
        }
    }

    public record FileRequest(
            @NotNull(message = StorageKey.ATTACHMENT_MESSAGE) @StorageKey(ESTIMATE_FILE) String key,
            @NotBlank(message = "파일 이름이 비었습니다.") @Size(max = 100, message = "파일 이름은 100자 이하입니다.") String originalName) {
    }

    public record FileUploadResponse(String key, String originalName, long sizeBytes) {
    }

    // 고객의 견적 문의 목록 한 줄. 견적 수정일은 견적서를 다시 완료했을 때만 있다
    public record SummaryResponse(
            Long id,
            String storeName,
            String customerName,
            BusinessType businessType,
            String regionSido,
            String regionSigungu,
            EstimateStatus status,
            LocalDateTime createdAt,
            LocalDateTime revisedAt) {

        public static SummaryResponse from(RequestWithRevisedAt row) {
            EstimateRequest request = row.request();
            RequestSheet sheet = request.getSheet();
            return new SummaryResponse(
                request.getId(),
                sheet.getStoreName(),
                request.getCustomer().getName(),
                sheet.getBusinessType(),
                sheet.getRegionSido(),
                sheet.getRegionSigungu(),
                request.getStatus(),
                request.getCreatedAt(),
                row.revisedAt());
        }
    }

    // 백오피스 견적 요청·견적서 화면의 탭 목록. 탭(status)마다 기본 정렬이 다르다
    public record AdminSearchRequest(
            @NotNull(message = "탭을 골라 주세요.") EstimateStatus status,
            @Size(max = 20, message = "검색어는 20자 이하입니다.") String keyword,
            @Size(max = 20, message = "시·도는 20자 이하입니다.") String regionSido,
            @Size(max = 20, message = "시·군·구는 20자 이하입니다.") String regionSigungu,
            AdminOrderBy orderBy) {

        public AdminSearchRequest {
            keyword = keyword == null || keyword.isBlank() ? null : keyword.strip();
            regionSido = regionSido == null || regionSido.isBlank() ? null : regionSido;
            regionSigungu = regionSigungu == null || regionSigungu.isBlank() ? null : regionSigungu;
            // 탭이 없으면 정렬은 정하지 않는다 (@NotNull 이 400 으로 막는다)
            if (orderBy == null && status != null) {
                orderBy = switch (status) {
                    case REQUESTED -> AdminOrderBy.CREATED_ASC;
                    case ASSIGNED -> AdminOrderBy.CREATED_DESC;
                    // 견적서 화면(견적 완료·주문 완료·취소)은 최근에 견적한 것부터
                    case QUOTED, ORDERED, CANCELED -> AdminOrderBy.QUOTED_DESC;
                };
            }
        }

        // "중구"처럼 여러 시·도에 같은 이름이 있어 시·군·구만으로는 거르지 않는다
        @AssertTrue(message = "시·도를 먼저 골라 주세요.")
        public boolean isRegionSidoChosen() {
            return regionSigungu == null || regionSido != null;
        }
    }

    // 관리자의 전체 견적. 상태는 여러 개(없으면 모두), 요청 기간은 요청일 기준이고 끝날도 넣는다
    public record AllSearchRequest(
            List<EstimateStatus> status,
            Long staffId,
            LocalDate from,
            LocalDate to,
            @Size(max = 20, message = "검색어는 20자 이하입니다.") String keyword,
            @Size(max = 20, message = "시·도는 20자 이하입니다.") String regionSido,
            @Size(max = 20, message = "시·군·구는 20자 이하입니다.") String regionSigungu,
            AdminOrderBy orderBy) {

        public AllSearchRequest {
            keyword = keyword == null || keyword.isBlank() ? null : keyword.strip();
            regionSido = regionSido == null || regionSido.isBlank() ? null : regionSido;
            regionSigungu = regionSigungu == null || regionSigungu.isBlank() ? null : regionSigungu;
            orderBy = orderBy == null ? AdminOrderBy.CREATED_DESC : orderBy;
        }

        @AssertTrue(message = "시·도를 먼저 골라 주세요.")
        public boolean isRegionSidoChosen() {
            return regionSigungu == null || regionSido != null;
        }

        @AssertTrue(message = "요청 기간의 시작일이 끝날보다 늦습니다.")
        public boolean isPeriodValid() {
            return from == null || to == null || !from.isAfter(to);
        }
    }

    // QUOTED_* 는 견적일(처음 견적 완료한 시각) 순
    public enum AdminOrderBy {
        CREATED_ASC, CREATED_DESC, OPEN_DATE_ASC, QUOTED_DESC, QUOTED_ASC
    }

    // 목록 한 줄. 견적서가 없으면 견적일·수정일·합계가 비어 있다
    public record AdminSummaryResponse(
            Long id,
            EstimateStatus status,
            String customerName,
            String storeName,
            BusinessType businessType,
            String regionSido,
            String regionSigungu,
            StoreState storeState,
            BigDecimal storeArea,
            BigDecimal kitchenArea,
            LocalDate openDate,
            LocalDateTime createdAt,
            String staffName,
            LocalDateTime quotedAt,
            LocalDateTime revisedAt,
            Long totalAmount) {

        public static AdminSummaryResponse from(AdminRow row) {
            EstimateRequest request = row.request();
            RequestSheet sheet = request.getSheet();
            return new AdminSummaryResponse(
                request.getId(),
                request.getStatus(),
                row.customerName(),
                sheet.getStoreName(),
                sheet.getBusinessType(),
                sheet.getRegionSido(),
                sheet.getRegionSigungu(),
                sheet.getStoreState(),
                sheet.getKitchen().getStoreArea(),
                sheet.getKitchen().getKitchenArea(),
                sheet.getOpenDate(),
                request.getCreatedAt(),
                row.staffName(),
                row.quotedAt(),
                row.revisedAt(),
                row.totalAmount());
        }
    }

    public record StaffChangeRequest(@NotNull(message = "담당자를 골라 주세요.") Long staffId) {
    }

    /** 재고를 못 줄일 때 그 옵션을 잡아 둔 견적과, 결제 대기 중인 장바구니 주문이 잡아 둔 수량 합 */
    public record ReservationsResponse(List<ReservationResponse> estimates, int pendingOrderQty) {
    }

    // 재고를 못 줄일 때 그 옵션을 잡아 둔 견적. 남이 맡은 견적은 고객을 알 수 있는 값(가게 이름·지역·요청일)을 뺀다
    public record ReservationResponse(
            Long estimateRequestId,
            String staffName,
            int quantity,
            boolean editable,
            // 내가 맡은 견적 (화면의 "(나)")
            boolean mine,
            String storeName,
            String regionSido,
            String regionSigungu,
            LocalDateTime createdAt) {

        public static ReservationResponse of(ReservationRow row, boolean editable, boolean mine) {
            if (!editable) {
                return new ReservationResponse(row.estimateRequestId(), row.staffName(), row.quantity(), false, mine, null, null, null, null);
            }
            return new ReservationResponse(
                row.estimateRequestId(),
                row.staffName(),
                row.quantity(),
                true,
                mine,
                row.storeName(),
                row.regionSido(),
                row.regionSigungu(),
                row.createdAt());
        }
    }

    public record CountResponse(long count) {
    }

    // 견적 상세. 견적서는 견적 완료 기능을 만들 때 더한다
    // 진행 단계 막대가 단계마다 들어간 일시를 쓴다. 고객 이름은 가게 이름이 없을 때 견적서의 "○○ 귀하"에 쓴다. 견적서는 견적 완료 뒤에만 있고, 담당자가 다시 고치는 동안에는 저장된 예전 견적서를 준다
    public record Response(
            Long id,
            EstimateStatus status,
            int version,
            LocalDateTime createdAt,
            LocalDateTime assignedAt,
            LocalDateTime canceledAt,
            String customerName,
            String staffName,
            String staffPhone,
            SheetResponse request,
            EstimateResponse estimate,
            Long orderId) {

        /** orderId: 이 견적의 입금 대기·결제 완료 주문. 없으면 null 이고 견적 완료면 화면이 [결제하기]를 보인다 */
        public static Response of(EstimateRequest request, Estimate estimate, Long orderId) {
            EstimateResponse estimateResponse = estimate == null ? null : EstimateResponse.from(estimate, request);
            String staffName = request.getStaff() == null ? null : request.getStaff().getName();
            // 견적서 아래 "담당자 이름 · 연락처". 연락처가 없으면 이름만 보인다
            String staffPhone = request.getStaff() == null ? null : request.getStaff().getStaffPhone();
            return new Response(
                request.getId(),
                request.getStatus(),
                request.getVersion(),
                request.getCreatedAt(),
                request.getAssignedAt(),
                request.getCanceledAt(),
                request.getCustomer().getName(),
                staffName,
                staffPhone,
                SheetResponse.from(request),
                estimateResponse,
                orderId);
        }
    }

    // 고객용 견적서. 상품 코드·옵션 번호·잡아 둔 수량은 주지 않는다
    public record EstimateResponse(
            BigDecimal storeArea,
            BigDecimal kitchenArea,
            GasType gasType,
            PowerType powerType,
            String address,
            String addressDetail,
            LocalDate deliveryDate,
            String staffComment,
            String staffName,
            long totalAmount,
            LocalDateTime quotedAt,
            LocalDateTime revisedAt,
            boolean hasCustomItem,
            List<ItemResponse> items) {

        static EstimateResponse from(Estimate estimate, EstimateRequest request) {
            List<ItemResponse> items = estimate.getItems().stream()
                .sorted(Comparator.comparingInt(EstimateItem::getLineNo))
                .map(ItemResponse::from)
                .toList();
            boolean hasCustomItem = estimate.getItems().stream().anyMatch(item -> item.getItemType() == ItemType.CUSTOM);
            String staffName = request.getStaff() == null ? null : request.getStaff().getName();
            return new EstimateResponse(
                estimate.getKitchen().getStoreArea(),
                estimate.getKitchen().getKitchenArea(),
                estimate.getKitchen().getGasType(),
                estimate.getKitchen().getPowerType(),
                estimate.getAddress().getAddress(),
                estimate.getAddress().getAddressDetail(),
                estimate.getDeliveryDate(),
                estimate.getStaffComment(),
                staffName,
                estimate.getTotalAmount(),
                estimate.getQuotedAt(),
                estimate.getRevisedAt(),
                hasCustomItem,
                items);
        }
    }

    public record ItemResponse(int lineNo, ItemType itemType, String itemName, String spec, int quantity, int unitPrice, long amount) {

        static ItemResponse from(EstimateItem item) {
            return new ItemResponse(
                item.getLineNo(),
                item.getItemType(),
                item.getItemName(),
                item.getSpec(),
                item.getQuantity(),
                item.getUnitPrice(),
                item.amount());
        }
    }

    public record SheetResponse(
            BusinessType businessType,
            StoreState storeState,
            String storeName,
            LocalDate openDate,
            String mainMenu,
            String zipCode,
            String address,
            String addressDetail,
            String regionSido,
            String regionSigungu,
            String floor,
            boolean hasElevator,
            Boolean needsDemolition,
            BigDecimal storeArea,
            BigDecimal kitchenArea,
            GasType gasType,
            PowerType powerType,
            String requirement,
            String contactTime,
            LocalDateTime customAgreedAt,
            List<FileResponse> files) {

        static SheetResponse from(EstimateRequest request) {
            RequestSheet sheet = request.getSheet();
            // 요청서를 고친 직후에는 읽어 둔 목록이 저장 순서와 다를 수 있어 다시 정렬한다
            List<FileResponse> files = request.getFiles().stream()
                .sorted(Comparator.comparingInt(EstimateRequestFile::getSortOrder))
                .map(FileResponse::from)
                .toList();
            return new SheetResponse(
                sheet.getBusinessType(),
                sheet.getStoreState(),
                sheet.getStoreName(),
                sheet.getOpenDate(),
                sheet.getMainMenu(),
                sheet.getAddress().getZipCode(),
                sheet.getAddress().getAddress(),
                sheet.getAddress().getAddressDetail(),
                sheet.getRegionSido(),
                sheet.getRegionSigungu(),
                sheet.getFloor(),
                sheet.isHasElevator(),
                sheet.getNeedsDemolition(),
                sheet.getKitchen().getStoreArea(),
                sheet.getKitchen().getKitchenArea(),
                sheet.getKitchen().getGasType(),
                sheet.getKitchen().getPowerType(),
                sheet.getRequirement(),
                sheet.getContactTime(),
                sheet.getCustomAgreedAt(),
                files);
        }
    }

    // 견적서 작성 화면. 휴대폰 번호는 누가 맡은 뒤에만 준다. 견적서가 아직 없으면 estimate 가 비어 있다
    public record AdminResponse(
            Long id,
            EstimateStatus status,
            int version,
            LocalDateTime createdAt,
            String customerName,
            String customerPhone,
            Long staffId,
            String staffName,
            SheetResponse request,
            AdminEstimateResponse estimate) {

        public static AdminResponse of(EstimateRequest request, String customerName, String customerPhone, Estimate estimate) {
            Long staffId = request.getStaff() == null ? null : request.getStaff().getId();
            String staffName = request.getStaff() == null ? null : request.getStaff().getName();
            AdminEstimateResponse estimateResponse = estimate == null ? null : AdminEstimateResponse.from(estimate);
            return new AdminResponse(
                request.getId(),
                request.getStatus(),
                request.getVersion(),
                request.getCreatedAt(),
                customerName,
                customerPhone,
                staffId,
                staffName,
                SheetResponse.from(request),
                estimateResponse);
        }
    }

    // 현장 확인 정보와 품목. 다시 완료할 때 화면이 연 시점(basedOn)으로 수정일이 없으면 견적일을 보낸다
    public record AdminEstimateResponse(
            BigDecimal storeArea,
            BigDecimal kitchenArea,
            GasType gasType,
            PowerType powerType,
            String zipCode,
            String address,
            String addressDetail,
            LocalDate deliveryDate,
            String staffComment,
            long totalAmount,
            LocalDateTime quotedAt,
            LocalDateTime revisedAt,
            List<AdminItemResponse> items) {

        static AdminEstimateResponse from(Estimate estimate) {
            List<AdminItemResponse> items = estimate.getItems().stream()
                .sorted(Comparator.comparingInt(EstimateItem::getLineNo))
                .map(AdminItemResponse::from)
                .toList();
            return new AdminEstimateResponse(
                estimate.getKitchen().getStoreArea(),
                estimate.getKitchen().getKitchenArea(),
                estimate.getKitchen().getGasType(),
                estimate.getKitchen().getPowerType(),
                estimate.getAddress().getZipCode(),
                estimate.getAddress().getAddress(),
                estimate.getAddress().getAddressDetail(),
                estimate.getDeliveryDate(),
                estimate.getStaffComment(),
                estimate.getTotalAmount(),
                estimate.getQuotedAt(),
                estimate.getRevisedAt(),
                items);
        }
    }

    // unitPrice 는 넣을 때 고정한 단가, salePrice·visibleQty 는 지금 카탈로그 값이다 (주문제작품은 비어 있다)
    public record AdminItemResponse(
            Long id,
            int lineNo,
            ItemType itemType,
            Long productOptionId,
            String productCode,
            String itemName,
            String spec,
            int quantity,
            int unitPrice,
            long amount,
            Integer salePrice,
            Integer visibleQty) {

        static AdminItemResponse from(EstimateItem item) {
            ProductOption option = item.getProductOption();
            Long optionId = option == null ? null : option.getId();
            Integer salePrice = option == null ? null : option.getPrice().getSalePrice();
            Integer visibleQty = option == null ? null : option.visibleQty();
            return new AdminItemResponse(
                item.getId(),
                item.getLineNo(),
                item.getItemType(),
                optionId,
                item.getProductCode(),
                item.getItemName(),
                item.getSpec(),
                item.getQuantity(),
                item.getUnitPrice(),
                item.amount(),
                salePrice,
                visibleQty);
        }
    }

    // key 는 요청서 수정 때 남길 첨부를 돌려보내는 데 쓴다. 공개 주소가 아니라 이것만으로는 열 수 없다
    public record FileResponse(Long id, String key, String originalName, int sizeBytes) {

        static FileResponse from(EstimateRequestFile file) {
            return new FileResponse(file.getId(), file.getFileKey(), file.getOriginalName(), file.getSizeBytes());
        }
    }

    // ── 저장소 → 서비스 (조회 결과) ──

    public record RequestWithRevisedAt(EstimateRequest request, LocalDateTime revisedAt) {
    }

    public record ReservationRow(
            Long estimateRequestId,
            Long staffId,
            String staffName,
            int quantity,
            String storeName,
            String regionSido,
            String regionSigungu,
            LocalDateTime createdAt) {
    }

    public record AdminRow(
            EstimateRequest request,
            String customerName,
            String staffName,
            LocalDateTime quotedAt,
            LocalDateTime revisedAt,
            Long totalAmount) {
    }
}
