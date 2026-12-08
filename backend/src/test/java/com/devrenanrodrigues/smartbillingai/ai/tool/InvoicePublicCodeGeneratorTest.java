package com.devrenanrodrigues.smartbillingai.ai.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class InvoicePublicCodeGeneratorTest {

    private static final int EXPECTED_CODE_LENGTH = 16;
    private static final String EXPECTED_CODE_PATTERN = "^INV-[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{12}$";

    private final InvoicePublicCodeGenerator generator = new InvoicePublicCodeGenerator();

    @Test
    void shouldGenerateDeterministicFixedLengthPublicCodeWithoutExposingRawUuid() {
        UUID customerId = UUID.fromString("550e8400-e29b-41d4-a716-446655440000");
        UUID invoiceId = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");

        String first = generator.generateCode(customerId, invoiceId);
        String second = generator.generateCode(customerId, invoiceId);

        assertThat(first).isEqualTo(second);
        assertThat(first).hasSize(EXPECTED_CODE_LENGTH);
        assertThat(first).startsWith("INV-");
        assertThat(first).matches(EXPECTED_CODE_PATTERN);
        assertThat(first).doesNotContain(invoiceId.toString());
        assertThat(first).doesNotContain(customerId.toString());
        assertThat(first).doesNotContain(invoiceId.toString().replace("-", "").toUpperCase(Locale.ROOT));
        assertThat(first).doesNotContain(customerId.toString().replace("-", "").toUpperCase(Locale.ROOT));
        assertThat(first).doesNotContain("123E4567");
        assertThat(first).doesNotContain("550E8400");
    }

    @Test
    void shouldProduceDistinctFixedLengthCodesAcrossCustomersAndInvoices() {
        UUID customerA = UUID.fromString("11111111-1111-1111-1111-111111111111");
        UUID customerB = UUID.fromString("22222222-2222-2222-2222-222222222222");
        UUID invoiceOne = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
        UUID invoiceTwo = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");

        String codeA1 = generator.generateCode(customerA, invoiceOne);
        String codeA2 = generator.generateCode(customerA, invoiceTwo);
        String codeB1 = generator.generateCode(customerB, invoiceOne);

        assertThat(codeA1)
                .hasSize(EXPECTED_CODE_LENGTH)
                .matches(EXPECTED_CODE_PATTERN)
                .isNotEqualTo(codeA2)
                .isNotEqualTo(codeB1);
        assertThat(codeA2).hasSize(EXPECTED_CODE_LENGTH).matches(EXPECTED_CODE_PATTERN);
        assertThat(codeB1).hasSize(EXPECTED_CODE_LENGTH).matches(EXPECTED_CODE_PATTERN);
    }

    @Test
    void shouldGenerateDeterministicFixedLengthCodesForBatchRegardlessOfOrder() {
        UUID customerId = UUID.fromString("99999999-8888-7777-6666-555555555555");
        List<UUID> invoiceIds = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            invoiceIds.add(UUID.nameUUIDFromBytes(("invoice-" + i).getBytes(StandardCharsets.UTF_8)));
        }

        List<UUID> reversedInvoiceIds = new ArrayList<>(invoiceIds);
        Collections.reverse(reversedInvoiceIds);

        Map<UUID, String> forwardCodes = generator.generateCollisionFreeCodes(customerId, invoiceIds);
        Map<UUID, String> reversedCodes = generator.generateCollisionFreeCodes(customerId, reversedInvoiceIds);

        assertThat(forwardCodes).hasSize(100).isEqualTo(reversedCodes);
        assertThat(new HashSet<>(forwardCodes.values())).hasSize(100);
        assertThat(forwardCodes.values()).allSatisfy(code -> {
            assertThat(code).hasSize(EXPECTED_CODE_LENGTH);
            assertThat(code).startsWith("INV-");
            assertThat(code).matches(EXPECTED_CODE_PATTERN);
        });
        for (UUID invoiceId : invoiceIds) {
            assertThat(forwardCodes.get(invoiceId)).isEqualTo(generator.generateCode(customerId, invoiceId));
        }
    }

    @Test
    void shouldDeduplicateRepeatedSameInvoiceIdWithoutFalseCollision() {
        UUID customerId = UUID.fromString("33333333-3333-3333-3333-333333333333");
        UUID invoiceOne = UUID.fromString("44444444-4444-4444-4444-444444444444");
        UUID invoiceTwo = UUID.fromString("55555555-5555-5555-5555-555555555555");

        Map<UUID, String> codes = generator.generateCollisionFreeCodes(
                customerId,
                List.of(invoiceOne, invoiceTwo, invoiceOne)
        );

        assertThat(codes).hasSize(2);
        assertThat(codes.get(invoiceOne))
                .hasSize(EXPECTED_CODE_LENGTH)
                .isEqualTo(generator.generateCode(customerId, invoiceOne));
        assertThat(codes.get(invoiceTwo))
                .hasSize(EXPECTED_CODE_LENGTH)
                .isEqualTo(generator.generateCode(customerId, invoiceTwo));
    }

    @Test
    void shouldDetectCollisionAndThrowExplicitErrorWithoutChangingCodeLength() {
        UUID customerId = UUID.fromString("550e8400-e29b-41d4-a716-446655440000");
        UUID invoiceOne = UUID.fromString("123e4567-e89b-12d3-a456-426614174001");
        UUID invoiceTwo = UUID.fromString("123e4567-e89b-12d3-a456-426614174002");

        InvoicePublicCodeGenerator collidingGenerator = new InvoicePublicCodeGenerator() {
            @Override
            byte[] sha256(byte[] input) {
                String payload = new String(input, StandardCharsets.UTF_8);
                byte[] digest = new byte[32];
                Arrays.fill(digest, 0, 8, (byte) 0x5A);
                byte trailingByte = (byte) (payload.endsWith(invoiceOne.toString()) ? 0x11 : 0x7E);
                Arrays.fill(digest, 8, 32, trailingByte);
                return digest;
            }
        };

        String firstCode = collidingGenerator.generateCode(customerId, invoiceOne);
        String secondCode = collidingGenerator.generateCode(customerId, invoiceTwo);

        assertThat(firstCode)
                .hasSize(EXPECTED_CODE_LENGTH)
                .matches(EXPECTED_CODE_PATTERN)
                .isEqualTo(secondCode);

        assertThatThrownBy(() -> collidingGenerator.generateCollisionFreeCodes(
                customerId,
                List.of(invoiceOne, invoiceTwo)
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Colisão detectada ao gerar código público de fatura.")
                .satisfies(exception -> assertThat(exception.getMessage())
                        .doesNotContain(customerId.toString())
                        .doesNotContain(invoiceOne.toString())
                        .doesNotContain(invoiceTwo.toString()));
    }

    @Test
    void shouldHandleEmptyListAndRejectNullArguments() {
        UUID customerId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();

        assertThat(generator.generateCollisionFreeCodes(customerId, List.of())).isEmpty();
        assertThat(generator.generateCollisionFreeCodes(customerId, null)).isEmpty();

        assertThatThrownBy(() -> generator.generateCode(null, invoiceId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Os identificadores de cliente e fatura são obrigatórios.");
        assertThatThrownBy(() -> generator.generateCode(customerId, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Os identificadores de cliente e fatura são obrigatórios.");
        assertThatThrownBy(() -> generator.generateCollisionFreeCodes(null, List.of(invoiceId)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("O identificador do cliente é obrigatório.");
        assertThatThrownBy(() -> generator.generateCollisionFreeCodes(customerId, Arrays.asList(invoiceId, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Os identificadores de cliente e fatura são obrigatórios.");
    }
}
