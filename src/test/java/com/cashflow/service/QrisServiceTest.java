package com.cashflow.service;

import com.cashflow.dto.QrisConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class QrisServiceTest {

    /** QRIS statis contoh (EMVCo) dengan CRC FA5F. */
    private static final String STATIC_QRIS =
            "00020101021126570011ID.DANA.WWW011893600915325307485602152530748560303UMI"
            + "51440014ID.CO.QRIS.WWW0215ID10210163064090303UMI"
            + "5204541153033605802ID5914WARUNG BAROKAH6007JAKARTA61051234562070703A016304FA5F";

    private QrisService service;

    @BeforeEach
    void setUp() {
        // Repository tidak dipakai pada pengujian konversi & merge JSON.
        service = new QrisService(null, new ObjectMapper());
    }

    @Test
    void convertsStaticQrisToExpectedDynamicQris() {
        String expected =
                "00020101021226570011ID.DANA.WWW011893600915325307485602152530748560303UMI"
                + "51440014ID.CO.QRIS.WWW0215ID10210163064090303UMI"
                + "5204541153033605405250005802ID5914WARUNG BAROKAH6007JAKARTA61051234562070703A01630440FB";

        String dynamic = service.toDynamic(STATIC_QRIS, new BigDecimal("25000"));

        assertEquals(expected, dynamic);
    }

    @Test
    void dynamicQrisHasPoi12AmountTag54AndValidCrc() {
        String dynamic = service.toDynamic(STATIC_QRIS, new BigDecimal("25000.00"));

        assertTrue(dynamic.contains("010212"), "POI harus berubah menjadi 010212");
        assertFalse(dynamic.contains("010211"), "POI statis tidak boleh tersisa");
        assertTrue(dynamic.contains("540525000"), "Tag 54 harus berisi nominal 25000");
        assertTrue(dynamic.contains("5405250005802ID"), "Tag 54 harus berada tepat sebelum 5802ID");
        assertTrue(service.hasValidCrc(dynamic), "CRC-16/CCITT-FALSE harus valid");
        assertEquals(4, dynamic.substring(dynamic.length() - 4).length());
    }

    @Test
    void roundsAmountToWholeRupiah() {
        String roundedDown = service.toDynamic(STATIC_QRIS, new BigDecimal("25000.49"));
        assertTrue(roundedDown.contains("540525000"));
        assertTrue(service.hasValidCrc(roundedDown));

        String roundedUp = service.toDynamic(STATIC_QRIS, new BigDecimal("25000.50"));
        assertTrue(roundedUp.contains("540525001"));
        assertTrue(service.hasValidCrc(roundedUp));
    }

    @Test
    void replacesExistingAmountAndRecalculatesCrc() {
        String first = service.toDynamic(STATIC_QRIS, new BigDecimal("25000"));
        String second = service.toDynamic(first, new BigDecimal("30000"));

        assertFalse(second.contains("540525000"));
        assertTrue(second.contains("540530000"));
        assertTrue(service.hasValidCrc(second));
        assertEquals(1, countOccurrences(second, "5405"));
    }

    @Test
    void rejectsInvalidStaticQris() {
        assertThrows(IllegalArgumentException.class,
                () -> service.toDynamic("1234567890", new BigDecimal("1000")));
        assertThrows(IllegalArgumentException.class,
                () -> service.toDynamic("0002016304ABCD", new BigDecimal("1000")));
        assertThrows(IllegalArgumentException.class,
                () -> service.toDynamic(STATIC_QRIS.replace("5802ID", "5802XX"), new BigDecimal("1000")));
    }

    @Test
    void rejectsNonPositiveAmount() {
        assertThrows(IllegalArgumentException.class,
                () -> service.toDynamic(STATIC_QRIS, BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class,
                () -> service.toDynamic(STATIC_QRIS, new BigDecimal("-500")));
    }

    @Test
    void mergeSettingsPreservesOtherJsonKeys() throws Exception {
        QrisConfig config = new QrisConfig(
                STATIC_QRIS,
                "/uploads/qris-demo.png",
                "DANA",
                "081234567890",
                "Warung Barokah",
                7L);

        String merged = service.mergeSettings("{\"theme\":\"dark\",\"qris\":{\"old\":true}}", config);

        ObjectMapper mapper = new ObjectMapper();
        JsonNode root = mapper.readTree(merged);
        assertEquals("dark", root.path("theme").asText());
        JsonNode qris = root.path("qris");
        assertEquals(STATIC_QRIS, qris.path("staticQris").asText());
        assertEquals("/uploads/qris-demo.png", qris.path("imagePath").asText());
        assertEquals("DANA", qris.path("ewalletName").asText());
        assertEquals("081234567890", qris.path("ewalletNumber").asText());
        assertEquals("Warung Barokah", qris.path("ewalletOwner").asText());
        assertEquals(7L, qris.path("cashAccountId").asLong());
        assertFalse(qris.has("old"));
    }

    @Test
    void validateStaticQrisNormalizesLineBreaksButKeepsInnerSpaces() {
        String wrapped = "00020101021126570011ID.DANA.WWW011893600915325307485602152530748560303UMI\n"
                + "51440014ID.CO.QRIS.WWW0215ID10210163064090303UMI\n"
                + "5204541153033605802ID5914WARUNG BAROKAH6007JAKARTA61051234562070703A016304FA5F";

        String normalized = service.validateStaticQris(wrapped);

        assertEquals(STATIC_QRIS, normalized);
        assertTrue(normalized.contains("WARUNG BAROKAH"));
    }

    private static int countOccurrences(String text, String token) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(token, index)) >= 0) {
            count++;
            index += token.length();
        }
        return count;
    }
}
