package com.swkitchen.cart.service;

import com.swkitchen.cart.domain.Cart;
import com.swkitchen.cart.domain.CartItem;
import com.swkitchen.cart.dto.CartDto;
import com.swkitchen.cart.repository.CartItemRepository;
import com.swkitchen.cart.repository.CartRepository;
import com.swkitchen.common.config.ImageProperties;
import com.swkitchen.common.dto.ErrorResponse;
import com.swkitchen.common.exception.AppException;
import com.swkitchen.common.exception.ErrorCode;
import com.swkitchen.common.security.CryptoUtil;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.product.domain.ProductOption;
import com.swkitchen.product.repository.ProductOptionRepository;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 장바구니. 고객은 계정마다 하나, 비회원은 guest_cart 쿠키마다 하나다. 담당자·관리자는 쓰지 않는다.
 * 비회원 쿠키 값은 DB 에 그대로 두지 않고 SHA-256 으로만 찾는다
 */
@Service
@Transactional
@RequiredArgsConstructor
public class CartService {

    public static final Duration GUEST_COOKIE_TIME = Duration.ofHours(Cart.GUEST_TTL_HOURS);
    private static final int GUEST_KEY_BYTES = 32;

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final AccountRepository accountRepository;
    private final ProductOptionRepository optionRepository;
    private final ImageProperties imageProperties;

    /** 볼 때도 마지막으로 쓴 시각을 새로 적는다. 비회원은 여기서 6시간을 다시 센다 */
    public CartDto.Result get(Long accountId, String guestKey) {
        Owner owner = owner(accountId, guestKey);
        Cart cart = owner.find().orElse(null);
        if (cart != null) {
            cart.touch(LocalDateTime.now());
        }
        return result(cart, owner);
    }

    /** 이미 담긴 옵션이면 수량을 더한다. 더한 수량이 살 수 있는 수량을 넘으면 담지 않는다 */
    public CartDto.Result add(Long accountId, String guestKey, CartDto.AddRequest request) {
        Owner owner = owner(accountId, guestKey);
        ProductOption option = optionRepository.findById(request.productOptionId())
            .orElseThrow(() -> new AppException(ErrorCode.OPTION_NOT_FOUND));
        LocalDateTime now = LocalDateTime.now();
        Cart cart = owner.find().orElseGet(() -> cartRepository.save(owner.newCart(now)));
        cart.touch(now);

        Optional<CartItem> existing = findItem(cart, option.getId());
        int quantity = existing.map(CartItem::getQuantity).orElse(0) + request.quantity();
        checkQuantity(option, quantity);
        if (existing.isPresent()) {
            existing.get().addQuantity(request.quantity());
        } else {
            cartItemRepository.save(CartItem.create(cart, option, request.quantity(), now));
        }
        return result(cart, owner);
    }

    /**
     * 지난 주문의 [장바구니 담기]. 담기와 달리 막지 않고, 이미 담긴 수량과 더해 살 수 있는 수량을 넘지 않는 만큼만 담는다.
     * 담은 수량을 돌려준다 (0 이면 담지 않았고, 장바구니도 새로 만들지 않는다)
     */
    public int addUpToPurchasable(Long customerId, ProductOption option, int quantity) {
        Optional<Cart> found = cartRepository.findByAccountId(customerId);
        Optional<CartItem> existing = found.flatMap(cart -> findItem(cart, option.getId()));
        int added = Math.min(quantity, option.purchasableQty() - existing.map(CartItem::getQuantity).orElse(0));
        if (added <= 0) {
            return 0;
        }
        LocalDateTime now = LocalDateTime.now();
        Cart cart = found.orElseGet(() -> cartRepository.save(Cart.forMember(accountRepository.getReferenceById(customerId), now)));
        cart.touch(now);
        if (existing.isPresent()) {
            existing.get().addQuantity(added);
        } else {
            cartItemRepository.save(CartItem.create(cart, option, added, now));
        }
        return added;
    }

    /** 살 수 있는 수량 이하로만 바꾼다. 로그인 때 합쳐 넘어 있는 줄도 이 수량으로 줄여야 주문할 수 있다 */
    public CartDto.Result changeQuantity(Long accountId, String guestKey, Long productOptionId, CartDto.QuantityRequest request) {
        Owner owner = owner(accountId, guestKey);
        Cart cart = owner.find().orElseThrow(() -> new AppException(ErrorCode.CART_ITEM_NOT_FOUND));
        CartItem item = findItem(cart, productOptionId).orElseThrow(() -> new AppException(ErrorCode.CART_ITEM_NOT_FOUND));
        checkQuantity(item.getProductOption(), request.quantity());

        item.changeQuantity(request.quantity());
        cart.touch(LocalDateTime.now());
        return result(cart, owner);
    }

    /** 장바구니에 없는 옵션은 건너뛴다 (다른 창에서 이미 뺐을 수 있다) */
    public CartDto.Result remove(Long accountId, String guestKey, Collection<Long> productOptionIds) {
        Owner owner = owner(accountId, guestKey);
        Cart cart = owner.find().orElse(null);
        if (cart != null) {
            List<CartItem> removed = cart.getItems().stream()
                .filter(item -> productOptionIds.contains(item.getProductOption().getId()))
                .toList();
            cartItemRepository.deleteAll(removed);
            cart.removeItems(removed);
            cart.touch(LocalDateTime.now());
        }
        return result(cart, owner);
    }

