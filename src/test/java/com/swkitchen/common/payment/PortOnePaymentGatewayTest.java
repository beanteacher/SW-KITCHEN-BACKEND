package com.swkitchen.common.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.swkitchen.order.domain.Bank;
import com.swkitchen.order.domain.RefundAccount;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PortOnePaymentGatewayTest {

    static final ObjectMapper OBJECT_MAPPER = new ObjectMapper().findAndRegisterModules();

    // 포트원 V2 결제 조회 응답에서 쓰는 칸만 남긴 모양 (나머지 칸은 무시한다)
    static final String PAID = """
        {"status":"PAID","id":"pay-1","amount":{"total":150000,"paid":150000},"method":{"type":"PaymentMethodCard"},"orderName":"x"}
        """;
    static final String VIRTUAL_ACCOUNT_ISSUED = """
        {"status":"VIRTUAL_ACCOUNT_ISSUED","amount":{"total":150000},
         "method":{"type":"PaymentMethodVirtualAccount","bank":"KOOKMIN","accountNumber":"12345678901234",
                   "remitteeName":"성원주방","expiredAt":"2026-12-14T14:59:59Z"}}
        """;

    @Test
    @DisplayName("결제 완료는 PAID 와 총 결제 금액으로 바꾼다")
    void paid() throws Exception {
        PaymentGateway.Payment payment = read(PAID).toPayment();

        assertThat(payment).isEqualTo(new PaymentGateway.Payment(PaymentGateway.Status.PAID, 150000, null, List.of(), false, "PaymentMethodCard"));
    }

    @Test
    @DisplayName("가상계좌 발급은 은행 이름을 한글로, 입금 기한을 한국 시각으로 바꾼다")
    void virtualAccountIssued() throws Exception {
        PaymentGateway.Payment payment = read(VIRTUAL_ACCOUNT_ISSUED).toPayment();

        assertThat(payment.status()).isEqualTo(PaymentGateway.Status.VIRTUAL_ACCOUNT_ISSUED);
        assertThat(payment.methodType()).isEqualTo("PaymentMethodVirtualAccount");
        assertThat(payment.virtualAccount()).isEqualTo(new PaymentGateway.VirtualAccount(
            "국민은행",
            "12345678901234",
            "성원주방",
            LocalDateTime.of(2026, 12, 14, 23, 59, 59)));
    }

    @Test
    @DisplayName("목록에 없는 은행 코드는 그대로 둔다")
    void unknownBank() throws Exception {
        String body = VIRTUAL_ACCOUNT_ISSUED.replace("KOOKMIN", "NEW_BANK");

        assertThat(read(body).toPayment().virtualAccount().bankName()).isEqualTo("NEW_BANK");
    }

    @Test
    @DisplayName("결제 전·실패·취소는 모두 NOT_PAID 다")
    void notPaid() throws Exception {
        for (String status : new String[] {"READY", "PENDING", "FAILED", "CANCELLED", "PARTIAL_CANCELLED"}) {
            String body = PAID.replace("\"PAID\"", "\"" + status + "\"");

            assertThat(read(body).toPayment().status()).as(status).isEqualTo(PaymentGateway.Status.NOT_PAID);
        }
    }

    @Test
    @DisplayName("가상계좌 발급인데 계좌번호가 없으면 업체 오류로 본다")
    void virtualAccountWithoutNumber() throws Exception {
        String body = VIRTUAL_ACCOUNT_ISSUED.replace("\"accountNumber\":\"12345678901234\",", "");

        assertThatThrownBy(() -> read(body).toPayment()).isInstanceOf(PaymentGatewayException.class);
    }

    @Test
    @DisplayName("취소 성공·처리 중은 취소 번호와 상태를 돌려주고, 취소 실패는 업체 오류로 본다")
    void cancellation() throws Exception {
        PortOnePaymentGateway.CancelResponse succeeded = OBJECT_MAPPER.readValue(
            "{\"cancellation\":{\"status\":\"SUCCEEDED\",\"id\":\"c-1\",\"totalAmount\":150000}}",
            PortOnePaymentGateway.CancelResponse.class);
        PortOnePaymentGateway.CancelResponse requested = OBJECT_MAPPER.readValue(
            "{\"cancellation\":{\"status\":\"REQUESTED\",\"id\":\"c-2\"}}",
            PortOnePaymentGateway.CancelResponse.class);
        PortOnePaymentGateway.CancelResponse failed = OBJECT_MAPPER.readValue(
            "{\"cancellation\":{\"status\":\"FAILED\",\"id\":\"c-3\"}}",
            PortOnePaymentGateway.CancelResponse.class);

        assertThat(succeeded.toCancellation("pay-1")).isEqualTo(new PaymentGateway.Cancellation("c-1", PaymentGateway.CancelStatus.SUCCEEDED));
        assertThat(requested.toCancellation("pay-1")).isEqualTo(new PaymentGateway.Cancellation("c-2", PaymentGateway.CancelStatus.REQUESTED));
        assertThatThrownBy(() -> failed.toCancellation("pay-1")).isInstanceOf(PaymentGatewayException.class);
    }

    @Test
    @DisplayName("결제 조회의 취소 내역을 읽고, 모르는 취소 상태는 처리 중으로 본다")
    void cancellationList() throws Exception {
        String body = """
            {"status":"CANCELLED","amount":{"total":150000},"cancellations":[
              {"status":"SUCCEEDED","id":"c-1"},{"status":"FAILED","id":"c-2"},{"status":"NEW_STATE","id":"c-3"}]}
            """;

        assertThat(read(body).toPayment().cancellations()).containsExactly(
            new PaymentGateway.Cancellation("c-1", PaymentGateway.CancelStatus.SUCCEEDED),
            new PaymentGateway.Cancellation("c-2", PaymentGateway.CancelStatus.FAILED),
            new PaymentGateway.Cancellation("c-3", PaymentGateway.CancelStatus.REQUESTED));
    }

    @Test
    @DisplayName("escrow 가 온 결제만 구매안전서비스 결제로 본다")
    void escrow() throws Exception {
        assertThat(read("{\"status\":\"PAID\",\"amount\":{\"total\":1000},\"escrow\":{\"status\":\"REGISTERED\"}}").toPayment().escrow()).isTrue();
        assertThat(read("{\"status\":\"PAID\",\"amount\":{\"total\":1000}}").toPayment().escrow()).isFalse();
    }

    @Test
    @DisplayName("취소 요청: 돌려줄 계좌가 있을 때만 refundAccount 를 보낸다")
    void cancelRequest() throws Exception {
        PortOnePaymentGateway.CancelRequest toAccount = new PortOnePaymentGateway.CancelRequest(
            1_000,
            "반품 승인",
            PortOnePaymentGateway.CancelRefundAccount.from(RefundAccount.of(Bank.KOOKMIN, "12345678901234", "김주방")));

        assertThat(OBJECT_MAPPER.writeValueAsString(new PortOnePaymentGateway.CancelRequest(1_000, "반품 승인", null)))
            .isEqualTo("{\"amount\":1000,\"reason\":\"반품 승인\"}");
        assertThat(OBJECT_MAPPER.writeValueAsString(toAccount))
            .contains("\"refundAccount\":{\"bank\":\"KOOKMIN\",\"number\":\"12345678901234\",\"holderName\":\"김주방\"}");
    }

    @Test
    @DisplayName("배송 등록: 택배사 이름을 포트원 코드로 바꾸고, 직접 배달은 ETC 로 보낸다. 보낸 시각은 초까지 적는다")
    void logistics() {
        LocalDateTime sentAt = LocalDateTime.of(2026, 12, 23, 11, 0);

        assertThat(PortOnePaymentGateway.LogisticsRequest.from(new PaymentGateway.Delivery("CJ대한통운", "684912345678", sentAt)).logistics())
            .isEqualTo(new PortOnePaymentGateway.Logistics("CJ", "684912345678", "2026-12-23T11:00:00+09:00"));
        assertThat(PortOnePaymentGateway.LogisticsRequest.from(new PaymentGateway.Delivery(null, "20261223-0001", sentAt)).logistics().company())
            .isEqualTo("ETC");
    }

    private static PortOnePaymentGateway.PaymentResponse read(String body) throws Exception {
        return OBJECT_MAPPER.readValue(body, PortOnePaymentGateway.PaymentResponse.class);
    }
}
