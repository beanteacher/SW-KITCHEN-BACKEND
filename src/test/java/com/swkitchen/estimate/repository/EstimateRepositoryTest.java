package com.swkitchen.estimate.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swkitchen.RepositoryTest;
import com.swkitchen.category.domain.Category;
import com.swkitchen.category.repository.CategoryRepository;
import com.swkitchen.estimate.domain.Estimate;
import com.swkitchen.estimate.domain.EstimateItem;
import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.domain.ItemType;
import com.swkitchen.estimate.domain.StoreState;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@RepositoryTest
class EstimateRepositoryTest {

    @Autowired
    EstimateRepository estimateRepository;

    @Autowired
    EstimateItemRepository itemRepository;

    @Autowired
    EstimateRequestRepository requestRepository;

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

    Account staff;
    EstimateRequest request;
    ProductOption workTable;

    @BeforeEach
    void setUp() {
        Account customer = accountRepository.saveAndFlush(Account.create("kimjubang", "hash", "김주방", Role.CUSTOMER));
        staff = accountRepository.saveAndFlush(Account.create("staff01", "hash", "박담당", Role.STAFF));
        request = requestRepository.saveAndFlush(
            EstimateRequest.create(customer, EstimateRequestRepositoryTest.sheet(StoreState.NEW, "1", null)));

        Category top = categoryRepository.saveAndFlush(Category.create(null, "작업대·싱크", "WS", 1));
        Category table = categoryRepository.saveAndFlush(Category.create(top, "작업대", "WT", 1));
        Product product = productRepository.saveAndFlush(
            Product.create(table, "스텐 작업대", SalesType.STOCK, "대성", "국산", "강직도 좋은 스텐 작업대", "WSWT-00016"));
        workTable = optionRepository.saveAndFlush(ProductOption.create(
            product,
            null,
            new Dimensions(1500, 600, 800),
            Price.of(320_000, DiscountType.NONE, null),
            3,
            "products/a.jpg"));
    }

    @Test
    @DisplayName("견적서와 품목을 저장한다. 카탈로그 품목은 지금 옵션의 구분·품명·규격·상품 코드·판매가를 복사한다")
    void saveWithItems() {
        Estimate estimate = estimateRepository.saveAndFlush(estimate());
        itemRepository.saveAndFlush(EstimateItem.custom(estimate, 2, "맞춤 싱크대", "2400*700*850", 1, 1_200_000));
        itemRepository.saveAndFlush(EstimateItem.catalog(estimate, 1, workTable, 2));
        em.clear();

        Estimate saved = estimateRepository.findById(estimate.getId()).orElseThrow();
        assertThat(saved.getQuotedAt()).isEqualTo(LocalDateTime.of(2026, 11, 24, 18, 0));
        assertThat(saved.getRevisedAt()).isNull();
        assertThat(saved.getItems()).extracting(EstimateItem::getLineNo).containsExactly(1, 2);

        EstimateItem catalog = saved.getItems().get(0);
        assertThat(catalog.getItemType()).isEqualTo(ItemType.STOCK);
        assertThat(catalog.getItemName()).isEqualTo("스텐 작업대");
        assertThat(catalog.getSpec()).isEqualTo("1500*600*800");
        assertThat(catalog.getProductCode()).isEqualTo("WSWT-00016-01");
        assertThat(catalog.getUnitPrice()).isEqualTo(320_000);

        EstimateItem custom = saved.getItems().get(1);
        assertThat(custom.getItemType()).isEqualTo(ItemType.CUSTOM);
        assertThat(custom.getProductOption()).isNull();
    }

    @Test
    @DisplayName("견적 요청 하나에 견적서는 하나뿐이다")
    void oneEstimatePerRequest() {
        estimateRepository.saveAndFlush(estimate());

        assertThatThrownBy(() -> estimateRepository.saveAndFlush(estimate()))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("주문제작품이 아닌 품목에 옵션이 없으면 DB 가 막는다")
    void catalogNeedsOption() {
        Estimate estimate = estimateRepository.saveAndFlush(estimate());
        EstimateItem item = itemRepository.saveAndFlush(EstimateItem.catalog(estimate, 1, workTable, 1));

        // 엔티티로는 옵션을 뺄 수 없어 직접 바꾼다
        assertThatThrownBy(() -> jdbc.update("UPDATE estimate_item SET product_option_id = NULL WHERE id = ?", item.getId()))
            .hasMessageContaining("ck_estimate_item_option");
    }

    @Test
    @DisplayName("한 견적서에 같은 No. 의 품목은 둘 수 없다")
    void duplicateLineNo() {
        Estimate estimate = estimateRepository.saveAndFlush(estimate());
        itemRepository.saveAndFlush(EstimateItem.catalog(estimate, 1, workTable, 1));

        assertThatThrownBy(() -> itemRepository.saveAndFlush(EstimateItem.custom(estimate, 1, "맞춤 싱크대", "2400*700*850", 1, 1_000)))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("견적에 쓰인 제품 옵션은 지울 수 없다")
    void optionInUse() {
        Estimate estimate = estimateRepository.saveAndFlush(estimate());
        itemRepository.saveAndFlush(EstimateItem.catalog(estimate, 1, workTable, 1));

        assertThatThrownBy(() -> jdbc.update("DELETE FROM product_option WHERE id = ?", workTable.getId()))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    private Estimate estimate() {
        return Estimate.create(
            request,
            request.getSheet().getKitchen(),
            request.getSheet().getAddress(),
            LocalDate.of(2026, 12, 10),
            "현장을 보니 주방이 조금 넓습니다.",
            1_840_000,
            staff,
            LocalDateTime.of(2026, 11, 24, 18, 0));
    }
}
