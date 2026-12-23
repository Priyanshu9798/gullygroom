package com.gullygroom.operations;

import com.gullygroom.common.exception.BusinessRuleException;
import com.gullygroom.common.exception.ServiceUnavailableException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.concurrent.Semaphore;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDocument;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSObject;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.stereotype.Component;

/** Bounded structural validation only; this class never renders document content. */
@Component
final class DocumentPdfValidator {
    static final int MAX_BYTES = 5_000_000;
    private static final int MAX_PAGES = 50;
    private static final int MAX_OBJECTS = 20_000;
    private static final int MAX_GRAPH_DEPTH = 64;
    private static final Set<String> ACTIVE_KEYS = Set.of(
            "A", "AA", "OpenAction", "JavaScript", "JS", "Launch", "EmbeddedFiles", "EF",
            "RichMedia", "RichMediaContent", "Movie", "Sound", "3D", "SubmitForm", "ImportData",
            "GoToR", "XFA", "AcroForm"
    );
    private static final Set<String> ACTIVE_ACTION_TYPES = Set.of(
            "JavaScript", "Launch", "SubmitForm", "ImportData", "GoToR", "URI", "Movie", "Sound", "RichMedia"
    );
    private final Semaphore parser = new Semaphore(1);

    void validate(byte[] bytes) {
        if (bytes == null || bytes.length < 16 || bytes.length > MAX_BYTES || !hasStrictEnvelope(bytes)) {
            throw invalid();
        }
        if (!parser.tryAcquire()) throw new ServiceUnavailableException("Document validation is busy.");
        try (PDDocument document = Loader.loadPDF(bytes)) {
            if (document.isEncrypted() || document.getNumberOfPages() < 1 || document.getNumberOfPages() > MAX_PAGES) {
                throw invalid();
            }
            COSDocument parsed = document.getDocument();
            if (parsed.getXrefTable().size() > MAX_OBJECTS || hasActiveContent(parsed)) throw invalid();
        } catch (IOException | RuntimeException ex) {
            throw invalid();
        } finally {
            parser.release();
        }
    }

    private static boolean hasStrictEnvelope(byte[] bytes) {
        if (bytes[0] != '%' || bytes[1] != 'P' || bytes[2] != 'D' || bytes[3] != 'F' || bytes[4] != '-') return false;
        String text = new String(bytes, StandardCharsets.ISO_8859_1);
        int eof = text.lastIndexOf("%%EOF");
        if (eof < 0 || text.length() - eof > 1024) return false;
        for (int i = eof + 5; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch != 0 && ch != 9 && ch != 10 && ch != 12 && ch != 13 && ch != 32) return false;
        }
        int marker = text.lastIndexOf("startxref", eof);
        if (marker < 0) return false;
        int cursor = marker + "startxref".length();
        while (cursor < eof && Character.isWhitespace(text.charAt(cursor))) cursor++;
        int numberStart = cursor;
        while (cursor < eof && Character.isDigit(text.charAt(cursor))) cursor++;
        if (numberStart == cursor || cursor - numberStart > 9) return false;
        final int offset;
        try { offset = Integer.parseInt(text.substring(numberStart, cursor)); }
        catch (NumberFormatException ex) { return false; }
        if (offset < 0 || offset >= marker) return false;
        String xref = text.substring(offset, Math.min(marker, offset + 1024)).stripLeading();
        if (xref.startsWith("xref")) return true;
        if (!xref.matches("(?s)^\\d+\\s+\\d+\\s+obj\\b.*")) return false;
        int stream = xref.indexOf("stream");
        int xrefType = xref.indexOf("/Type /XRef");
        return xrefType >= 0 && stream > xrefType;
    }

    private static boolean hasActiveContent(COSDocument document) {
        record Node(COSBase value, int depth) {}
        var pending = new ArrayDeque<Node>();
        Set<COSBase> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var key : document.getXrefTable().keySet()) {
            COSObject object = document.getObjectFromPool(key);
            pending.addLast(new Node(object, 0));
        }
        int visited = 0;
        while (!pending.isEmpty()) {
            Node node = pending.removeLast();
            if (node.value() == null || !seen.add(node.value())) continue;
            if (++visited > MAX_OBJECTS * 8 || node.depth() > MAX_GRAPH_DEPTH) return true;
            COSBase value = node.value();
            if (value instanceof COSObject object) {
                pending.addLast(new Node(object.getObject(), node.depth() + 1));
            } else if (value instanceof COSDictionary dictionary) {
                for (var entry : dictionary.entrySet()) {
                    String key = entry.getKey().getName();
                    if (ACTIVE_KEYS.contains(key)) return true;
                    COSBase item = entry.getValue();
                    if ("S".equals(key) && item instanceof COSName action && ACTIVE_ACTION_TYPES.contains(action.getName())) {
                        return true;
                    }
                    pending.addLast(new Node(item, node.depth() + 1));
                }
            } else if (value instanceof COSArray array) {
                for (int i = 0; i < array.size(); i++) pending.addLast(new Node(array.get(i), node.depth() + 1));
            }
        }
        return false;
    }

    private static BusinessRuleException invalid() {
        return new BusinessRuleException("Invalid or unsupported PDF document.");
    }
}
