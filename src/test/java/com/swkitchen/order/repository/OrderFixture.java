package com.swkitchen.order.repository;

import com.swkitchen.category.domain.Category;
import com.swkitchen.category.repository.CategoryRepository;
import com.swkitchen.estimate.domain.Address;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.order.domain.CustomerOrder;
import com.swkitchen.order.domain.PaymentMethod;
import com.swkitchen.order.domain.Recipient;
import com.swkitchen.product.domain.Dimensions;
import com.swkitchen.product.domain.DiscountType;
import com.swkitchen.product.domain.Price;
import com.swkitchen.product.domain.Product;
import com.swkitchen.product.domain.ProductOption;
import com.swkitchen.product.domain.SalesType;
import com.swkitchen.product.repository.ProductOptionRepository;
import com.swkitchen.product.repository.ProductRepository;
import java.time.LocalDateTime;

/** 주문 저장소 테스트가 함께 쓰는 고객·제품 옵션·주문 */
record OrderFixture(Account customer, Account staff, ProductOption usedIceMaker, ProductOption newSink) {

    static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 10, 10, 0);

    static OrderFixture create(
            AccountRepository accountRepository,
            CategoryRepository categoryRepository,
            ProductRepository productRepository,
            ProductOptionRepository optionRepository) {
        Account customer = accountRepository.saveAndFlush(Account.create("kimjubang", "hash", "김주방", Role.CUSTOMER));
        Account staff = accountRepository.saveAndFlush(Account.create("staff01", "hash", "박담당", Role.STAFF));
        Category top = categoryRepository.saveAndFlush(Category.create(null, "냉장·냉동", "RF", 1));
        Category mid = categoryRepository.saveAndFlush(Category.create(top, "제빙기", "IM", 1));
        Product iceMaker = productRepository.saveAndFlush(
            Product.create(mid, "제빙기 50kg", SalesType.USED, "대성", "국산", "중고 제빙기", "RFIM-00004"));
        Product sink = productRepository.saveAndFlush(
            Product.create(mid, "업소용 싱크대 1구", SalesType.NEW, "대성", "국산", "스텐 싱크대", "RFIM-00005"));
        ProductOption usedIceMaker = optionRepository.saveAndFlush(
            ProductOption.create(iceMaker, null, new Dimensions(600, 700, 1000), Price.of(890_000, DiscountType.NONE, null), 1, "products/a.jpg"));
        ProductOption newSink = optionRepository.saveAndFlush(
            ProductOption.create(sink, null, new Dimensions(1000, 600, 800), Price.of(750_000, DiscountType.NONE, null), null, "products/b.jpg"));
        return new OrderFixture(customer, staff, usedIceMaker, newSink);
    }

    /** 카드 결제 창이 열린 장바구니 주문 */
    CustomerOrder cardOrder(String paymentId, long totalAmount) {
        return CustomerOrder.create(
            customer,
            "01099998888",
            null,
            recipient(),
            null,
            totalAmount,
            PaymentMethod.CARD,
            paymentId,
            NOW.plusMinutes(10));
    }

    static Recipient recipient() {
        return Recipient.of("홍길동", "01012345678", Address.of("12773", "경기 광주시 오포로 00", "1층"), "도착 전에 전화 주세요");
    }
}
