package sa.urtv.doctor.core;

/** Every number on screen goes through of(): Arabic-Indic digits, as the home shows them (UrTV Digits.of). Codes stay Latin. */
public final class Digits {
    private Digits() { }

    private static volatile boolean latin;

    public static void latin(boolean on) { latin = on; }

    public static String of(String s) { return convert(s, latin); }

    public static String of(long n) { return convert(Long.toString(n), latin); }

    public static String convert(String s, boolean toLatin) {
        if (s == null) return null;
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!toLatin && c >= '0' && c <= '9') sb.append((char) ('٠' + (c - '0')));
            else if (toLatin && c >= '٠' && c <= '٩') sb.append((char) ('0' + (c - '٠')));
            else if (!toLatin && c == '.') {
                // a decimal point between digits is the Arabic decimal separator
                boolean between = i > 0 && i + 1 < s.length() && Character.isDigit(s.charAt(i - 1)) && Character.isDigit(s.charAt(i + 1));
                sb.append(between ? '٫' : c);
            } else sb.append(c);
        }
        return sb.toString();
    }
}
