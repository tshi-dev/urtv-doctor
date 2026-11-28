package sa.urtv.doctor.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Map;
import java.util.TreeMap;

/** The report's hash, its short code «D-XXXX-XXXX», and the install id. Crockford base32 (no I, L, O, U). */
public final class Codes {
    private Codes() { }

    public static final String CROCKFORD = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";

    public static String sha256(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            return hex(d);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String hex(byte[] d) {
        StringBuilder sb = new StringBuilder(d.length * 2);
        for (byte b : d) {
            sb.append(Character.forDigit((b >> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
        }
        return sb.toString();
    }

    /** the hash of a report: SHA-256 of the canonical JSON of everything but "hash" */
    public static String reportHash(Map<String, Object> report) {
        Map<String, Object> m = new TreeMap<>(report);
        m.remove("hash");
        return sha256(Json.write(m));
    }

    /** «D-XXXX-XXXX»: the first 40 bits of the hash in Crockford base32, the same however the report travels */
    public static String shortCode(String hashHex) {
        if (hashHex == null || hashHex.length() < 10) throw new IllegalArgumentException("hash");
        long v = Long.parseLong(hashHex.substring(0, 10), 16);
        char[] c = new char[8];
        for (int i = 7; i >= 0; i--) {
            c[i] = CROCKFORD.charAt((int) (v & 31));
            v >>>= 5;
        }
        return "D-" + new String(c, 0, 4) + "-" + new String(c, 4, 4);
    }

    /** a code as the person may read it back: lower case, O for 0, I or L for 1, spaces and missing dashes are forgiven */
    public static String normalizeCode(String s) {
        if (s == null) return null;
        StringBuilder sb = new StringBuilder();
        for (char ch : s.toUpperCase(java.util.Locale.ROOT).toCharArray()) {
            if (ch == 'O') ch = '0';
            if (ch == 'I' || ch == 'L') ch = '1';
            if (CROCKFORD.indexOf(ch) >= 0) sb.append(ch);
        }
        String t = sb.toString();
        if (t.startsWith("D")) t = t.substring(1);
        if (t.length() != 8) return null;
        return "D-" + t.substring(0, 4) + "-" + t.substring(4);
    }

    /** 128 random bits as 26 Crockford characters: the install id (never a hardware id) */
    public static String newInstallId(SecureRandom r) {
        byte[] b = new byte[16];
        r.nextBytes(b);
        return base32(b);
    }

    static String base32(byte[] b) {
        // 128 bits -> 26 chars (130 bits, the first char carries 3 bits)
        java.math.BigInteger v = new java.math.BigInteger(1, b);
        char[] c = new char[26];
        for (int i = 25; i >= 0; i--) {
            c[i] = CROCKFORD.charAt(v.intValue() & 31);
            v = v.shiftRight(5);
        }
        return new String(c);
    }

    public static boolean validInstallId(String s) { return s != null && s.matches("^[0-9A-HJKMNP-TV-Z]{26}$"); }
}
