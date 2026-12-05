package alms.infrastructure;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Minimal PDF generator for receipts and boarding passes (hardware interface: file save as PDF).
 * It writes plain text pages with the standard Courier font, so it needs no library.
 */
public final class PdfWriter {
    private PdfWriter() {}

    private static final int LINES_PER_PAGE = 58;

    public static void write(Path target, String title, List<String> lines) throws IOException {
        if (target.getParent() != null) Files.createDirectories(target.getParent());
        Files.write(target, build(title, lines));
    }

    static byte[] build(String title, List<String> lines) throws IOException {
        List<List<String>> pages = new ArrayList<>();
        for (int i = 0; i < Math.max(1, lines.size()); i += LINES_PER_PAGE) {
            pages.add(lines.subList(i, Math.min(lines.size(), i + LINES_PER_PAGE)));
        }
        List<byte[]> objects = new ArrayList<>();
        // 1 catalog, 2 pages, 3 font regular, 4 font bold, then page and content pairs
        objects.add(bytes("<< /Type /Catalog /Pages 2 0 R >>"));
        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < pages.size(); i++) kids.append(5 + i * 2).append(" 0 R ");
        objects.add(bytes("<< /Type /Pages /Kids [" + kids + "] /Count " + pages.size() + " >>"));
        objects.add(bytes("<< /Type /Font /Subtype /Type1 /BaseFont /Courier /Encoding /WinAnsiEncoding >>"));
        objects.add(bytes("<< /Type /Font /Subtype /Type1 /BaseFont /Courier-Bold /Encoding /WinAnsiEncoding >>"));
        for (int p = 0; p < pages.size(); p++) {
            int contentId = 6 + p * 2;
            objects.add(bytes("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents "
                    + contentId + " 0 R >>"));
            StringBuilder c = new StringBuilder();
            c.append("BT /F2 14 Tf 50 800 Td (").append(escape(title)).append(") Tj ET\n");
            c.append("BT /F1 10 Tf 50 775 Td 13 TL\n");
            for (String line : pages.get(p)) c.append("(").append(escape(line)).append(") Tj T*\n");
            c.append("ET\n");
            byte[] stream = c.toString().getBytes(StandardCharsets.ISO_8859_1);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            o.write(bytes("<< /Length " + stream.length + " >>\nstream\n"));
            o.write(stream);
            o.write(bytes("\nendstream"));
            objects.add(o.toByteArray());
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(bytes("%PDF-1.4\n"));
        List<Integer> offsets = new ArrayList<>();
        for (int i = 0; i < objects.size(); i++) {
            offsets.add(out.size());
            out.write(bytes((i + 1) + " 0 obj\n"));
            out.write(objects.get(i));
            out.write(bytes("\nendobj\n"));
        }
        int xref = out.size();
        out.write(bytes("xref\n0 " + (objects.size() + 1) + "\n0000000000 65535 f \n"));
        for (int off : offsets) out.write(bytes(String.format("%010d 00000 n \n", off)));
        out.write(bytes("trailer\n<< /Size " + (objects.size() + 1) + " /Root 1 0 R >>\nstartxref\n" + xref + "\n%%EOF\n"));
        return out.toByteArray();
    }

    private static byte[] bytes(String s) { return s.getBytes(StandardCharsets.ISO_8859_1); }

    private static String escape(String s) {
        StringBuilder b = new StringBuilder();
        for (char ch : s.toCharArray()) {
            if (ch == '(' || ch == ')' || ch == '\\') b.append('\\').append(ch);
            else if (ch < 32 || ch > 126) b.append('?');
            else b.append(ch);
        }
        return b.toString();
    }
}
