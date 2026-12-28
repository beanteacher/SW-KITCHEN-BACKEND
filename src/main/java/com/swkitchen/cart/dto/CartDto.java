package com.swkitchen.cart.dto;

import com.swkitchen.cart.domain.CartItem;
import com.swkitchen.product.domain.Product;
import com.swkitchen.product.domain.ProductOption;
import com.swkitchen.product.domain.SalesType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.function.UnaryOperator;

public class CartDto {

    // ── API 요청·응답 ──

    public record AddRequest(
            @NotNull Long productOptionId,
            @NotNull @Min(1) @Max(ProductOption.MAX_ORDER_QTY) Integer quantity) {
    }

    public record QuantityRequest(@NotNull @Min(1) @Max(ProductOption.MAX_ORDER_QTY) Integer quantity) {
    }

    /** 가격은 담은 때가 아니라 지금 판매가다. 화면은 체크한 줄로 상품 금액·할인 금액·총 구매 금액을 계산한다 */
    public record ItemResponse(
            Long productOptionId,
            Long productId,
            String productName,
            String manufacturer,
            SalesType salesType,
            String spec,
            String imageUrl,
            int listPrice,
            int salePrice,
            int quantity,
            int maxQty,
            boolean purchasable) {

        public static ItemResponse of(CartItem item, UnaryOperator<String> imageUrl) {
            ProductOption option = item.getProductOption();
            Product product = option.getProduct();
            int maxQty = option.purchasableQty();
            return new ItemResponse(
                option.getId(),
                product.getId(),
                product.getName(),
                product.getManufacturer(),
                product.getSalesType(),
                option.getDimensions().spec(),
                imageUrl.apply(option.getMainImageKey()),
                option.getPrice().getListPrice(),
                option.getPrice().getSalePrice(),
                item.getQuantity(),
                maxQty,
                maxQty > 0);
        }
    }

    public record Response(List<ItemResponse> items) {

        public static final Response EMPTY = new Response(List.of());
    }

    // ── 서비스 → 컨트롤러 ──

    /** guestKey 는 비회원일 때만 있다. 컨트롤러가 쿠키로 다시 주어 6시간을 새로 센다 */
    public record Result(Response cart, String guestKey) {
    }
}
