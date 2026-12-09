package com.swkitchen.cart.domain;

import com.swkitchen.member.domain.Account;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.OrderBy;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

/**
 * 장바구니. 회원은 계정마다 하나, 비회원은 쿠키에 둔 장바구니 ID 마다 하나다.
 * 비회원 쿠키 값은 DB 에 그대로 두지 않고 SHA-256 만 둔다 (DB 가 새어도 남의 장바구니를 열 수 없게)
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Cart {

    /** 비회원 장바구니는 마지막으로 쓴 뒤 이 시간이 지나면 안 보이고 정리 작업이 지운다 */
    public static final long GUEST_TTL_HOURS = 6;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 비회원이면 비어 있다
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "account_id")
    private Account account;

    // 회원이면 비어 있다
    @Column(length = 64, columnDefinition = "char(64)")
    private String guestKeyHash;

    @Column(nullable = false)
    private LocalDateTime lastUsedAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    // 읽기용. 저장·삭제는 CartItemRepository 로 하고, 줄을 만들 때 함께 맞춘다
    @OneToMany(mappedBy = "cart")
    @OrderBy("createdAt")
    private List<CartItem> items = new ArrayList<>();

    public static Cart forMember(Account account, LocalDateTime now) {
        Cart cart = new Cart();
        cart.account = account;
        cart.lastUsedAt = now;
        return cart;
    }

    public static Cart forGuest(String guestKeyHash, LocalDateTime now) {
        Cart cart = new Cart();
        cart.guestKeyHash = guestKeyHash;
        cart.lastUsedAt = now;
        return cart;
    }

    /** 비회원이 장바구니를 쓸 때마다 6시간을 새로 센다 */
    public void touch(LocalDateTime now) {
        this.lastUsedAt = now;
    }

    /** 회원 장바구니가 없는 고객이 로그인하면 비회원 장바구니를 그대로 회원 장바구니로 바꾼다 */
    public void claimBy(Account account) {
        this.account = account;
        this.guestKeyHash = null;
    }

    public boolean isExpiredGuest(LocalDateTime now) {
        return account == null && lastUsedAt.isBefore(now.minusHours(GUEST_TTL_HOURS));
    }

    public List<CartItem> getItems() {
        return Collections.unmodifiableList(items);
    }

    void addItem(CartItem item) {
        items.add(item);
    }

    public void removeItems(List<CartItem> removed) {
        items.removeAll(removed);
    }
}
