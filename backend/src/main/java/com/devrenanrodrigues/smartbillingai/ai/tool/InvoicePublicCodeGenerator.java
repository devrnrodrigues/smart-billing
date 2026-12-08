package com.devrenanrodrigues.smartbillingai.ai.tool;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class InvoicePublicCodeGenerator {

    private static final String CODE_PREFIX = "INV-";
    private static final String DOMAIN_SEPARATOR = "smart-billing-ai:invoice-code:v1:";
    private static final char[] ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    private static final int CODE_HASH_LENGTH = 12;

    private static final String MISSING_IDENTIFIERS_MESSAGE =
            "Os identificadores de cliente e fatura são obrigatórios.";
    private static final String MISSING_CUSTOMER_ID_MESSAGE =
            "O identificador do cliente é obrigatório.";
    private static final String CODE_COLLISION_MESSAGE =
            "Colisão detectada ao gerar código público de fatura.";
    private static final String SHA256_UNAVAILABLE_MESSAGE =
            "Algoritmo SHA-256 indisponível.";

    public String generateCode(UUID customerId, UUID invoiceId) {
        if (customerId == null || invoiceId == null) {
            throw new IllegalArgumentException(MISSING_IDENTIFIERS_MESSAGE);
        }
        String fullEncoded = encodeSha256Base32(customerId, invoiceId);
        return CODE_PREFIX + fullEncoded.substring(0, CODE_HASH_LENGTH);
    }

    public Map<UUID, String> generateCollisionFreeCodes(UUID customerId, List<UUID> invoiceIds) {
        if (customerId == null) {
            throw new IllegalArgumentException(MISSING_CUSTOMER_ID_MESSAGE);
        }
        if (invoiceIds == null || invoiceIds.isEmpty()) {
            return Map.of();
        }

        Map<UUID, String> assignedCodes = new HashMap<>(invoiceIds.size());
        Set<String> usedCodes = new HashSet<>(invoiceIds.size());

        for (UUID invoiceId : invoiceIds) {
            if (invoiceId == null) {
                throw new IllegalArgumentException(MISSING_IDENTIFIERS_MESSAGE);
            }
            if (assignedCodes.containsKey(invoiceId)) {
                continue;
            }

            String code = generateCode(customerId, invoiceId);
            if (!usedCodes.add(code)) {
                throw new IllegalStateException(CODE_COLLISION_MESSAGE);
            }

            assignedCodes.put(invoiceId, code);
        }

        return Map.copyOf(assignedCodes);
    }

    private String encodeSha256Base32(UUID customerId, UUID invoiceId) {
        String input = DOMAIN_SEPARATOR + customerId + ":" + invoiceId;
        byte[] digest = sha256(input.getBytes(StandardCharsets.UTF_8));

        StringBuilder builder = new StringBuilder(52);
        int buffer = 0;
        int bitsLeft = 0;
        for (byte b : digest) {
            buffer = (buffer << 8) | (b & 0xFF);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                int index = (buffer >> (bitsLeft - 5)) & 0x1F;
                builder.append(ALPHABET[index]);
                bitsLeft -= 5;
            }
        }
        if (bitsLeft > 0) {
            int index = (buffer << (5 - bitsLeft)) & 0x1F;
            builder.append(ALPHABET[index]);
        }
        return builder.toString();
    }

    byte[] sha256(byte[] input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(SHA256_UNAVAILABLE_MESSAGE, exception);
        }
    }
}
