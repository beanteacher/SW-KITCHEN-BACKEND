package com.swkitchen.product.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.swkitchen.common.validation.StorageKey;
import com.swkitchen.product.domain.DiscountType;
import com.swkitchen.product.domain.Material;
import com.swkitchen.product.domain.SalesType;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class ProductSaveRequestValidationTest {

    static final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
    static final ObjectMapper JSON = new ObjectMapper();
    static final String KEY = "products/0a4e5c1e-1111-4222-8333-944455556666.jpg";

    @Test
    @DisplayName("올바른 요청은 오류가 없다")
    void valid() {
        assertThat(errors(request(SalesType.NEW, List.of(option(1200, null), option(1500, null)), specs("소비전력"))))
            .isEmpty();
    }

    @Test
    @DisplayName("옵션 칸이 비면 그 옵션 경로로 오류가 난다")
    void emptyOptionField() {
        ProductDto.OptionRequest noImage = new ProductDto.OptionRequest(null, null, null, 1200, 600, 800, 10_000,
            DiscountType.NONE, null, null, null, List.of());

        assertThat(errors(request(SalesType.NEW, List.of(option(1500, null), noImage), List.of())))
            .containsOnlyKeys("options[1].mainImageKey");
    }

    @Test
    @DisplayName("옵션이 없거나 100개면 거부한다")
    void optionCount() {
        List<ProductDto.OptionRequest> hundred = IntStream.rangeClosed(1, 100)
            .mapToObj(i -> option(i, null)).toList();

        assertThat(errors(request(SalesType.NEW, List.of(), List.of()))).containsOnlyKeys("options");
        assertThat(errors(request(SalesType.NEW, hundred, List.of()))).containsOnlyKeys("options");
    }

    @Test
    @DisplayName("이미지 키는 products/UUID.확장자 형식만 받는다")
    void imageKeyFormat() {
        ProductDto.OptionRequest badKey = new ProductDto.OptionRequest(null, null, null, 1200, 600, 800, 10_000,
            DiscountType.NONE, null, null, "../etc/passwd", List.of("products/abc.gif"));

        assertThat(errors(request(SalesType.NEW, List.of(badKey), List.of())))
            .containsOnlyKeys("options[0].mainImageKey", "options[0].imageKeys[0]");
    }

    @Test
    @DisplayName("정률 0·100, 정상가와 같은 정액은 거부한다")
    void discountRange() {
        List<ProductDto.OptionRequest> options = List.of(
            discounted(1, DiscountType.RATE, 0),
            discounted(2, DiscountType.RATE, 100),
            discounted(3, DiscountType.AMOUNT, 10_000),
            discounted(4, DiscountType.RATE, 17),
            discounted(5, DiscountType.AMOUNT, 9_999));

        assertThat(errors(request(SalesType.NEW, options, List.of()))).containsOnlyKeys(
            "options[0].discountValue", "options[1].discountValue", "options[2].discountValue");
    }

    @Test
    @DisplayName("재고품·중고품은 옵션마다 재고가 필요하고, 신제품은 재고가 없어도 된다")
    void stockBySalesType() {
        List<ProductDto.OptionRequest> options = List.of(option(1200, 3), option(1500, null));

        assertThat(errors(request(SalesType.STOCK, options, List.of()))).containsOnlyKeys("options[1].stockQty");
        assertThat(errors(request(SalesType.USED, options, List.of()))).containsOnlyKeys("options[1].stockQty");
        assertThat(errors(request(SalesType.NEW, options, List.of()))).isEmpty();
    }

    @Test
    @DisplayName("수정에서 기존 옵션을 가리키면 version 이 필요하다")
    void versionForExistingOption() {
        ProductDto.OptionRequest noVersion = new ProductDto.OptionRequest(7L, null, null, 1200, 600, 800, 10_000,
            DiscountType.NONE, null, null, KEY, List.of());

        assertThat(errors(request(SalesType.NEW, List.of(noVersion), List.of())))
            .containsOnlyKeys("options[0].version");
    }

    @Test
    @DisplayName("글자 수·줄 수·장 수·치수·가격·재고 끝값은 오류가 없다")
    void boundary() throws Exception {
        String options = IntStream.rangeClosed(1, 99)
            .mapToObj(i -> option().put("widthMm", i).toString())
            .collect(Collectors.joining(",", "[", "]"));
        String specs = IntStream.rangeClosed(1, 30)
            .mapToObj(i -> "{\"name\":\"%s\",\"value\":\"%s\"}".formatted(i + "가".repeat(28), "가".repeat(100)))
            .collect(Collectors.joining(",", "[", "]"));
        ObjectNode edge = option()
            .put("modelName", "가".repeat(50))
            .put("widthMm", 20_000)
            .put("depthMm", 1)
            .put("heightMm", 20_000)
            .put("listPrice", 999_999_999)
            .put("stockQty", 99_999);
        edge.set("imageKeys", keys(10));
        ObjectNode body = base();
        body.put("name", "가".repeat(100)).put("manufacturer", "가".repeat(50)).put("origin", "가".repeat(30))
            .put("description", "가".repeat(5000));
        body.set("specs", JSON.readTree(specs));
        body.set("imageKeys", keys(10));
        body.set("detailImageKeys", keys(20));

        assertThat(messages(body)).isEmpty();
        body.set("options", JSON.readTree(options));
        assertThat(messages(body)).isEmpty();
        body.set("options", JSON.createArrayNode().add(edge));
        assertThat(messages(body)).isEmpty();
    }

    @ParameterizedTest(name = "{0} = {1}")
    @MethodSource("saveCases")
    @DisplayName("제품 칸이 틀리면 그 칸에 그 문구로 오류가 난다")
    void saveField(String field, String json, String message) throws Exception {
        ObjectNode body = base();
        body.set(field.replaceAll("[\\[.].*", ""), JSON.readTree(json));

        assertThat(messages(body)).containsEntry(field, List.of(message));
    }

    static Stream<Arguments> saveCases() {
        String specs31 = IntStream.rangeClosed(1, 31)
            .mapToObj(i -> "{\"name\":\"사양%d\",\"value\":\"값\"}".formatted(i))
            .collect(Collectors.joining(",", "[", "]"));
        return Stream.of(
            Arguments.of("categoryId", "null", "분류를 골라 주세요."),
            Arguments.of("name", "\" \"", "제품명을 입력해 주세요."),
            Arguments.of("name", text(101), "제품명은 100자 이하입니다."),
            Arguments.of("salesType", "null", "판매 구분을 골라 주세요."),
            Arguments.of("manufacturer", "\" \"", "제조사를 입력해 주세요."),
            Arguments.of("manufacturer", text(51), "제조사는 50자 이하입니다."),
            Arguments.of("origin", "\" \"", "원산지를 입력해 주세요."),
            Arguments.of("origin", text(31), "원산지는 30자 이하입니다."),
            Arguments.of("description", text(5001), "설명은 5,000자 이하입니다."),
            Arguments.of("materials[0]", "[null]", "재질을 골라 주세요."),
            Arguments.of("specs", specs31, "사양은 30줄까지입니다."),
            Arguments.of("specs[0]", "[null]", "사양이 비었습니다."),
            Arguments.of("specs[0].name", "[{\"name\":\" \",\"value\":\"값\"}]", "사양 이름을 입력해 주세요."),
            Arguments.of("specs[0].name", "[{\"name\":%s,\"value\":\"값\"}]".formatted(text(31)), "사양 이름은 30자 이하입니다."),
            Arguments.of("specs[0].value", "[{\"name\":\"사양\",\"value\":\" \"}]", "사양 값을 입력해 주세요."),
            Arguments.of("specs[0].value", "[{\"name\":\"사양\",\"value\":%s}]".formatted(text(101)), "사양 값은 100자 이하입니다."),
            Arguments.of("imageKeys", keys(11).toString(), "추가 이미지는 10장까지입니다."),
            Arguments.of("imageKeys[0]", "[null]", StorageKey.IMAGE_MESSAGE),
            Arguments.of("imageKeys[0]", "[\"products/a.exe\"]", StorageKey.IMAGE_MESSAGE),
            Arguments.of("detailImageKeys", keys(21).toString(), "상세 이미지는 20장까지입니다."),
            Arguments.of("detailImageKeys[0]", "[null]", StorageKey.IMAGE_MESSAGE),
            Arguments.of("detailImageKeys[0]", "[\"products/a.exe\"]", StorageKey.IMAGE_MESSAGE),
            Arguments.of("options", "[]", "옵션을 1개 이상 넣어 주세요."),
            Arguments.of("options", "null", "옵션을 1개 이상 넣어 주세요."),
            Arguments.of("options[0]", "[null]", "옵션이 비었습니다."));
    }

    @ParameterizedTest(name = "{0} = {1}")
    @MethodSource("optionCases")
    @DisplayName("옵션 칸이 틀리면 그 옵션 칸에 그 문구로 오류가 난다")
    void optionField(String field, String json, String message) throws Exception {
        ObjectNode option = option();
        option.set(field, JSON.readTree(json));
        ObjectNode body = base();
        body.set("options", JSON.createArrayNode().add(option));

        assertThat(messages(body)).containsEntry("options[0]." + field, List.of(message));
    }

    static Stream<Arguments> optionCases() {
        return Stream.of(
            Arguments.of("modelName", text(51), "모델명은 50자 이하입니다."),
            Arguments.of("widthMm", "null", "가로를 입력해 주세요."),
            Arguments.of("widthMm", "0", "가로는 1~20,000mm 입니다."),
            Arguments.of("widthMm", "20001", "가로는 1~20,000mm 입니다."),
            Arguments.of("depthMm", "null", "세로를 입력해 주세요."),
            Arguments.of("depthMm", "20001", "세로는 1~20,000mm 입니다."),
            Arguments.of("heightMm", "null", "높이를 입력해 주세요."),
            Arguments.of("heightMm", "0", "높이는 1~20,000mm 입니다."),
            Arguments.of("listPrice", "null", "정상가를 입력해 주세요."),
            Arguments.of("listPrice", "0", "정상가는 1~999,999,999원입니다."),
            Arguments.of("listPrice", "1000000000", "정상가는 1~999,999,999원입니다."),
            Arguments.of("discountType", "null", "할인 방식을 골라 주세요."),
            Arguments.of("stockQty", "100000", "재고는 0~99,999개입니다."),
            Arguments.of("mainImageKey", "null", "대표 이미지를 올려 주세요."),
            Arguments.of("mainImageKey", "\"../etc/passwd\"", StorageKey.IMAGE_MESSAGE),
            Arguments.of("imageKeys", keys(11).toString(), "옵션 추가 이미지는 10장까지입니다."));
    }

    @Test
    @DisplayName("옵션이 100개면 99개까지라는 문구로 거부한다")
    void optionCountMessage() throws Exception {
        String hundred = IntStream.rangeClosed(1, 100)
            .mapToObj(i -> option().put("widthMm", i).toString())
            .collect(Collectors.joining(",", "[", "]"));
        ObjectNode body = base();
        body.set("options", JSON.readTree(hundred));

        assertThat(messages(body)).containsEntry("options", List.of("옵션은 99개까지입니다."));
    }

    // 같은 칸에 문구가 여럿일 수 있어 목록으로 모은다
    private static Map<String, List<String>> messages(ObjectNode body) throws Exception {
        ProductDto.SaveRequest request = JSON.treeToValue(body, ProductDto.SaveRequest.class);
        return validator.validate(request).stream()
            .collect(Collectors.groupingBy(v -> v.getPropertyPath().toString().replace(".<list element>", ""),
                Collectors.mapping(ConstraintViolation::getMessage, Collectors.toList())));
    }

    private static ObjectNode base() throws Exception {
        ObjectNode body = (ObjectNode) JSON.readTree("""
            {
              "categoryId": 12, "name": "업소용 냉장고", "salesType": "NEW", "manufacturer": "우성", "origin": "국산",
              "materials": ["STAINLESS"], "specs": [{"name": "소비전력", "value": "값"}],
              "imageKeys": ["%s"], "detailImageKeys": []
            }
            """.formatted(KEY));
        body.set("options", JSON.createArrayNode().add(option()));
        return body;
    }

    private static ObjectNode option() {
        ObjectNode option = JSON.createObjectNode()
            .put("widthMm", 1200)
            .put("depthMm", 600)
            .put("heightMm", 800)
            .put("listPrice", 10_000)
            .put("discountType", "NONE")
            .put("mainImageKey", KEY);
        option.set("imageKeys", JSON.createArrayNode());
        return option;
    }

    private static ArrayNode keys(int count) {
        ArrayNode keys = JSON.createArrayNode();
        IntStream.range(0, count).forEach(i -> keys.add(KEY));
        return keys;
    }

    private static String text(int length) {
        return "\"" + "가".repeat(length) + "\"";
    }

    // 응답의 field 와 같게 맞춘다. Spring 은 목록 원소 표시(.<list element>)를 빼고 경로를 만든다
    private static Map<String, String> errors(ProductDto.SaveRequest request) {
        return validator.validate(request).stream()
            .collect(Collectors.toMap(v -> v.getPropertyPath().toString().replace(".<list element>", ""),
                ConstraintViolation::getMessage));
    }

    private static ProductDto.SaveRequest request(SalesType salesType, List<ProductDto.OptionRequest> options,
            List<ProductDto.SpecRequest> specs) {
        return new ProductDto.SaveRequest(12L, "업소용 냉장고", salesType, "우성", "국산", null,
            List.of(Material.STAINLESS), specs, List.of(KEY), List.of(), options);
    }

    private static ProductDto.OptionRequest option(int widthMm, Integer stockQty) {
        return new ProductDto.OptionRequest(null, null, null, widthMm, 600, 800, 10_000, DiscountType.NONE, null,
            stockQty, KEY, List.of());
    }

    private static ProductDto.OptionRequest discounted(int widthMm, DiscountType type, int value) {
        return new ProductDto.OptionRequest(null, null, null, widthMm, 600, 800, 10_000, type, value, null, KEY,
            List.of());
    }

    private static List<ProductDto.SpecRequest> specs(String... names) {
        return Arrays.stream(names).map(name -> new ProductDto.SpecRequest(name, "값")).toList();
    }
}
