package com.approval.system.service.impl;

import com.approval.system.entity.CoupleEvent;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CoupleEventOccurrenceTest {
    @ParameterizedTest
    @CsvSource({
            "1, 2026-12-08, 2027-02-28",
            "1, 2027-02-28, 2027-02-28",
            "1, 2027-03-01, 2028-02-29",
            "1, 2028-02-29, 2028-02-29",
            "1, 2028-03-01, 2029-02-28",
            "0, 2026-12-08, 2024-02-29"
    })
    void februaryAnniversary(int repeatType, LocalDate today, LocalDate expected) {
        CoupleEvent event = CoupleEvent.builder().eventDate(LocalDate.of(2024, 2, 29)).repeatType(repeatType).build();
        assertEquals(expected, CoupleEventServiceImpl.nextOccurrence(event, today));
    }
}
