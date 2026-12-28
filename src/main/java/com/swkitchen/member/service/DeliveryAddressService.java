package com.swkitchen.member.service;

import com.swkitchen.common.exception.AppException;
import com.swkitchen.common.exception.ErrorCode;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.DeliveryAddress;
import com.swkitchen.member.dto.DeliveryAddressDto;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.member.repository.DeliveryAddressRepository;
import com.swkitchen.order.domain.Recipient;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 고객의 배송지 (마이페이지 배송지 관리, 주문서의 배송지 목록). 고객마다 20개까지이고 그중 하나가 기본이다.
 * 모든 바꾸기는 바뀐 목록을 돌려줘 화면이 다시 그린다
 */
@Service
@Transactional
@RequiredArgsConstructor
public class DeliveryAddressService {

    private final DeliveryAddressRepository addressRepository;
    private final AccountRepository accountRepository;

    @Transactional(readOnly = true)
    public List<DeliveryAddressDto.Response> list(Long accountId) {
        return addressRepository.findByAccountIdOrderByDefaultAddressDescCreatedAtAscIdAsc(accountId).stream()
            .map(DeliveryAddressDto.Response::from)
            .toList();
    }

    /** 처음 저장하는 배송지는 체크와 상관없이 기본이 된다. 기본으로 체크했으면 예전 기본을 먼저 푼다 */
    public List<DeliveryAddressDto.Response> create(Long accountId, DeliveryAddressDto.CreateRequest request) {
        // 같은 고객이 동시에 저장하는 일은 드물어 잠그지 않는다. 넘어도 21개 정도다
        long count = addressRepository.countByAccountId(accountId);
        if (count >= DeliveryAddress.MAX_PER_CUSTOMER) {
            throw new AppException(ErrorCode.ADDRESS_LIMIT_EXCEEDED);
        }
        boolean asDefault = count == 0 || request.isDefault();
        if (asDefault) {
            unsetDefault(accountId);
        }
        Account account = accountRepository.getReferenceById(accountId);
        addressRepository.save(DeliveryAddress.create(
            account,
            request.label(),
            request.recipientName(),
            request.recipientPhone(),
            request.toAddress(),
            asDefault));
        return list(accountId);
    }

    /**
     * 주문서에서 "배송지 목록에 저장"을 체크한 주문의 결제가 끝나면 그 받는 사람·주소를 배송지로 저장한다.
     * 결제는 이미 끝났으므로 20개가 찼으면(주문서를 연 사이 다른 곳에서 채움) 저장하지 않고 넘어간다
     */
    public void saveFromOrder(Account account, String label, Recipient recipient, boolean asDefault) {
        long count = addressRepository.countByAccountId(account.getId());
        if (count >= DeliveryAddress.MAX_PER_CUSTOMER) {
            return;
        }
        boolean makeDefault = count == 0 || asDefault;
        if (makeDefault) {
            unsetDefault(account.getId());
        }
        addressRepository.save(DeliveryAddress.create(account, label, recipient.getName(), recipient.getPhone(), recipient.getAddress(), makeDefault));
    }

    public List<DeliveryAddressDto.Response> update(Long accountId, Long id, DeliveryAddressDto.UpdateRequest request) {
        DeliveryAddress address = find(accountId, id);

        address.change(request.label(), request.recipientName(), request.recipientPhone(), request.toAddress());
        return list(accountId);
    }

    public List<DeliveryAddressDto.Response> makeDefault(Long accountId, Long id) {
        DeliveryAddress address = find(accountId, id);
        if (!address.isDefaultAddress()) {
            unsetDefault(accountId);
            address.makeDefault();
        }
        return list(accountId);
    }

    /** 기본 배송지를 지우면 다른 배송지를 기본으로 올리지 않는다. 다음 주문서는 빈칸에서 시작한다 */
    public List<DeliveryAddressDto.Response> delete(Long accountId, Long id) {
        DeliveryAddress address = find(accountId, id);

        addressRepository.delete(address);
        addressRepository.flush();
        return list(accountId);
    }

    private DeliveryAddress find(Long accountId, Long id) {
        return addressRepository.findByIdAndAccountId(id, accountId)
            .orElseThrow(() -> new AppException(ErrorCode.ADDRESS_NOT_FOUND));
    }

    /**
     * 예전 기본을 풀고 바로 DB 에 보낸다. 새 기본을 정한 뒤 한꺼번에 보내면 Hibernate 가 새 줄 넣기를 먼저 실행해
     * 잠깐 기본이 둘이 되어 "고객마다 기본 하나" 유니크에 걸린다
     */
    private void unsetDefault(Long accountId) {
        addressRepository.findByAccountIdAndDefaultAddressTrue(accountId).ifPresent(current -> {
            current.unsetDefault();
            addressRepository.flush();
        });
    }
}
