package com.swkitchen.common.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/** 기능을 만들 때 그 기능의 코드를 여기에 추가한다. */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "입력값을 확인해 주세요."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
    LOGIN_FAILED(HttpStatus.UNAUTHORIZED, "아이디 또는 비밀번호가 맞지 않습니다."),
    // 401 이면 화면이 로그인 만료로 보고 토큰을 새로 받으러 가므로 400 으로 둔다
    PASSWORD_MISMATCH(HttpStatus.BAD_REQUEST, "현재 비밀번호가 맞지 않습니다."),
    CAPTCHA_REQUIRED(HttpStatus.BAD_REQUEST, "보안문자를 확인해 주세요."),
    LOGIN_RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "로그인 시도가 너무 많습니다. 10분 뒤에 다시 시도해 주세요."),
    // 비밀번호가 맞을 때만 알린다
    ACCOUNT_SUSPENDED(HttpStatus.FORBIDDEN, "정지된 계정입니다. 관리자에게 문의해 주세요."),
    // 업체 결과가 완료가 아님, 10분 지남, 이미 쓴 건
    IDENTITY_VERIFICATION_FAILED(HttpStatus.BAD_REQUEST, "본인확인을 마치지 못했습니다. 다시 시도해 주세요."),
    // 401 이면 화면이 토큰을 새로 받으러 가므로 400 으로 둔다
    IDENTITY_VERIFICATION_REQUIRED(HttpStatus.BAD_REQUEST, "본인확인 시간이 지났습니다. 다시 본인확인해 주세요."),
    UNDER_AGE(HttpStatus.BAD_REQUEST, "만 14세 미만은 가입할 수 없습니다."),
    // 같은 사람(CI)의 고객 계정이 이미 있다. 화면이 본인확인 결과로 미리 안내하므로 동시에 두 번 가입할 때만 난다
    ACCOUNT_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 가입한 계정이 있습니다."),
    ACCOUNT_NOT_FOUND(HttpStatus.NOT_FOUND, "가입한 계정이 없습니다."),
    // 비밀번호 재설정에서 입력한 아이디가 본인확인한 사람의 계정이 아님, 휴대폰 번호 변경의 본인확인이 다른 사람
    IDENTITY_MISMATCH(HttpStatus.CONFLICT, "본인확인한 분의 계정이 아닙니다."),
    NO_PASSWORD_ACCOUNT(HttpStatus.CONFLICT, "카카오·네이버로 가입한 계정은 비밀번호가 없습니다."),
    // 소셜로만 가입한 계정이 소셜 로그인을 다시 하지 않고 탈퇴
    REAUTH_REQUIRED(HttpStatus.BAD_REQUEST, "탈퇴하려면 가입한 소셜 계정으로 다시 로그인해 주세요."),
    SOCIAL_SIGNUP_EXPIRED(HttpStatus.BAD_REQUEST, "시간이 지났습니다. 카카오·네이버 로그인부터 다시 해 주세요."),
    SOCIAL_ALREADY_LINKED(HttpStatus.CONFLICT, "이 계정에는 이미 다른 소셜 계정이 연결되어 있습니다."),
    USER_ID_DUPLICATE(HttpStatus.CONFLICT, "이미 쓰고 있는 아이디입니다."),
    STAFF_NOT_FOUND(HttpStatus.NOT_FOUND, "직원 계정을 찾을 수 없습니다."),
    SELF_CHANGE_NOT_ALLOWED(HttpStatus.CONFLICT, "자기 계정은 정지하거나 역할을 바꿀 수 없습니다."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "권한이 없습니다."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 주소를 찾을 수 없습니다."),
    CATEGORY_NOT_FOUND(HttpStatus.NOT_FOUND, "분류를 찾을 수 없습니다."),
    // 분류는 대분류·중분류 두 단계뿐이다
    CATEGORY_NOT_MIDDLE(HttpStatus.BAD_REQUEST, "분류 단계가 맞지 않습니다."),
    CATEGORY_ABBR_DUPLICATE(HttpStatus.CONFLICT, "이미 쓰고 있는 약어입니다."),
    // 약어가 상품 코드 앞부분에 들어가므로 제품이 생긴 뒤에는 못 바꾼다
    // 화면이 연 뒤 다른 사람이 분류를 더하거나 지웠을 때도 난다. 화면은 다시 불러온다
    CATEGORY_ORDER_MISMATCH(HttpStatus.BAD_REQUEST, "분류 목록이 바뀌었습니다. 다시 불러와 주세요."),
    CATEGORY_IN_USE(HttpStatus.CONFLICT, "하위 분류나 제품이 연결된 분류는 삭제할 수 없습니다."),
    CATEGORY_ABBR_LOCKED(HttpStatus.CONFLICT, "제품이 연결된 분류는 약어를 바꿀 수 없습니다."),
    PRODUCT_NOT_FOUND(HttpStatus.NOT_FOUND, "제품을 찾을 수 없습니다."),
    PRODUCT_IN_USE(HttpStatus.CONFLICT, "잡아 둔 수량이 있거나 주문·견적에 쓰인 제품은 삭제할 수 없습니다."),
    OPTION_NOT_IN_PRODUCT(HttpStatus.BAD_REQUEST, "이 제품의 옵션이 아닙니다."),
    OPTION_SIZE_DUPLICATE(HttpStatus.BAD_REQUEST, "같은 치수의 옵션이 있습니다."),
    SPEC_NAME_DUPLICATE(HttpStatus.BAD_REQUEST, "같은 이름의 사양이 있습니다."),
    // 지운 옵션 번호도 센다
    OPTION_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "한 제품의 옵션은 99개까지 만들 수 있습니다."),
    OPTION_IN_USE(HttpStatus.CONFLICT, "잡아 둔 수량이 있거나 주문·견적에 쓰인 옵션은 삭제할 수 없습니다."),
    STOCK_BELOW_RESERVED(HttpStatus.CONFLICT, "재고를 잡아 둔 수량보다 적게 바꿀 수 없습니다."),
    SALES_TYPE_CHANGE_NOT_ALLOWED(HttpStatus.CONFLICT, "판매 구분을 이렇게 바꿀 수 없습니다."),
    // 불러온 뒤 다른 담당자나 주문이 옵션을 바꿨다. 화면은 다시 불러온다
    CONCURRENT_MODIFICATION(HttpStatus.CONFLICT, "다른 곳에서 먼저 수정했습니다. 다시 불러와 주세요."),
    // 확장자가 아니라 파일 앞부분으로 형식을 본다
    IMAGE_INVALID_TYPE(HttpStatus.BAD_REQUEST, "JPG·PNG·WEBP 이미지만 올릴 수 있습니다."),
    IMAGE_TOO_LARGE(HttpStatus.BAD_REQUEST, "이미지는 10MB 까지 올릴 수 있습니다."),
    FILE_INVALID_TYPE(HttpStatus.BAD_REQUEST, "JPG·PNG·WEBP 사진과 PDF 만 올릴 수 있습니다."),
    FILE_TOO_LARGE(HttpStatus.BAD_REQUEST, "파일은 20MB 까지 올릴 수 있습니다."),
    // 요청서에 넣은 첨부 키가 저장소에 없거나 다른 계정이 올린 것이다
    FILE_NOT_FOUND(HttpStatus.BAD_REQUEST, "첨부 파일을 다시 올려 주세요."),
    // 다른 고객의 견적도 같은 답을 줘서 있는지 알리지 않는다
    ESTIMATE_NOT_FOUND(HttpStatus.NOT_FOUND, "견적을 찾을 수 없습니다."),
    // 고객이 고치면서 뺀 첨부를 예전 주소로 열 때도 난다
    ESTIMATE_FILE_NOT_FOUND(HttpStatus.NOT_FOUND, "첨부 파일을 찾을 수 없습니다."),
    // 고객이 요청서를 고치는 사이 담당자가 맡았을 때도 난다
    ESTIMATE_ALREADY_ASSIGNED(HttpStatus.CONFLICT, "담당자가 확인을 시작해 고칠 수 없습니다. 담당자에게 연락해 주세요."),
    ESTIMATE_NOT_EDITABLE(HttpStatus.CONFLICT, "지금 상태에서는 할 수 없습니다."),
    // 수정 화면을 연 뒤 다른 곳에서 먼저 저장했다. 화면은 다시 불러온다
    // 관리자는 해당 없다
    ESTIMATE_NOT_ASSIGNED_TO_ME(HttpStatus.FORBIDDEN, "다른 담당자가 맡은 견적입니다."),
    ESTIMATE_MODIFIED(HttpStatus.CONFLICT, "다른 곳에서 먼저 수정했습니다. 다시 불러와 주세요."),
    // errors 에 모자란 품목 줄과 이 견적이 가질 수 있는 수량을 담는다
    ESTIMATE_STOCK_SHORT(HttpStatus.CONFLICT, "남은 수량이 모자란 품목이 있습니다."),
    ESTIMATE_ITEM_NOT_IN_ESTIMATE(HttpStatus.BAD_REQUEST, "이 견적서의 품목이 아닙니다."),
    // 품목을 넣는 사이 제품 옵션이 지워졌다
    OPTION_NOT_FOUND(HttpStatus.BAD_REQUEST, "제품 옵션을 찾을 수 없습니다. 다시 골라 주세요."),
    // 담당자·관리자 계정은 장바구니를 쓰지 않는다
    CART_STAFF_NOT_ALLOWED(HttpStatus.FORBIDDEN, "직원 계정은 장바구니를 쓸 수 없습니다."),
    // errors 의 quantity 에 "남은 수량 2" 또는 "99개까지 담을 수 있습니다" 를 담는다
    CART_QTY_EXCEEDED(HttpStatus.CONFLICT, "담을 수 있는 수량을 넘었습니다."),
    // 다른 창에서 그 사이 뺐다
    CART_ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "장바구니에 없는 상품입니다."),
    // 다른 고객의 배송지도 같은 답을 줘서 있는지 알리지 않는다
    ADDRESS_NOT_FOUND(HttpStatus.NOT_FOUND, "배송지를 찾을 수 없습니다."),
    ADDRESS_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "배송지는 20개까지 저장할 수 있습니다."),
    // 고른 옵션이 장바구니에 하나도 없다 (다른 창에서 이미 주문함)
    ORDER_CART_EMPTY(HttpStatus.BAD_REQUEST, "주문할 상품이 장바구니에 없습니다. 장바구니를 다시 확인해 주세요."),
    // errors 에 구매할 수 없게 된 품목 줄(optionIds[i])과 제품명을 담는다
    ORDER_ITEM_UNAVAILABLE(HttpStatus.CONFLICT, "구매할 수 없는 상품이 있습니다."),
    // 화면이 보여 준 합계와 지금 판매가로 계산한 합계가 다르다. 화면은 장바구니를 다시 불러온다
    ORDER_AMOUNT_CHANGED(HttpStatus.CONFLICT, "주문서를 연 뒤 상품 가격이 바뀌었습니다. 장바구니에서 바뀐 금액을 확인하고 다시 주문해 주세요."),
    // errors 에 모자란 품목 줄(optionIds[i])과 "남은 수량 1" 을 담는다
    ORDER_STOCK_SHORT(HttpStatus.CONFLICT, "남은 수량이 모자란 상품이 있습니다."),
    // 다른 고객의 주문이나 보이지 않는 결제 시도도 같은 답을 줘서 있는지 알리지 않는다
    ORDER_NOT_FOUND(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다."),
    // 결제 창에서 취소했거나 결제가 실패했다. 주문은 그대로이고 결제 마감이 지나면 정리된다
    PAYMENT_NOT_COMPLETED(HttpStatus.BAD_REQUEST, "결제가 끝나지 않았습니다."),
    // 업체의 결제 금액이 주문 금액과 달라 결제를 취소했다
    PAYMENT_AMOUNT_MISMATCH(HttpStatus.CONFLICT, "결제 금액이 주문 금액과 달라 결제를 취소했습니다. 다시 주문해 주세요."),
    // 결제 마감이 지난 뒤 결제가 들어와 취소했다
    ORDER_PAYMENT_EXPIRED(HttpStatus.CONFLICT, "결제 시간이 지나 취소했습니다. 다시 주문해 주세요."),
    // 업체를 부르지 못했다. 주문은 바뀌지 않는다
    PAYMENT_GATEWAY_ERROR(HttpStatus.BAD_GATEWAY, "결제 확인이 늦어지고 있습니다. 잠시 뒤 주문 내역에서 확인해 주세요."),
    // 견적 완료가 아닌 견적, 또는 이미 입금을 기다리는 주문이 있는 견적의 [결제하기]
    ESTIMATE_NOT_PAYABLE(HttpStatus.CONFLICT, "지금은 결제할 수 없는 견적입니다."),
    // 견적서에 주문제작품이 있는데 취소·반품 제한에 동의하지 않았다
    CUSTOM_AGREEMENT_REQUIRED(HttpStatus.BAD_REQUEST, "주문제작품 안내에 동의해 주세요."),
    // 고객이 결제 창을 열었거나 입금을 기다리는 견적은 담당자가 견적서를 고칠 수 없다
    ESTIMATE_PAYMENT_IN_PROGRESS(HttpStatus.CONFLICT, "고객이 결제 중인 견적이라 고칠 수 없습니다."),
    // 고객: 배송 준비가 끝났거나 결제한 주문제작품이 있는 주문. 직원: 배송 완료·이미 취소
    ORDER_NOT_CANCELABLE(HttpStatus.CONFLICT, "지금은 주문을 취소할 수 없습니다."),
    // 계좌 입금으로 낸 돈은 고객 계좌로 돌려준다
    REFUND_ACCOUNT_REQUIRED(HttpStatus.BAD_REQUEST, "환불받을 계좌를 입력해 주세요."),
    // 화면을 연 뒤 다른 직원·고객·정리 작업이 주문을 먼저 바꿨다
    ORDER_MODIFIED(HttpStatus.CONFLICT, "주문 상태가 바뀌었습니다. 다시 불러와 주세요."),
    // 지금 상태에서 할 수 없는 배송 처리 (결제 완료가 아닌데 배송 준비 완료, 직접 배달인데 운송장 등록, 견적 주문을 택배로 등)
    ORDER_STATUS_CHANGE_NOT_ALLOWED(HttpStatus.CONFLICT, "이 화면을 연 뒤 다른 사람이 주문 상태를 바꿨습니다. 아무것도 바꾸지 않았습니다."),
    // 배송 완료가 아니거나 신청 기간이 지났다. 품목 문제(단순 변심 기간·주문제작품·수량 초과)면 errors 에 items[i].quantity 와 문구를 담는다
    CLAIM_NOT_ALLOWED(HttpStatus.CONFLICT, "지금은 반품·교환을 신청할 수 없습니다. 상품에 문제가 있으면 고객센터로 연락해 주세요."),
    // 배송 완료 전 주문(입금 대기~배송 중)이나 처리 중인 반품·교환 신청이 있다
    WITHDRAW_ORDER_IN_PROGRESS(HttpStatus.CONFLICT, "진행 중인 주문이 있어 탈퇴할 수 없습니다. 주문이 배송 완료되고 반품·교환 처리가 끝난 뒤 다시 시도해 주세요."),
    CLAIM_NOT_FOUND(HttpStatus.NOT_FOUND, "반품·교환 신청을 찾을 수 없습니다."),
    CLAIM_RECEIVED_ON_INVALID(HttpStatus.BAD_REQUEST, "도착일은 신청일부터 오늘까지 고를 수 있습니다."),
    // 다른 직원이 먼저 승인·거절했다. 화면은 목록을 새로 불러온다
    CLAIM_ALREADY_PROCESSED(HttpStatus.CONFLICT, "다른 사람이 먼저 처리한 신청입니다."),
    // 교환할 재고품·중고품의 보이는 수량이 신청 수량보다 적다
    CLAIM_STOCK_SHORT(HttpStatus.CONFLICT, "남은 수량이 모자라 교환을 승인할 수 없습니다. 거절하고 고객에게 반품을 안내해 주세요."),
    // 다른 고객의 문의나 탈퇴로 지워진 문의도 같은 답을 줘서 있는지 알리지 않는다
    INQUIRY_NOT_FOUND(HttpStatus.NOT_FOUND, "문의를 찾을 수 없습니다."),
    // 두 직원이 동시에 답하면 늦은 쪽. 화면은 저장된 답변을 다시 읽는다
    INQUIRY_ALREADY_ANSWERED(HttpStatus.CONFLICT, "다른 직원이 이미 답변했습니다."),
    // 고객에게는 숨긴 공지도 같은 답을 준다
    NOTICE_NOT_FOUND(HttpStatus.NOT_FOUND, "공지사항을 찾을 수 없습니다."),
    FAQ_NOT_FOUND(HttpStatus.NOT_FOUND, "자주 묻는 질문을 찾을 수 없습니다."),
    // 보관 기한이 지난 기록도 같다
    DISPUTE_RECORD_NOT_FOUND(HttpStatus.NOT_FOUND, "분쟁 기록을 찾을 수 없습니다."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 요청 방식입니다."),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "지원하지 않는 요청 형식입니다."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.");

    private final HttpStatus status;
    private final String message;
}
