package com.sabrinadecker.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class PriceCatalogPdfServiceTest {

    @Autowired
    private PriceCatalogPdfService priceCatalogPdfService;

    @Test
    void generateProducesPdfWithHeader() {
        byte[] pdf = priceCatalogPdfService.generate();

        assertThat(pdf).isNotEmpty();
        assertThat(pdf.length).isGreaterThan(500);
        assertThat(new String(pdf, 0, 4)).isEqualTo("%PDF");
    }
}
