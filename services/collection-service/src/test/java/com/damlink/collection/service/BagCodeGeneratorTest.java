package com.damlink.collection.service;

import com.damlink.collection.entity.Donation;
import com.damlink.collection.exception.BusinessConflictException;
import com.damlink.collection.messaging.DonationCollectedEvent;
import com.damlink.collection.messaging.DonationCollectedPayload;
import com.damlink.collection.enums.BloodGroup;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.Column;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Code de poche DL-AAAA-NNNNNN : format, plage, unicité ; JSON réel de donation.collected. */
@SpringBootTest
class BagCodeGeneratorTest {

    private static final Instant COLLECTED_AT = Instant.parse("2026-12-08T09:10:00Z");

    @Autowired BagCodeGenerator generator;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate jdbc;
    @Autowired MessageConverter converter;
    @Autowired ObjectMapper objectMapper;
    @MockitoBean RabbitTemplate rabbitTemplate;
    @MockitoBean JwtDecoder jwtDecoder;

    private String next() {
        return tx.execute(s -> generator.next(COLLECTED_AT));
    }

    private static int number(String code) {
        return Integer.parseInt(code.substring(8));
    }

    @Test
    void codesAreSequentialAndOutsideReservedRanges() {
        String first = next();
        String second = next();

        assertThat(first).matches("^DL-2026-\\d{6}$");
        // 000001-000999 : démo MS3 et exemples ; 9000xx : démo MS4
        assertThat(number(first)).isBetween(1000, 899_999);
        assertThat(number(second)).isEqualTo(number(first) + 1);
    }

    @Test
    void format_usesTunisYearAndSixDigits() {
        assertThat(BagCodeGenerator.format(COLLECTED_AT, 1000)).isEqualTo("DL-2026-001000");
        // 23:30 UTC le 31/12 = 00:30 le 01/01 à Tunis
        assertThat(BagCodeGenerator.format(Instant.parse("2026-12-31T23:30:00Z"), 1001)).isEqualTo("DL-2027-001001");
        assertThat(BagCodeGenerator.format(COLLECTED_AT, 899_999)).isEqualTo("DL-2026-899999");
    }

    @Test
    void format_neverEntersTheStockDemoRange() {
        assertThatThrownBy(() -> BagCodeGenerator.format(COLLECTED_AT, 900_000))
                .isInstanceOfSatisfying(BusinessConflictException.class,
                        e -> assertThat(e.getCode()).isEqualTo("BAG_CODE_RANGE_EXHAUSTED"));
    }

    @Test
    void concurrentDonationsNeverShareACode() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<String>> tasks = IntStream.range(0, 40).<Callable<String>>mapToObj(i -> this::next).toList();
            Set<String> codes = new TreeSet<>();
            for (Future<String> f : pool.invokeAll(tasks)) {
                codes.add(f.get());
            }
            assertThat(codes).hasSize(40);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void bagCodeIsUniqueAndMandatoryInDatabase() throws Exception {
        Column column = Donation.class.getDeclaredField("bagCode").getAnnotation(Column.class);
        assertThat(column.unique()).isTrue();
        assertThat(column.nullable()).isFalse();
        Integer unique = jdbc.queryForObject("""
                select count(*) from information_schema.table_constraints tc
                join information_schema.constraint_column_usage cu on tc.constraint_name = cu.constraint_name
                where lower(tc.table_name) = 'donations' and tc.constraint_type = 'UNIQUE'
                  and lower(cu.column_name) = 'bag_code'""", Integer.class);
        assertThat(unique).isEqualTo(1);
    }

    @Test
    void donationCollected_jsonMatchesTheContract() throws Exception {
        Message message = converter.toMessage(new DonationCollectedEvent(UUID.randomUUID(), "donation.collected", 1,
                COLLECTED_AT, "collection-service",
                new DonationCollectedPayload(42L, "DL-2026-001000", 7L, BloodGroup.O_NEG, COLLECTED_AT)),
                new MessageProperties());

        JsonNode json = objectMapper.readTree(message.getBody());
        assertThat(fields(json)).containsExactlyInAnyOrder("eventId", "type", "version", "occurredAt", "source", "payload");
        JsonNode payload = json.get("payload");
        assertThat(fields(payload)).containsExactlyInAnyOrder("donationId", "bagCode", "donorId", "bloodGroup", "collectedAt");
        assertThat(payload.get("collectedAt").textValue()).isEqualTo("2026-12-08T09:10:00Z");
        assertThat(payload.get("bloodGroup").textValue()).isEqualTo("O_NEG");
    }

    private static Set<String> fields(JsonNode node) {
        Iterable<String> names = () -> { Iterator<String> it = node.fieldNames(); return it; };
        return java.util.stream.StreamSupport.stream(names.spliterator(), false).collect(Collectors.toSet());
    }
}
