package com.gullygroom.operations;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gullygroom.common.exception.BusinessRuleException;
import java.io.ByteArrayOutputStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionJavaScript;
import org.junit.jupiter.api.Test;

class DocumentPdfValidatorTest {
    private final DocumentPdfValidator validator = new DocumentPdfValidator();

    @Test void acceptsSmallWellFormedPdf() throws Exception {
        validator.validate(pdf(false, 1));
    }

    @Test void rejectsMalformedPdf() {
        assertThatThrownBy(() -> validator.validate("%PDF-1.7\nnot a PDF\n%%EOF".getBytes()))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test void rejectsRepairedOrInvalidCrossReferencePointer() throws Exception {
        String text = new String(pdf(false, 1), java.nio.charset.StandardCharsets.ISO_8859_1);
        int marker = text.lastIndexOf("startxref");
        int number = marker + "startxref".length();
        while (Character.isWhitespace(text.charAt(number))) number++;
        int end = number;
        while (Character.isDigit(text.charAt(end))) end++;
        byte[] malformed = (text.substring(0, number) + "1" + text.substring(end))
                .getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        assertThatThrownBy(() -> validator.validate(malformed)).isInstanceOf(BusinessRuleException.class);
    }

    @Test void rejectsActivePdfActions() throws Exception {
        assertThatThrownBy(() -> validator.validate(pdf(true, 1)))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test void rejectsOversizedPdfBeforeParsing() {
        assertThatThrownBy(() -> validator.validate(new byte[DocumentPdfValidator.MAX_BYTES + 1]))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test void rejectsOversizedPageCount() throws Exception {
        assertThatThrownBy(() -> validator.validate(pdf(false, 51)))
                .isInstanceOf(BusinessRuleException.class);
    }

    private static byte[] pdf(boolean active, int pages) throws Exception {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            for (int i = 0; i < pages; i++) document.addPage(new PDPage());
            if (active) document.getDocumentCatalog().setOpenAction(new PDActionJavaScript("app.alert('x')"));
            document.save(output);
            return output.toByteArray();
        }
    }
}
