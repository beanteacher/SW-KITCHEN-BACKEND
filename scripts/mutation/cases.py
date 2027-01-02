"""조건 변경 목록. python3 scripts/mutation/check.py --list 로 일치 여부를 확인한다."""

from typing import NamedTuple


class Mutation(NamedTuple):
    section: str
    description: str
    file: str
    original: str
    replacement: str
    tests: tuple


CASES = [
    Mutation(
        '제품', '대분류에도 등록됨',
        'product/service/ProductService.java',
        'if (category.isTop()) {',
        'if (false) {',
        ('com.swkitchen.product.*',),
    ),
    Mutation(
        '제품', '등록 때 겹치는 치수·사양을 안 봄',
        'product/service/ProductService.java',
        (
            'checkDuplicates(request);\n'
            '\n'
            '        // 2.'
        ),
        (
            '\n'
            '        // 2.'
        ),
        ('com.swkitchen.product.*',),
    ),
    Mutation(
        '제품', '사양 이름 앞뒤 공백을 다르게 봄',
        'product/service/ProductService.java',
        'specs.get(i).name().strip()',
        'specs.get(i).name()',
        ('com.swkitchen.product.*',),
    ),
    Mutation(
        '제품', '신제품에 재고가 저장됨',
        'product/service/ProductService.java',
        'salesType == SalesType.NEW ? null : req.stockQty()',
        'req.stockQty()',
        ('com.swkitchen.product.*',),
    ),
    Mutation(
        '제품', '다른 사람이 먼저 고친 옵션을 덮어씀',
        'product/service/ProductService.java',
        'if (option.getVersion() != req.version()) {',
        'if (false) {',
        ('com.swkitchen.product.*',),
    ),
    Mutation(
        '제품', '같은 옵션을 두 번 보내도 받음',
        'product/service/ProductService.java',
        'option == null || kept.put(req.id(), option) != null',
        'option == null || (kept.put(req.id(), option) == null && false)',
        ('com.swkitchen.product.*',),
    ),
    Mutation(
        '제품', '견적에 쓰인 제품·옵션이 지워짐',
        'product/service/ProductService.java',
        ' || estimateItemRepository.existsByProductOptionIdIn(ids)',
        '',
        ('com.swkitchen.product.*',),
    ),
    Mutation(
        '제품', '주문에 쓰인 제품·옵션이 지워짐',
        'product/service/ProductService.java',
        'orderItemRepository.existsByProductOptionIdIn(ids) || ',
        '',
        ('com.swkitchen.product.*',),
    ),
    Mutation(
        '제품', '옵션 번호 99번을 못 씀',
        'product/service/ProductService.java',
        '+ newCount > MAX_OPTION_NO',
        '+ newCount >= MAX_OPTION_NO',
        ('com.swkitchen.product.*',),
    ),
    Mutation(
        '제품', '중고품을 다른 구분으로 바꿈',
        'product/service/ProductService.java',
        'if (from == to) {',
        'if (from == to || from == SalesType.USED) {',
        ('com.swkitchen.product.*',),
    ),
    Mutation(
        '제품', '신제품을 중고품으로 바꿈',
        'product/service/ProductService.java',
        'if (from == SalesType.NEW && to == SalesType.STOCK) {',
        'if (from == SalesType.NEW) {',
        ('com.swkitchen.product.*',),
    ),
    Mutation(
        '제품', '이미지·사양 순서가 거꾸로 저장됨',
        'product/service/ProductService.java',
        'create.apply(items.get(i), i + 1)',
        'create.apply(items.get(i), items.size() - i)',
        ('com.swkitchen.product.*',),
    ),
    Mutation(
        '제품', '중고품은 재고 없이 등록됨',
        'product/dto/ValidProductSave.java',
        'request.salesType() != SalesType.NEW',
        'request.salesType() == SalesType.STOCK',
        ('com.swkitchen.product.*',),
    ),
    Mutation(
        '제품', '정상가와 같은 할인 금액을 받음',
        'product/dto/ValidProductSave.java',
        'value >= option.listPrice()',
        'value > option.listPrice()',
        ('com.swkitchen.product.*',),
    ),
    Mutation(
        '견적', '남의 견적서를 완료함',
        'estimate/service/EstimateService.java',
        (
            'checkVisible(staffId, estimateRequest);\n'
            '        if (estimateRequest.getStatus()'
        ),
        'if (estimateRequest.getStatus()',
        ('com.swkitchen.estimate.*', '*EstimateOrderControllerTest'),
    ),
    Mutation(
        '견적', '주문 완료된 견적서를 고침',
        'estimate/service/EstimateService.java',
        (
            'estimateRequest.getStatus() != EstimateStatus.ASSIGNED && estimateRequest.getStatus() != EstimateStatus.QUOTED) {\n'
            '            throw new AppException(ErrorCode.ESTIMATE_NOT_EDITABLE);\n'
            '        }\n'
            '        // 고객이 결제하는'
        ),
        (
            'estimateRequest.getStatus() == EstimateStatus.REQUESTED || estimateRequest.getStatus() == EstimateStatus.CANCELED) {\n'
            '            throw new AppException(ErrorCode.ESTIMATE_NOT_EDITABLE);\n'
            '        }\n'
            '        // 고객이 결제하는'
        ),
        ('com.swkitchen.estimate.*', '*EstimateOrderControllerTest'),
    ),
    Mutation(
        '견적', '고객이 결제하는 동안 금액을 바꿈',
        'estimate/service/EstimateService.java',
        'if (orderRepository.existsByEstimateRequestIdAndStatusIn(id, OrderStatus.AWAITING_PAYMENT)) {',
        'if (false) {',
        ('com.swkitchen.estimate.*', '*EstimateOrderControllerTest'),
    ),
    Mutation(
        '견적', '먼저 완료한 견적서를 덮어씀',
        'estimate/service/EstimateService.java',
        'if (!Objects.equals(lastCompletedAt, request.basedOn())) {',
        'if (false) {',
        ('com.swkitchen.estimate.*', '*EstimateOrderControllerTest'),
    ),
    Mutation(
        '견적', '내가 잡아 둔 수량까지 모자란다고 막음',
        'estimate/service/EstimateService.java',
        ' + oldReserved.getOrDefault(optionId, 0);',
        ';',
        ('com.swkitchen.estimate.*', '*EstimateOrderControllerTest'),
    ),
    Mutation(
        '견적', '중고품을 잡아 두지 않음',
        'estimate/service/EstimateService.java',
        'itemType == ItemType.STOCK || itemType == ItemType.USED',
        'itemType == ItemType.STOCK',
        ('com.swkitchen.estimate.*', '*EstimateOrderControllerTest'),
    ),
    Mutation(
        '견적', '같은 품목 번호를 두 번 받음',
        'estimate/service/EstimateService.java',
        'byId.remove(itemId)',
        'byId.get(itemId)',
        ('com.swkitchen.estimate.*', '*EstimateOrderControllerTest'),
    ),
    Mutation(
        '견적', '주문제작품 단가를 고쳐도 합계가 옛 값',
        'estimate/service/EstimateService.java',
        'keptItem.getItemType() == ItemType.CUSTOM && item.isCustom() ? item.unitPrice() : keptItem.getUnitPrice()',
        'keptItem.getUnitPrice()',
        ('com.swkitchen.estimate.*', '*EstimateOrderControllerTest'),
    ),
    Mutation(
        '견적', '주문제작품 이름·규격·단가 수정이 저장 안 됨',
        'estimate/service/EstimateService.java',
        'keptItem.changeCustom(item.itemName(), item.spec(), item.unitPrice());',
        '',
        ('com.swkitchen.estimate.*', '*EstimateOrderControllerTest'),
    ),
    Mutation(
        '견적', '취소해도 잡아 둔 수량이 안 풀림',
        'estimate/service/EstimateService.java',
        (
            'if (estimate != null) {\n'
            '            changeReserved(reservedByOption(estimate.getItems()), Map.of());\n'
            '        }\n'
            '        estimateRequest.cancel'
        ),
        'estimateRequest.cancel',
        ('com.swkitchen.estimate.*', '*EstimateOrderControllerTest'),
    ),
    Mutation(
        '견적', '남의 견적을 취소함',
        'estimate/service/EstimateService.java',
        (
            'checkVisible(staffId, estimateRequest);\n'
            '        cancel('
        ),
        'cancel(',
        ('com.swkitchen.estimate.*', '*EstimateOrderControllerTest'),
    ),
    Mutation(
        '견적', '주문 완료·취소된 견적의 담당자를 바꿈',
        'estimate/service/EstimateService.java',
        (
            'estimateRequest.getStatus() != EstimateStatus.ASSIGNED && estimateRequest.getStatus() != EstimateStatus.QUOTED) {\n'
            '            throw new AppException(ErrorCode.ESTIMATE_NOT_EDITABLE);\n'
            '        }\n'
            '        Account staff = accountRepository.findById'
        ),
        (
            'estimateRequest.getStatus() == EstimateStatus.REQUESTED) {\n'
            '            throw new AppException(ErrorCode.ESTIMATE_NOT_EDITABLE);\n'
            '        }\n'
            '        Account staff = accountRepository.findById'
        ),
        ('com.swkitchen.estimate.*', '*EstimateOrderControllerTest'),
    ),
    Mutation(
        '견적', '견적 완료 뒤 고객이 요청서를 고침',
        'estimate/service/EstimateService.java',
        (
            'case REQUESTED -> {\n'
            '            }\n'
            '            case ASSIGNED, QUOTED ->'
        ),
        (
            'case REQUESTED, QUOTED -> {\n'
            '            }\n'
            '            case ASSIGNED ->'
        ),
        ('com.swkitchen.estimate.*', '*EstimateOrderControllerTest'),
    ),
    Mutation(
        '견적', '주문 완료 뒤 고객이 요청서를 고침',
        'estimate/service/EstimateService.java',
        (
            'case REQUESTED -> {\n'
            '            }\n'
            '            case ASSIGNED, QUOTED -> throw new AppException(ErrorCode.ESTIMATE_ALREADY_ASSIGNED);\n'
            '            case ORDERED, CANCELED ->'
        ),
        (
            'case REQUESTED, ORDERED -> {\n'
            '            }\n'
            '            case ASSIGNED, QUOTED -> throw new AppException(ErrorCode.ESTIMATE_ALREADY_ASSIGNED);\n'
            '            case CANCELED ->'
        ),
        ('com.swkitchen.estimate.*', '*EstimateOrderControllerTest'),
    ),
    Mutation(
        '견적', '남의 첨부를 내 견적에 넣음',
        'estimate/service/EstimateService.java',
        '.filter(found -> customerId.equals(found.ownerId()))',
        '',
        ('com.swkitchen.estimate.*', '*EstimateOrderControllerTest'),
    ),
    Mutation(
        '견적', '맡기 전에 휴대폰 번호가 보임',
        'estimate/service/EstimateService.java',
        ' || request.getStatus() == EstimateStatus.REQUESTED ? null',
        ' ? null',
        ('com.swkitchen.estimate.*', '*EstimateOrderControllerTest'),
    ),
    Mutation(
        '견적', '남의 견적 첨부를 엶',
        'estimate/service/EstimateService.java',
        (
            'checkVisible(staffId, estimateRequest);\n'
            '\n'
            '        return presignedUrl'
        ),
        'return presignedUrl',
        ('com.swkitchen.estimate.*', '*EstimateOrderControllerTest'),
    ),
    Mutation(
        '주문', '다른 상태의 주문이 섞임',
        'order/repository/SalesOrderRepositoryImpl.java',
        'salesOrder.status.eq(request.status())',
        'request.keyword() == null ? salesOrder.status.eq(request.status()) : null',
        ('*AdminOrderControllerTest',),
    ),
    Mutation(
        '주문', '시작일 0시 주문이 빠짐',
        'order/repository/SalesOrderRepositoryImpl.java',
        'createdAt.goe(',
        'createdAt.gt(',
        ('*AdminOrderControllerTest',),
    ),
    Mutation(
        '주문', '끝날 다음 날 0시 주문이 들어감',
        'order/repository/SalesOrderRepositoryImpl.java',
        'createdAt.lt(',
        'createdAt.loe(',
        ('*AdminOrderControllerTest',),
    ),
    Mutation(
        '주문', '주문 번호 일부로도 나옴',
        'order/repository/SalesOrderRepositoryImpl.java',
        'salesOrder.orderNo.eq(keyword)',
        'salesOrder.orderNo.contains(keyword)',
        ('*AdminOrderControllerTest',),
    ),
    Mutation(
        '주문', '% _ 를 글자로 안 봄',
        'order/repository/SalesOrderRepositoryImpl.java',
        'LikePattern.contains(keyword)',
        '"%" + keyword + "%"',
        ('*AdminOrderControllerTest',),
    ),
    Mutation(
        '주문', '페이지를 나누지 않음',
        'order/repository/SalesOrderRepositoryImpl.java',
        (
            '            .offset(pageable.getOffset())\n'
        ),
        '',
        ('*AdminOrderControllerTest',),
    ),
    Mutation(
        '주문', '같은 시각이면 순서가 섞임',
        'order/repository/SalesOrderRepositoryImpl.java',
        'salesOrder.createdAt.desc(), salesOrder.id.desc()',
        'salesOrder.createdAt.desc(), salesOrder.id.asc()',
        ('*AdminOrderControllerTest',),
    ),
    Mutation(
        '주문', '전체 건수에 조건 없음',
        'order/repository/SalesOrderRepositoryImpl.java',
        (
            '.from(salesOrder)\n'
            '            .where(conditions)\n'
            '            .fetchOne()'
        ),
        (
            '.from(salesOrder)\n'
            '            .fetchOne()'
        ),
        ('*AdminOrderControllerTest',),
    ),
    Mutation(
        '주문', '환불 대기(계좌 번호)가 로그인 없이 열림',
        'common/security/SecurityConfig.java',
        '.requestMatchers("/api/v1/admin/order/**", "/api/v1/admin/order",',
        (
            '.requestMatchers("/api/v1/admin/order/refund/**", "/api/v1/admin/order/refund").permitAll()\n'
            '                .requestMatchers("/api/v1/admin/order/**", "/api/v1/admin/order",'
        ),
        ('*AdminOrderControllerTest',),
    ),
    Mutation(
        '주문', '환불 대기가 고객에게 열림',
        'common/security/SecurityConfig.java',
        '.requestMatchers("/api/v1/admin/order/**", "/api/v1/admin/order",',
        (
            '.requestMatchers("/api/v1/admin/order/refund/**", "/api/v1/admin/order/refund").authenticated()\n'
            '                .requestMatchers("/api/v1/admin/order/**", "/api/v1/admin/order",'
        ),
        ('*AdminOrderControllerTest',),
    ),
    Mutation(
        '주문', '환불 대기 페이지를 나누지 않음',
        'order/service/AdminOrderService.java',
        'RefundStatus.PENDING, pageable)',
        'RefundStatus.PENDING, org.springframework.data.domain.PageRequest.of(0, pageable.getPageSize()))',
        ('*AdminOrderControllerTest',),
    ),
    Mutation(
        '주문', '반품·교환이 고객에게 열림',
        'common/security/SecurityConfig.java',
        '.requestMatchers("/api/v1/admin/order/**", "/api/v1/admin/order",',
        (
            '.requestMatchers("/api/v1/admin/order-claim/**", "/api/v1/admin/order-claim").authenticated()\n'
            '                .requestMatchers("/api/v1/admin/order/**", "/api/v1/admin/order",'
        ),
        ('*AdminClaimControllerTest',),
    ),
    Mutation(
        '주문', '거절 탭에 승인이 나옴',
        'order/service/AdminClaimService.java',
        'findByStatusOrderByProcessedAtDescIdDesc(status,',
        'findByStatusOrderByProcessedAtDescIdDesc(ClaimStatus.APPROVED,',
        ('*AdminClaimControllerTest',),
    ),
    Mutation(
        '주문', '반품·교환 페이지를 나누지 않음',
        'order/service/AdminClaimService.java',
        'findByStatusOrderByCreatedAtAscIdAsc(status, pageable)',
        'findByStatusOrderByCreatedAtAscIdAsc(status, org.springframework.data.domain.PageRequest.of(0, pageable.getPageSize()))',
        ('*AdminClaimControllerTest',),
    ),
    Mutation(
        '주문', '내 주문 내역 페이지를 나누지 않음',
        'order/service/OrderService.java',
        'OrderStatus.HIDDEN, pageable)',
        'OrderStatus.HIDDEN, org.springframework.data.domain.PageRequest.of(0, pageable.getPageSize()))',
        ('*MyOrderControllerTest',),
    ),
    Mutation(
        '주문', '시작일이 끝날보다 늦어도 받음',
        'order/dto/OrderDto.java',
        'return from == null || to == null || !from.isAfter(to);',
        'return true;',
        ('*AdminOrderControllerTest',),
    ),
    Mutation(
        '회원', '이름으로 찾으면 직원도 나옴',
        'member/repository/AccountRepositoryImpl.java',
        '{account.role.eq(Role.CUSTOMER), ',
        '{keyword == null ? account.role.eq(Role.CUSTOMER) : null, ',
        ('*AdminMemberControllerTest', '*AccountRepositoryTest'),
    ),
    Mutation(
        '회원', '페이지를 나누지 않음',
        'member/repository/AccountRepositoryImpl.java',
        (
            '            .offset(pageable.getOffset())\n'
        ),
        '',
        ('*AdminMemberControllerTest', '*AccountRepositoryTest'),
    ),
    Mutation(
        '회원', '전체 건수에 조건 없음',
        'member/repository/AccountRepositoryImpl.java',
        (
            '.from(account)\n'
            '            .where(conditions)\n'
            '            .fetchOne()'
        ),
        (
            '.from(account)\n'
            '            .fetchOne()'
        ),
        ('*AdminMemberControllerTest', '*AccountRepositoryTest'),
    ),
    Mutation(
        '문의', '페이지를 나누지 않음',
        'support/repository/SupportInquiryRepositoryImpl.java',
        (
            '            .offset(pageable.getOffset())\n'
        ),
        '',
        ('*AdminInquiryControllerTest',),
    ),
    Mutation(
        '문의', '답변 대기가 같은 시각이면 순서가 섞임',
        'support/repository/SupportInquiryRepositoryImpl.java',
        'createdAt.asc(), supportInquiry.id.asc()',
        'createdAt.asc(), supportInquiry.id.desc()',
        ('*AdminInquiryControllerTest',),
    ),
    Mutation(
        '문의', '전체 건수에 조건 없음',
        'support/repository/SupportInquiryRepositoryImpl.java',
        (
            '.from(supportInquiry)\n'
            '            .where(conditions)\n'
            '            .fetchOne()'
        ),
        (
            '.from(supportInquiry)\n'
            '            .fetchOne()'
        ),
        ('*AdminInquiryControllerTest',),
    ),
    Mutation(
        '견적', '품명과 규격의 숫자를 글자로 비교함',
        'estimate/service/ItemTextComparator.java',
        'Integer.compare(a.length(), b.length())',
        'a.compareTo(b)',
        ('*ItemTextComparatorTest', '*EstimateCompleteControllerTest'),
    ),
    Mutation(
        '제품', '기존 옵션의 치수를 비켜 두지 않음',
        'product/service/ProductService.java',
        'productRepository.moveOptionWidths(movingIds);',
        '',
        ('*AdminProductControllerTest',),
    ),
    Mutation(
        '제품', '번호를 읽기 전에 접두어 행을 만들지 않음',
        'product/service/ProductService.java',
        'productCodeSequenceRepository.ensurePrefix(prefix);',
        '',
        ('*ProductCodeConcurrencyTest',),
    ),
]
