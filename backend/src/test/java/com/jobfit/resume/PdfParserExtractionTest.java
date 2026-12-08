package com.jobfit.resume;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jobfit.common.exception.BadRequestException;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Integration tests running the real Apache PDFBox 3 text extraction on generated PDFs.
 */
class PdfParserExtractionTest {

    private final PdfParserService parser = new PdfParserService();

    private static byte[] pdfWithText(String... lines) throws Exception {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                content.newLineAtOffset(50, 700);
                for (String line : lines) {
                    content.showText(line);
                    content.newLineAtOffset(0, -16);
                }
                content.endText();
            }
            document.save(out);
            return out.toByteArray();
        }
    }

    @Test
    @DisplayName("Extracts text from a real PDF generated with PDFBox")
    void extractsText() throws Exception {
        String text = parser.extractText(pdfWithText("Le Quoc Bao - Backend Engineer", "Skills: Java, Spring Boot, MySQL"));

        assertThat(text).contains("Backend Engineer").contains("Java, Spring Boot, MySQL");
    }

    @Test
    @DisplayName("Corrupted PDF content returns 400 PDF_PARSE_FAILED instead of 500")
    void corruptedPdf() {
        byte[] broken = "%PDF-1.7 this is not really a pdf".getBytes(StandardCharsets.US_ASCII);

        assertThatThrownBy(() -> parser.extractText(broken))
                .isInstanceOf(BadRequestException.class)
                .hasFieldOrPropertyWithValue("errorCode", "PDF_PARSE_FAILED");
    }
}
