package com.swkitchen.member.controller;

import com.swkitchen.common.dto.ApiResponse;
import com.swkitchen.member.dto.DeliveryAddressDto;
import com.swkitchen.member.service.DeliveryAddressService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 마이페이지 배송지 관리와 주문서의 배송지 목록. 자기 배송지만 다룬다 */
@RestController
@RequestMapping("/api/v1/member/me/delivery-address")
@RequiredArgsConstructor
public class DeliveryAddressController {

    private final DeliveryAddressService addressService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<DeliveryAddressDto.Response>>> list(@AuthenticationPrincipal Long accountId) {
        List<DeliveryAddressDto.Response> addresses = addressService.list(accountId);

        return ResponseEntity.ok(ApiResponse.success(addresses));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<List<DeliveryAddressDto.Response>>> create(
            @AuthenticationPrincipal Long accountId,
            @Valid @RequestBody DeliveryAddressDto.CreateRequest request) {
        List<DeliveryAddressDto.Response> addresses = addressService.create(accountId, request);

        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(addresses));
    }

    @PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<List<DeliveryAddressDto.Response>>> update(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id,
            @Valid @RequestBody DeliveryAddressDto.UpdateRequest request) {
        List<DeliveryAddressDto.Response> addresses = addressService.update(accountId, id, request);

        return ResponseEntity.ok(ApiResponse.success(addresses));
    }

    @PostMapping("/{id}/default")
    public ResponseEntity<ApiResponse<List<DeliveryAddressDto.Response>>> makeDefault(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id) {
        List<DeliveryAddressDto.Response> addresses = addressService.makeDefault(accountId, id);

        return ResponseEntity.ok(ApiResponse.success(addresses));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<List<DeliveryAddressDto.Response>>> delete(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id) {
        List<DeliveryAddressDto.Response> addresses = addressService.delete(accountId, id);

        return ResponseEntity.ok(ApiResponse.success(addresses));
    }
}
