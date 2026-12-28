package com.swkitchen.order.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.swkitchen.common.payment.PaymentCancelFailureLogger;
import com.swkitchen.common.payment.PaymentGateway;
import com.swkitchen.order.domain.PaymentMethod;
import com.swkitchen.order.domain.RefundAccount;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.repository.SalesOrderRefundRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@ExtendWith(MockitoExtension.class)
class OrderRefundTest {

    @Mock PaymentGateway gateway;
    @Mock PaymentCancelFailureLogger logger;
    @Mock SalesOrderRefundRepository refunds;
    @Mock SalesOrder order;
    @Mock RefundAccount account;
    @InjectMocks OrderService service;

    @AfterEach
    void clear() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    @ParameterizedTest
    @CsvSource({"false,SUCCEEDED,0", "true,REQUESTED,0", "false,REQUESTED,1", "true,SUCCEEDED,2"})
    @DisplayName("포트원 환불 후 저장 실패나 커밋 미확정일 때만 복구할 번호를 남긴다")
    void completion(boolean escrow, PaymentGateway.CancelStatus status, int completion) {
        TransactionSynchronizationManager.initSynchronization();
        when(order.getPaymentMethod()).thenReturn(escrow ? PaymentMethod.VIRTUAL_ACCOUNT : PaymentMethod.CARD);
        when(order.isEscrow()).thenReturn(escrow);
        when(order.getOrderNo()).thenReturn("20261214-0001");
        when(order.getPortonePaymentId()).thenReturn("pay");
        PaymentGateway.Cancellation result = new PaymentGateway.Cancellation("cancel", status);
        if (escrow) {
            when(gateway.cancelToAccount("pay", 100, "반품 승인", account)).thenReturn(result);
        } else {
            when(gateway.cancel("pay", 100, "반품 승인")).thenReturn(result);
        }
        if (completion == TransactionSynchronization.STATUS_ROLLED_BACK) {
            when(refunds.save(any())).thenThrow(new IllegalStateException());
            assertThatThrownBy(() -> service.refund(order, null, 100, account, "반품 승인"))
                .isInstanceOf(IllegalStateException.class);
        } else {
            service.refund(order, null, 100, account, "반품 승인");
        }
        verifyNoInteractions(logger);
        TransactionSynchronizationManager.getSynchronizations().forEach(sync -> sync.afterCompletion(completion));
        if (completion == TransactionSynchronization.STATUS_COMMITTED) {
            verifyNoInteractions(logger);
        } else {
            verify(logger).refundNotCommitted("20261214-0001", "pay", "cancel");
        }
    }
}
