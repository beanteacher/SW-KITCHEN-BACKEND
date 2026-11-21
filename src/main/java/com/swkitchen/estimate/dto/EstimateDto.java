package com.swkitchen.estimate.dto;

import com.swkitchen.estimate.domain.Address;
import com.swkitchen.estimate.domain.BusinessType;
import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.domain.EstimateRequestFile;
import com.swkitchen.estimate.domain.EstimateStatus;
import com.swkitchen.estimate.domain.GasType;
import com.swkitchen.estimate.domain.KitchenSpec;
import com.swkitchen.estimate.domain.PowerType;
import com.swkitchen.estimate.domain.RequestSheet;
import com.swkitchen.estimate.domain.StoreState;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public class EstimateDto {

    private static final String FILE_KEY = "^estimates/[0-9a-f-]{36}\\.(jpg|png|webp|pdf)$";
    private static final String FILE_KEY_MESSAGE = "첨부 파일 키 형식이 맞지 않습니다.";

    // ── API 요청·응답 (Request / Response) ──

    // 이름·휴대폰 번호는 받지 않고 회원 정보를 쓴다. 첨부는 먼저 올려 받은 키를 보낸다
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
            @NotBlank(message = "주소를 검색해 주세요.") @Size(max = 20, message = "시·군·구는 20자 이하입니다.") String regionSigungu,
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
            List<@NotNull(message = FILE_KEY_MESSAGE) @Valid FileRequest> files) {

        public RequestSheet toSheet(LocalDateTime agreedAt) {
            return RequestSheet.of(
                businessType,
                storeState,
                storeName,
                openDate,
                mainMenu,
                Address.of(zipCode, address, addressDetail),
                regionSido,
                regionSigungu,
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

    public record FileRequest(
            @NotNull(message = FILE_KEY_MESSAGE) @Pattern(regexp = FILE_KEY, message = FILE_KEY_MESSAGE) String key,
            @NotBlank(message = "파일 이름이 비었습니다.") @Size(max = 100, message = "파일 이름은 100자 이하입니다.") String originalName) {
    }

    public record FileUploadResponse(String key, String originalName, long sizeBytes) {
    }

    // 견적 상세. 견적서는 견적 완료 기능을 만들 때 더한다
    public record Response(Long id, EstimateStatus status, LocalDateTime createdAt, SheetResponse request) {

        public static Response from(EstimateRequest request) {
            return new Response(request.getId(), request.getStatus(), request.getCreatedAt(), SheetResponse.from(request));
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
            List<FileResponse> files = request.getFiles().stream()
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

    public record FileResponse(Long id, String originalName, int sizeBytes) {

        static FileResponse from(EstimateRequestFile file) {
            return new FileResponse(file.getId(), file.getOriginalName(), file.getSizeBytes());
        }
    }
}
