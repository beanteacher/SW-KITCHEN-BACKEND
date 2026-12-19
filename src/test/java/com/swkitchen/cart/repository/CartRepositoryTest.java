package com.swkitchen.cart.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swkitchen.RepositoryTest;
import com.swkitchen.cart.domain.Cart;
import com.swkitchen.cart.domain.CartItem;
import com.swkitchen.cart.domain.CartItemId;
import com.swkitchen.category.domain.Category;
import com.swkitchen.category.repository.CategoryRepository;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.product.domain.Dimensions;
import com.swkitchen.product.domain.DiscountType;
import com.swkitchen.product.domain.Price;
import com.swkitchen.product.domain.Product;
import com.swkitchen.product.domain.ProductOption;
import com.swkitchen.product.domain.SalesType;
import com.swkitchen.product.repository.ProductOptionRepository;
import com.swkitchen.product.repository.ProductRepository;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@RepositoryTest
class CartRepositoryTest {

    static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 10, 10, 0);
    static final String GUEST = "a".repeat(64);

    @Autowired
    CartRepository cartRepository;

    @Autowired
    CartItemRepository itemRepository;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    CategoryRepository categoryRepository;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    ProductOptionRepository optionRepository;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    Account customer;
    ProductOption sink;
    ProductOption table;

    @BeforeEach
    void setUp() {
        customer = accountRepository.saveAndFlush(Account.create("kimjubang", "hash", "김주방", Role.CUSTOMER));
        Category top = categoryRepository.saveAndFlush(Category.create(null, "작업대·싱크", "WS", 1));
        Category mid = categoryRepository.saveAndFlush(Category.create(top, "싱크대", "SK", 1));
        Product product = productRepository.saveAndFlush(
            Product.create(mid, "업소용 싱크대", SalesType.NEW, "대성", "국산", "스텐 싱크대", "WSSK-00001"));
        sink = optionRepository.saveAndFlush(option(product, 1000));
        table = optionRepository.saveAndFlush(option(product, 1200));
    }

    @Test
    @DisplayName("회원 장바구니에 담은 줄을 담은 순서로 읽는다")
    void memberCartItems() {
        Cart cart = cartRepository.saveAndFlush(Cart.forMember(customer, NOW));
        itemRepository.saveAndFlush(CartItem.create(cart, table, 2, NOW.plusMinutes(1)));
        itemRepository.saveAndFlush(CartItem.create(cart, sink, 1, NOW));
        em.clear();

        Cart saved = cartRepository.findByAccountId(customer.getId()).orElseThrow();

        assertThat(saved.getItems()).extracting(CartItem::getQuantity).containsExactly(1, 2);
        assertThat(saved.getItems().get(0).getProductOption().getId()).isEqualTo(sink.getId());
    }

    @Test
    @DisplayName("비회원 장바구니는 쿠키 값의 해시로 찾는다")
    void guestCart() {
        cartRepository.saveAndFlush(Cart.forGuest(GUEST, NOW));
        em.clear();

        assertThat(cartRepository.findByGuestKeyHash(GUEST)).isPresent();
        assertThat(cartRepository.findByGuestKeyHash("b".repeat(64))).isEmpty();
    }

    @Test
    @DisplayName("비회원 장바구니를 회원 장바구니로 바꾸면 해시가 비고 계정이 채워진다")
    void claimGuestCart() {
        Cart cart = cartRepository.saveAndFlush(Cart.forGuest(GUEST, NOW));

        cart.claimBy(customer);
        cartRepository.saveAndFlush(cart);
        em.clear();

        Cart saved = cartRepository.findByAccountId(customer.getId()).orElseThrow();
        assertThat(saved.getGuestKeyHash()).isNull();
    }

    @Test
    @DisplayName("비회원 장바구니는 마지막으로 쓴 뒤 6시간이 지나면 지난 것으로 본다. 회원 장바구니는 지나지 않는다")
    void guestExpiry() {
        Cart guest = Cart.forGuest(GUEST, NOW);
        Cart member = Cart.forMember(customer, NOW);

        assertThat(guest.isExpiredGuest(NOW.plusHours(6))).isFalse();
        assertThat(guest.isExpiredGuest(NOW.plusHours(6).plusSeconds(1))).isTrue();
        assertThat(member.isExpiredGuest(NOW.plusDays(30))).isFalse();
    }

    @Test
    @DisplayName("한 회원에 장바구니는 하나뿐이다")
    void oneCartPerMember() {
        cartRepository.saveAndFlush(Cart.forMember(customer, NOW));

        assertThatThrownBy(() -> cartRepository.saveAndFlush(Cart.forMember(customer, NOW)))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("계정과 비회원 해시 중 꼭 하나만 있어야 한다")
    void ownerIsOneOf() {
        assertThatThrownBy(() -> jdbc.update("INSERT INTO cart (last_used_at, created_at) VALUES (NOW(), NOW())"))
            .hasMessageContaining("ck_cart_owner");
        assertThatThrownBy(() -> jdbc.update(
            "INSERT INTO cart (account_id, guest_key_hash, last_used_at, created_at) VALUES (?, ?, NOW(), NOW())",
            customer.getId(),
            GUEST))
            .hasMessageContaining("ck_cart_owner");
    }

    @Test
    @DisplayName("수량은 1 이상이다. 로그인 때 합친 수량은 99개를 넘어도 저장된다")
    void quantity() {
        Cart cart = cartRepository.saveAndFlush(Cart.forMember(customer, NOW));

        assertThatThrownBy(() -> itemRepository.saveAndFlush(CartItem.create(cart, sink, 0, NOW)))
            .hasMessageContaining("ck_cart_item_qty");
        em.clear();

        CartItem merged = itemRepository.saveAndFlush(CartItem.create(cartRepository.findById(cart.getId()).orElseThrow(), em.find(ProductOption.class, table.getId()), 99, NOW));
        merged.addQuantity(99);
        itemRepository.saveAndFlush(merged);
        em.clear();

        assertThat(itemRepository.findById(new CartItemId(cart.getId(), table.getId())).orElseThrow().getQuantity()).isEqualTo(198);
    }

    @Test
    @DisplayName("담긴 옵션을 지우면 장바구니 줄도 함께 지워진다 (장바구니 때문에 제품 삭제가 막히지 않는다)")
    void optionDeleteRemovesCartItem() {
        Cart cart = cartRepository.saveAndFlush(Cart.forMember(customer, NOW));
        itemRepository.saveAndFlush(CartItem.create(cart, sink, 1, NOW));
        em.clear();

        jdbc.update("DELETE FROM product_option WHERE id = ?", sink.getId());

        assertThat(itemRepository.count()).isZero();
    }

    private static ProductOption option(Product product, int width) {
        return ProductOption.create(product, null, new Dimensions(width, 600, 850), Price.of(450_000, DiscountType.NONE, null), null, "products/a.jpg");
    }
}
