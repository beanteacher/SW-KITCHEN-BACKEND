package com.swkitchen.product.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.swkitchen.RepositoryTest;
import com.swkitchen.category.domain.Category;
import com.swkitchen.category.repository.CategoryRepository;
import com.swkitchen.product.domain.Dimensions;
import com.swkitchen.product.domain.DiscountType;
import com.swkitchen.product.domain.OptionImage;
import com.swkitchen.product.domain.Price;
import com.swkitchen.product.domain.Product;
import com.swkitchen.product.domain.ProductDetailImage;
import com.swkitchen.product.domain.ProductImage;
import com.swkitchen.product.domain.ProductOption;
import com.swkitchen.product.domain.SalesType;
import com.swkitchen.product.domain.ProductSpec;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@RepositoryTest
class ProductImageMappingTest {

    @Autowired
    CategoryRepository categoryRepository;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    ProductOptionRepository optionRepository;

    @Autowired
    ProductSpecRepository specRepository;

    @Autowired
    ProductImageRepository imageRepository;

    @Autowired
    ProductDetailImageRepository detailImageRepository;

    @Autowired
    OptionImageRepository optionImageRepository;

    // 저장한 값을 DB 에서 다시 읽게 비운다
    @Autowired
    EntityManager em;

    @Test
    @DisplayName("제품·상세·옵션 이미지를 저장하고 다시 읽는다")
    void saveAndRead() {
        Category top = Category.create(null, "냉장·냉동", "RF", 1);
        Category fridge = Category.create(top, "업소용 냉장고", "UR", 1);
        Product product = Product.create(fridge, "냉장고", SalesType.NEW, "제조사", "한국", "설명", "RFUR-00001");
        categoryRepository.save(top);
        categoryRepository.save(fridge);
        productRepository.save(product);
        ProductOption option = ProductOption.create(
            product,
            null,
            new Dimensions(900, 600, 800),
            Price.of(10_000, DiscountType.NONE, null),
            null,
            "products/main.jpg");
        optionRepository.save(option);

        ProductImage image = ProductImage.create(product, "products/a.jpg", 1);
        ProductDetailImage detail = ProductDetailImage.create(product, "products/b.jpg", 1);
        OptionImage optionImage = OptionImage.create(option, "products/c.jpg", 2);
        imageRepository.save(image);
        detailImageRepository.save(detail);
        optionImageRepository.save(optionImage);
        productRepository.flush();
        em.clear();

        assertThat(imageRepository.findById(image.getId()).orElseThrow().getProduct().getId()).isEqualTo(product.getId());
        assertThat(detailImageRepository.findById(detail.getId()).orElseThrow().getImageKey()).isEqualTo("products/b.jpg");
        OptionImage saved = optionImageRepository.findById(optionImage.getId()).orElseThrow();
        assertThat(saved.getProductOption().getId()).isEqualTo(option.getId());
        assertThat(saved.getSortOrder()).isEqualTo(2);
    }

    @Test
    @DisplayName("제품의 옵션·사양·이미지와 옵션 이미지를 다시 읽으면 순서대로 나온다")
    void childrenInOrder() {
        Category top = Category.create(null, "냉장·냉동", "RF", 1);
        Category fridge = Category.create(top, "업소용 냉장고", "UR", 1);
        Product product = Product.create(fridge, "냉장고", SalesType.STOCK, "제조사", "한국", null, "RFUR-00001");
        categoryRepository.save(top);
        categoryRepository.save(fridge);
        productRepository.save(product);
        ProductOption first = option(product, 900);
        ProductOption second = option(product, 1200);
        optionRepository.save(first);
        optionRepository.save(second);
        specRepository.save(ProductSpec.create(product, "전압", "220V", 2));
        specRepository.save(ProductSpec.create(product, "소비전력", "1300W", 1));
        imageRepository.save(ProductImage.create(product, "products/b.jpg", 2));
        imageRepository.save(ProductImage.create(product, "products/a.jpg", 1));
        detailImageRepository.save(ProductDetailImage.create(product, "products/d.jpg", 1));
        optionImageRepository.save(OptionImage.create(second, "products/f.jpg", 2));
        optionImageRepository.save(OptionImage.create(second, "products/e.jpg", 1));
        productRepository.flush();
        em.clear();

        Product saved = productRepository.findById(product.getId()).orElseThrow();

        assertThat(saved.getOptions()).extracting(ProductOption::getOptionNo).containsExactly(1, 2);
        assertThat(saved.getSpecs()).extracting(ProductSpec::getName).containsExactly("소비전력", "전압");
        assertThat(saved.getImages()).extracting(ProductImage::getImageKey).containsExactly("products/a.jpg", "products/b.jpg");
        assertThat(saved.getDetailImages()).extracting(ProductDetailImage::getImageKey).containsExactly("products/d.jpg");
        assertThat(saved.getOptions().get(0).getImages()).isEmpty();
        assertThat(saved.getOptions().get(1).getImages())
            .extracting(OptionImage::getImageKey).containsExactly("products/e.jpg", "products/f.jpg");
    }

    private static ProductOption option(Product product, int widthMm) {
        return ProductOption.create(
            product,
            null,
            new Dimensions(widthMm, 600, 800),
            Price.of(10_000, DiscountType.NONE, null),
            1,
            "products/main.jpg");
    }
}
