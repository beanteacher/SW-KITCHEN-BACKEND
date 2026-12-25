package com.swkitchen.order.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.swkitchen.TestcontainersConfig;
import com.swkitchen.common.payment.PaymentGateway;
import com.swkitchen.estimate.domain.Address;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.order.domain.PaymentMethod;
import com.swkitchen.order.domain.Recipient;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.repository.SalesOrderRepository;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "portone.fake-payment=true")
@Import(TestcontainersConfig.class)
@Transactional
class FakePaymentGatewayTest {

    @Autowired
    PaymentGateway paymentGateway;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    SalesOrderRepository orderRepository;

    @Test
    @DisplayName("켜면 진짜 포트원 대신 쓰이고, 카드는 주문 금액 그대로 결제 완료, 계좌 입금은 가상계좌 발급으로 답한다")
    void answersFromOrder() {
        Account kim = accountRepository.save(Account.create("kitchen01", "hash", "김주방", Role.CUSTOMER));
        order(kim, "pay-card", PaymentMethod.CARD);
        order(kim, "pay-va", PaymentMethod.VIRTUAL_ACCOUNT);

        assertThat(paymentGateway).isInstanceOf(FakePaymentGateway.class);
        PaymentGateway.Payment card = paymentGateway.fetch("pay-card");
        assertThat(card.status()).isEqualTo(PaymentGateway.Status.PAID);
        assertThat(card.methodType()).isEqualTo("PaymentMethodCard");
        assertThat(card.amount()).isEqualTo(890_000);
        PaymentGateway.Payment va = paymentGateway.fetch("pay-va");
        assertThat(va.status()).isEqualTo(PaymentGateway.Status.VIRTUAL_ACCOUNT_ISSUED);
        assertThat(va.methodType()).isEqualTo("PaymentMethodVirtualAccount");
        assertThat(va.virtualAccount().dueAt()).isNotNull();
        assertThat(va.virtualAccount().bankName()).isEqualTo("국민은행");
        assertThat(paymentGateway.cancel("pay-card", 890_000, "테스트").status()).isEqualTo(PaymentGateway.CancelStatus.SUCCEEDED);
    }

    @Test
    @DisplayName("계좌 입금은 입금한 것으로 표시한 뒤부터 결제 완료로 답한다")
    void depositTurnsVirtualAccountPaid() {
        Account kim = accountRepository.save(Account.create("kitchen01", "hash", "김주방", Role.CUSTOMER));
        SalesOrder order = order(kim, "pay-va", PaymentMethod.VIRTUAL_ACCOUNT);
        FakePaymentGateway fake = (FakePaymentGateway) paymentGateway;

        assertThat(fake.fetch("pay-va").status()).isEqualTo(PaymentGateway.Status.VIRTUAL_ACCOUNT_ISSUED);
        assertThat(fake.deposit(order.getId())).isEqualTo("pay-va");
        assertThat(fake.fetch("pay-va").status()).isEqualTo(PaymentGateway.Status.PAID);
    }

    private SalesOrder order(Account customer, String paymentId, PaymentMethod method) {
        return orderRepository.save(SalesOrder.create(
            customer,
            "01099998888",
            null,
            Recipient.of("홍길동", "01012345678", Address.of("12773", "경기 광주시 오포로 00", "1층"), null),
            null,
            890_000,
            method,
            paymentId,
            LocalDateTime.now().plusMinutes(10)));
    }
}
