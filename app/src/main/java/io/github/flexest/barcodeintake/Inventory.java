package io.github.flexest.barcodeintake;
import java.util.Locale;

final class Inventory {
    static String code(String input) {
        String s = input == null ? "" : input.trim();
        if (s.isEmpty() || s.length() > 128) throw new IllegalArgumentException("Enter 1–128 printable characters.");
        for (int i=0;i<s.length();i++) if (Character.isISOControl(s.charAt(i)))
            throw new IllegalArgumentException("Barcode cannot contain control characters.");
        return s;
    }
    static int total(int existing, String input) {
        long sum;
        try {
            int n = Integer.parseInt(input.trim());
            if (n < 1 || existing < 0) throw new NumberFormatException();
            sum = (long) existing + n;
            if (sum <= 999999) return (int) sum;
        } catch (NumberFormatException ignored) { }
        throw new IllegalArgumentException("Total quantity must be between 1 and 999,999.");
    }
    static boolean matches(String code, String name, String query) {
        String q=query.trim().toLowerCase(Locale.ROOT);
        return code.toLowerCase(Locale.ROOT).contains(q)||name.toLowerCase(Locale.ROOT).contains(q);
    }
    static String csvField(String value) {
        String first=value.trim();
        if (!first.isEmpty() && "=+-@".indexOf(first.charAt(0))>=0) value="'"+value;
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
    static String csvRow(String code,String name,int qty) {
        return csvField(code)+","+csvField(name)+","+qty+"\r\n";
    }
}
