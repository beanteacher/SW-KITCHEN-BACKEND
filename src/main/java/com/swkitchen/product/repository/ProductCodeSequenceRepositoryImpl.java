package com.swkitchen.product.repository;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class ProductCodeSequenceRepositoryImpl implements ProductCodeSequenceRepositoryCustom {

    private final EntityManager em;

    @Override
    public void ensurePrefix(String prefix) {
        // MySQL의 중복 키 갱신으로 기존 번호를 유지하면서 쓰기 잠금을 얻는다
        em.createNativeQuery("""
            INSERT INTO product_code_sequence (prefix, last_no) VALUES (:prefix, 0)
            ON DUPLICATE KEY UPDATE last_no = last_no
            """)
            .setParameter("prefix", prefix)
            .executeUpdate();
    }
}