    /** 탈퇴하면 회원 장바구니를 지운다 */
    public void deleteForWithdrawal(Long customerId) {
        cartRepository.findByAccountId(customerId).ifPresent(cart -> {
            cartItemRepository.deleteAll(cart.getItems());
            cartRepository.delete(cart);
        });
    }

    /** 장바구니 주문의 결제가 끝나면 주문한 옵션 줄을 그 고객의 장바구니에서 뺀다 */
    public void removeOrdered(Long customerId, Collection<Long> productOptionIds) {
        cartRepository.findByAccountId(customerId).ifPresent(cart -> {
            List<CartItem> ordered = cart.getItems().stream()
                .filter(item -> productOptionIds.contains(item.getProductOption().getId()))
                .toList();
            cartItemRepository.deleteAll(ordered);
            cart.removeItems(ordered);
        });
    }

    /**
     * 고객이 로그인하면 비회원 장바구니를 회원 장바구니에 합치고 비회원 장바구니를 지운다.
     * 같은 옵션은 수량을 더하고, 살 수 있는 수량을 넘어도 줄이지 않는다 (장바구니 화면이 줄여 달라고 알린다).
     * 회원 장바구니가 없으면 비회원 장바구니를 그대로 회원 것으로 바꾼다
     */
    public void mergeGuestCart(Long customerId, String guestKey) {
        LocalDateTime now = LocalDateTime.now();
        Optional<Cart> found = cartRepository.findByGuestKeyHash(CryptoUtil.sha256(guestKey))
            .filter(cart -> !cart.isExpiredGuest(now));
        if (found.isEmpty()) {
            return;
        }
        Cart guest = found.get();
        Account customer = accountRepository.getReferenceById(customerId);
        Optional<Cart> memberCart = cartRepository.findByAccountId(customerId);
        if (memberCart.isEmpty()) {
            guest.claimBy(customer);
            guest.touch(now);
            return;
        }
        Cart member = memberCart.get();
        for (CartItem item : guest.getItems()) {
            Optional<CartItem> same = findItem(member, item.getProductOption().getId());
            if (same.isPresent()) {
                same.get().addQuantity(item.getQuantity());
            } else {
                cartItemRepository.save(CartItem.create(member, item.getProductOption(), item.getQuantity(), item.getCreatedAt()));
            }
        }
        member.touch(now);
        cartItemRepository.deleteAll(guest.getItems());
        cartRepository.delete(guest);
    }

    private Owner owner(Long accountId, String guestKey) {
        if (accountId == null) {
            return new Owner(null, guestKey);
        }
        Account account = accountRepository.findById(accountId).orElseThrow(() -> new AppException(ErrorCode.UNAUTHORIZED));
        if (account.getRole() != Role.CUSTOMER) {
            throw new AppException(ErrorCode.CART_STAFF_NOT_ALLOWED);
        }
        return new Owner(account, null);
    }

    private static Optional<CartItem> findItem(Cart cart, Long productOptionId) {
        return cart.getItems().stream()
            .filter(item -> item.getProductOption().getId().equals(productOptionId))
            .findFirst();
    }

    private static void checkQuantity(ProductOption option, int quantity) {
        int max = option.purchasableQty();
        if (quantity <= max) {
            return;
        }
        String message = option.visibleQty() == null || max == ProductOption.MAX_ORDER_QTY
            ? "%d개까지 담을 수 있습니다".formatted(ProductOption.MAX_ORDER_QTY)
            : "남은 수량 %d".formatted(max);
        throw new AppException(ErrorCode.CART_QTY_EXCEEDED, List.of(new ErrorResponse.FieldError("quantity", message)));
    }

    /** cart 는 아직 장바구니가 없으면 null */
    private CartDto.Result result(Cart cart, Owner owner) {
        CartDto.Response response = cart == null
            ? CartDto.Response.EMPTY
            : new CartDto.Response(cart.getItems().stream()
                .map(item -> CartDto.ItemResponse.of(item, imageProperties::urlOf))
                .toList());
        return new CartDto.Result(response, owner.cookieKey(cart));
    }

    /**
     * 이번 요청의 장바구니 주인. 고객이면 account, 비회원이면 쿠키 값(없거나 지난 장바구니면 새 값을 만든다).
     * 쿠키 값은 매번 다시 주어 6시간을 새로 센다
     */
    private final class Owner {

        private final Account account;
        private String guestKey;

        private Owner(Account account, String guestKey) {
            this.account = account;
            this.guestKey = guestKey;
        }

        Optional<Cart> find() {
            if (account != null) {
                return cartRepository.findByAccountId(account.getId());
            }
            if (guestKey == null || guestKey.isBlank()) {
                return Optional.empty();
            }
            return cartRepository.findByGuestKeyHash(CryptoUtil.sha256(guestKey))
                .filter(cart -> !cart.isExpiredGuest(LocalDateTime.now()));
        }

        Cart newCart(LocalDateTime now) {
            if (account != null) {
                return Cart.forMember(account, now);
            }
            guestKey = CryptoUtil.randomToken(GUEST_KEY_BYTES);
            return Cart.forGuest(CryptoUtil.sha256(guestKey), now);
        }

        /** 비회원이고 장바구니가 있을 때만 쿠키로 줄 값. 장바구니가 없으면 쿠키를 만들지 않는다 */
        String cookieKey(Cart cart) {
            return account == null && cart != null ? guestKey : null;
        }
    }
}
