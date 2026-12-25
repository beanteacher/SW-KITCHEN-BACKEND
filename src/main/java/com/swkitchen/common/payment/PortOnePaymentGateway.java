package com.swkitchen.common.payment;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.swkitchen.common.config.KoreaTimeZoneConfig;
import com.swkitchen.common.identity.PortOneProperties;
import com.swkitchen.order.domain.Bank;
import com.swkitchen.order.domain.RefundAccount;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** 포트원 V2 결제 조회·취소·가상계좌 닫기 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PortOnePaymentGateway implements PaymentGateway {

    private static final String BASE_URL = "https://api.portone.io";
    // 취소·닫기는 포트원이 PG 사까지 다녀오므로 본인확인 조회보다 넉넉히 둔다
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final RestClient REST_CLIENT = RestClient.builder()
        .baseUrl(BASE_URL)
        .requestFactory(requestFactory())
        .build();

    // 운송장 등록 화면의 택배사 이름 → 포트원 택배사 코드. 목록에 없거나 직접 배달이면 기타
    private static final Map<String, String> COMPANIES = Map.of(
        "CJ대한통운", "CJ",
        "롯데택배", "LOTTE",
        "한진택배", "HANJIN",
        "우체국택배", "POST",
        "로젠택배", "LOGEN",
        "경동택배", "KYUNGDONG",
        "대신택배", "DAESIN");
    private static final String OTHER_COMPANY = "ETC";

    private final PortOneProperties properties;

    @Override
    public Payment fetch(String paymentId) {
        try {
            PaymentResponse response = REST_CLIENT.get()
                .uri("/payments/{id}", paymentId)
                .header("Authorization", authorization())
                .retrieve()
                .body(PaymentResponse.class);
            if (response == null) {
                throw new PaymentGatewayException("포트원 결제 조회 응답이 비었습니다: " + paymentId);
            }
            return response.toPayment();
        } catch (RestClientException e) {
            throw failure("결제 조회", paymentId, e);
        }
    }

    @Override
    public Cancellation cancel(String paymentId, long amount, String reason) {
        return cancel(paymentId, new CancelRequest(amount, reason, null));
    }

    @Override
    public Cancellation cancelToAccount(String paymentId, long amount, String reason, RefundAccount refundAccount) {
        return cancel(paymentId, new CancelRequest(amount, reason, CancelRefundAccount.from(refundAccount)));
    }

    @Override
    public void registerDelivery(String paymentId, Delivery delivery) {
        try {
            REST_CLIENT.post()
                .uri("/payments/{id}/escrow/logistics", paymentId)
                .header("Authorization", authorization())
                .body(LogisticsRequest.from(delivery))
                .retrieve()
                .toBodilessEntity();
        } catch (RestClientException e) {
            throw failure("배송 등록", paymentId, e);
        }
    }

    private Cancellation cancel(String paymentId, CancelRequest request) {
        try {
            CancelResponse response = REST_CLIENT.post()
                .uri("/payments/{id}/cancel", paymentId)
                .header("Authorization", authorization())
                .body(request)
                .retrieve()
                .body(CancelResponse.class);
            if (response == null) {
                throw new PaymentGatewayException("포트원 결제 취소 응답이 비었습니다: " + paymentId);
            }
            return response.toCancellation(paymentId);
        } catch (RestClientException e) {
            throw failure("결제 취소", paymentId, e);
        }
    }

    @Override
    public void closeVirtualAccount(String paymentId) {
        try {
            REST_CLIENT.post()
                .uri("/payments/{id}/virtual-account/close", paymentId)
                .header("Authorization", authorization())
                .retrieve()
                .toBodilessEntity();
        } catch (RestClientException e) {
            throw failure("가상계좌 닫기", paymentId, e);
        }
    }

    private String authorization() {
        return "PortOne " + properties.apiSecret();
    }

    // 포트원 오류 본문은 { type, message } 라 결제 정보가 없어 그대로 남긴다 (예: PAYMENT_ALREADY_CANCELLED)
    private static PaymentGatewayException failure(String action, String paymentId, RestClientException e) {
        log.warn("포트원 {} 실패: paymentId={}, {}", action, paymentId, e.getMessage());
        return new PaymentGatewayException("포트원 " + action + " 실패: " + paymentId);
    }

    private static SimpleClientHttpRequestFactory requestFactory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(TIMEOUT);
        factory.setReadTimeout(TIMEOUT);
        return factory;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PaymentResponse(String status, Amount amount, Method method, List<CancellationBody> cancellations, Escrow escrow) {

        Payment toPayment() {
            long total = amount == null ? 0 : amount.total();
            String methodType = method == null ? null : method.type();
            List<Cancellation> cancellationList = cancellations == null
                ? List.of()
                : cancellations.stream().map(CancellationBody::toCancellation).toList();
            return switch (String.valueOf(status)) {
                case "PAID" -> new Payment(Status.PAID, total, null, cancellationList, escrow != null, methodType);
                case "VIRTUAL_ACCOUNT_ISSUED" -> new Payment(Status.VIRTUAL_ACCOUNT_ISSUED, total, virtualAccount(), cancellationList, escrow != null, methodType);
                default -> new Payment(Status.NOT_PAID, total, null, cancellationList, escrow != null, methodType);
            };
        }

        private VirtualAccount virtualAccount() {
            if (method == null || method.accountNumber() == null) {
                throw new PaymentGatewayException("가상계좌 발급 결과에 계좌번호가 없습니다");
            }
            LocalDateTime dueAt = method.expiredAt() == null
                ? null
                : LocalDateTime.ofInstant(method.expiredAt(), KoreaTimeZoneConfig.ZONE);
            return new VirtualAccount(bankName(method.bank()), method.accountNumber(), method.remitteeName(), dueAt);
        }

        // 고객 화면에 보일 이름. 목록에 아직 없는 은행이면 포트원 코드를 그대로 둔다
        private static String bankName(String code) {
            return Arrays.stream(Bank.values())
                .filter(bank -> bank.name().equals(code))
                .map(Bank::getDisplayName)
                .findFirst()
                .orElse(code);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Amount(long total) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Method(String type, String bank, String accountNumber, String remitteeName, Instant expiredAt) {
    }

    // 구매안전서비스 결제에만 온다
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Escrow(String status) {
    }

    // refundAccount 는 고객 계좌로 돌려줄 때만 보낸다
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CancelRequest(long amount, String reason, CancelRefundAccount refundAccount) {
    }

    record CancelRefundAccount(String bank, String number, String holderName) {

        static CancelRefundAccount from(RefundAccount account) {
            return new CancelRefundAccount(account.getBank().name(), account.getAccountNo(), account.getHolder());
        }
    }

    record LogisticsRequest(Logistics logistics) {

        static LogisticsRequest from(Delivery delivery) {
            String company = delivery.courier() == null ? OTHER_COMPANY : COMPANIES.getOrDefault(delivery.courier(), OTHER_COMPANY);
            String sentAt = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(
                delivery.sentAt().truncatedTo(ChronoUnit.SECONDS).atZone(KoreaTimeZoneConfig.ZONE));
            return new LogisticsRequest(new Logistics(company, delivery.invoiceNumber(), sentAt));
        }
    }

    record Logistics(String company, String invoiceNumber, String sentAt) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CancelResponse(CancellationBody cancellation) {

        // REQUESTED(PG 사가 처리 중)는 취소가 이미 걸렸으므로 돌려주고, 부르는 쪽이 환불 대기로 둔다
        Cancellation toCancellation(String paymentId) {
            Cancellation result = cancellation == null ? null : cancellation.toCancellation();
            if (result == null || result.status() == CancelStatus.FAILED) {
                throw new PaymentGatewayException("포트원 결제 취소가 실패했습니다: " + paymentId);
            }
            return result;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CancellationBody(String status, String id) {

        // 모르는 상태는 끝났다고 볼 수 없어 처리 중으로 둔다
        Cancellation toCancellation() {
            CancelStatus cancelStatus = switch (String.valueOf(status)) {
                case "SUCCEEDED" -> CancelStatus.SUCCEEDED;
                case "FAILED" -> CancelStatus.FAILED;
                default -> CancelStatus.REQUESTED;
            };
            return new Cancellation(id, cancelStatus);
        }
    }
}
