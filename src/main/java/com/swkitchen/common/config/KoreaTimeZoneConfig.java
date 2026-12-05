package com.swkitchen.common.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.TimeZone;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 이 서비스의 모든 시각은 한국 시각이다. 코드·DB 는 시간대 없는 LocalDateTime 을 쓰고,
 * API 로 주고받을 때만 +09:00 을 붙여 어느 나라 브라우저에서도 같은 순간으로 읽히게 한다
 */
@Configuration
public class KoreaTimeZoneConfig {

    public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    // LocalDateTime.now()·@CreationTimestamp 가 서버 시간대(UTC 일 수 있다)가 아니라 한국 시각이 되게 켜질 때 한 번 정한다
    public static void setJvmDefaultZone() {
        TimeZone.setDefault(TimeZone.getTimeZone(ZONE));
    }

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer addKoreaOffsetToLocalDateTime() {
        return builder -> builder
            .serializerByType(LocalDateTime.class, new OffsetWriter())
            .deserializerByType(LocalDateTime.class, new OffsetReader());
    }

    // 2026-11-24T18:00 → "2026-11-24T18:00:00+09:00" (시각은 그대로, 시간대 표시만 붙인다)
    static class OffsetWriter extends JsonSerializer<LocalDateTime> {

        @Override
        public void serialize(LocalDateTime value, JsonGenerator generator, SerializerProvider serializers) throws IOException {
            generator.writeString(value.atZone(ZONE).toOffsetDateTime().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        }
    }

    // 시간대가 붙어 오면 한국 시각으로 옮기고, 없으면 한국 시각으로 본다
    static class OffsetReader extends JsonDeserializer<LocalDateTime> {

        @Override
        public LocalDateTime deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            String text = parser.getValueAsString().strip();
            boolean hasZone = text.endsWith("Z") || text.matches(".*T.*[+-]\\d{2}:\\d{2}$");
            return hasZone
                ? OffsetDateTime.parse(text).atZoneSameInstant(ZONE).toLocalDateTime()
                : LocalDateTime.parse(text);
        }
    }
}
