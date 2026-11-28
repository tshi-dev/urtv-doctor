package sa.urtv.doctor.core;

/**
 * A QR code encoder for the phone fallback (byte mode, error correction L, versions 1 to 40), after the public algorithm of
 * ISO/IEC 18004 as Project Nayuki describes it. No library: the app stays small. QrTest checks it against fixtures made by
 * the Python "qrcode" package.
 */
public final class Qr {
    public final int version, size, mask;
    private final boolean[][] modules, isFunction;

    private static final int[] ECC_PER_BLOCK_L = {-1, 7, 10, 15, 20, 26, 18, 20, 24, 30, 18, 20, 24, 26, 30, 22, 24, 28, 30, 28, 28,
        28, 28, 30, 30, 26, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30};
    private static final int[] BLOCKS_L = {-1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 4, 4, 4, 4, 4, 6, 6, 6, 6, 7, 8, 8, 9, 9, 10, 12, 12, 12,
        13, 14, 15, 16, 17, 18, 19, 19, 20, 21, 22, 24, 25};

    public boolean get(int x, int y) { return x >= 0 && y >= 0 && x < size && y < size && modules[y][x]; }

    /** the smallest version that holds the bytes, or null when even version 40 cannot */
    public static Qr encode(byte[] data) { return encode(data, -1); }

    /** forceMask: 0..7 to use that mask (the tests), -1 to choose the one with the lowest penalty */
    public static Qr encode(byte[] data, int forceMask) {
        for (int v = 1; v <= 40; v++) {
            int cap = dataCodewords(v) * 8;
            int need = 4 + (v <= 9 ? 8 : 16) + data.length * 8;
            if (need <= cap) return new Qr(v, data, forceMask);
        }
        return null;
    }

    private Qr(int ver, byte[] data, int forceMask) {
        version = ver;
        size = ver * 4 + 17;
        modules = new boolean[size][size];
        isFunction = new boolean[size][size];
        // the data bits
        int cap = dataCodewords(ver) * 8;
        Bits bb = new Bits(cap);
        bb.add(4, 4);
        bb.add(data.length, ver <= 9 ? 8 : 16);
        for (byte b : data) bb.add(b & 0xFF, 8);
        bb.add(0, Math.min(4, cap - bb.n));
        bb.add(0, (8 - bb.n % 8) % 8);
        for (int pad = 0xEC; bb.n < cap; pad ^= 0xEC ^ 0x11) bb.add(pad, 8);
        byte[] cw = new byte[bb.n / 8];
        for (int i = 0; i < bb.n; i++) if (bb.get(i)) cw[i >>> 3] |= (byte) (1 << (7 - (i & 7)));
        byte[] all = interleave(cw);

        drawFunctionPatterns();
        drawCodewords(all);
        int best = forceMask;
        if (best < 0) {
            int min = Integer.MAX_VALUE;
            for (int m = 0; m < 8; m++) {
                applyMask(m);
                drawFormatBits(m);
                int p = penalty();
                if (p < min) {
                    min = p;
                    best = m;
                }
                applyMask(m);
            }
        }
        mask = best;
        applyMask(best);
        drawFormatBits(best);
    }

    private static final class Bits {
        final boolean[] b;
        int n;

        Bits(int cap) { b = new boolean[cap + 32]; }

        void add(int val, int len) { for (int i = len - 1; i >= 0; i--) b[n++] = ((val >>> i) & 1) != 0; }

        boolean get(int i) { return b[i]; }
    }

    static int rawModules(int ver) {
        int r = (16 * ver + 128) * ver + 64;
        if (ver >= 2) {
            int na = ver / 7 + 2;
            r -= (25 * na - 10) * na - 55;
            if (ver >= 7) r -= 36;
        }
        return r;
    }

    static int dataCodewords(int ver) { return rawModules(ver) / 8 - ECC_PER_BLOCK_L[ver] * BLOCKS_L[ver]; }

    private byte[] interleave(byte[] data) {
        int numBlocks = BLOCKS_L[version], eccLen = ECC_PER_BLOCK_L[version];
        int raw = rawModules(version) / 8;
        int numShort = numBlocks - raw % numBlocks, shortLen = raw / numBlocks;
        byte[][] blocks = new byte[numBlocks][];
        byte[] div = rsDivisor(eccLen);
        for (int i = 0, k = 0; i < numBlocks; i++) {
            int dl = shortLen - eccLen + (i < numShort ? 0 : 1);
            byte[] dat = new byte[dl];
            System.arraycopy(data, k, dat, 0, dl);
            k += dl;
            byte[] ecc = rsRemainder(dat, div);
            byte[] blk = new byte[shortLen + 1];
            System.arraycopy(dat, 0, blk, 0, dl);
            System.arraycopy(ecc, 0, blk, blk.length - eccLen, eccLen);
            blocks[i] = blk;
        }
        byte[] out = new byte[raw];
        int k = 0;
        for (int i = 0; i < blocks[0].length; i++) {
            for (int j = 0; j < numBlocks; j++) {
                if (i != shortLen - eccLen || j >= numShort) out[k++] = blocks[j][i];
            }
        }
        return out;
    }

    private static int mul(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z & 0xFF;
    }

    private static byte[] rsDivisor(int degree) {
        byte[] r = new byte[degree];
        r[degree - 1] = 1;
        int root = 1;
        for (int i = 0; i < degree; i++) {
            for (int j = 0; j < r.length; j++) {
                r[j] = (byte) mul(r[j] & 0xFF, root);
                if (j + 1 < r.length) r[j] ^= r[j + 1];
            }
            root = mul(root, 0x02);
        }
        return r;
    }

    private static byte[] rsRemainder(byte[] data, byte[] div) {
        byte[] r = new byte[div.length];
        for (byte b : data) {
            int f = (b ^ r[0]) & 0xFF;
            System.arraycopy(r, 1, r, 0, r.length - 1);
            r[r.length - 1] = 0;
            for (int i = 0; i < r.length; i++) r[i] ^= (byte) mul(div[i] & 0xFF, f);
        }
        return r;
    }

    private void set(int x, int y, boolean dark) {
        modules[y][x] = dark;
        isFunction[y][x] = true;
    }

    private void drawFunctionPatterns() {
        for (int i = 0; i < size; i++) {
            set(6, i, i % 2 == 0);
            set(i, 6, i % 2 == 0);
        }
        finder(3, 3);
        finder(size - 4, 3);
        finder(3, size - 4);
        int[] pos = alignmentPositions();
        int n = pos.length;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                if ((i == 0 && j == 0) || (i == 0 && j == n - 1) || (i == n - 1 && j == 0)) continue;
                for (int dy = -2; dy <= 2; dy++) for (int dx = -2; dx <= 2; dx++) set(pos[i] + dx, pos[j] + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1);
            }
        }
        drawFormatBits(0);
        if (version >= 7) {
            int rem = version;
            for (int i = 0; i < 12; i++) rem = (rem << 1) ^ ((rem >>> 11) * 0x1F25);
            long bits = ((long) version << 12) | rem;
            for (int i = 0; i < 18; i++) {
                boolean bit = ((bits >>> i) & 1) != 0;
                int a = size - 11 + i % 3, b = i / 3;
                set(a, b, bit);
                set(b, a, bit);
            }
        }
    }

    private void finder(int x, int y) {
        for (int dy = -4; dy <= 4; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                int d = Math.max(Math.abs(dx), Math.abs(dy)), xx = x + dx, yy = y + dy;
                if (xx >= 0 && xx < size && yy >= 0 && yy < size) set(xx, yy, d != 2 && d != 4);
            }
        }
    }

    private int[] alignmentPositions() {
        if (version == 1) return new int[0];
        int na = version / 7 + 2;
        int step = (version * 8 + na * 3 + 5) / (na * 4 - 4) * 2;
        int[] r = new int[na];
        r[0] = 6;
        for (int i = na - 1, p = size - 7; i >= 1; i--, p -= step) r[i] = p;
        return r;
    }

    private void drawFormatBits(int m) {
        int data = (1 << 3) | m;   // L = 01
        int rem = data;
        for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
        int bits = ((data << 10) | rem) ^ 0x5412;
        for (int i = 0; i <= 5; i++) set(8, i, bit(bits, i));
        set(8, 7, bit(bits, 6));
        set(8, 8, bit(bits, 7));
        set(7, 8, bit(bits, 8));
        for (int i = 9; i < 15; i++) set(14 - i, 8, bit(bits, i));
        for (int i = 0; i < 8; i++) set(size - 1 - i, 8, bit(bits, i));
        for (int i = 8; i < 15; i++) set(8, size - 15 + i, bit(bits, i));
        set(8, size - 8, true);
    }

    private static boolean bit(int x, int i) { return ((x >>> i) & 1) != 0; }

    private void drawCodewords(byte[] data) {
        int i = 0;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int vert = 0; vert < size; vert++) {
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    boolean up = ((right + 1) & 2) == 0;
                    int y = up ? size - 1 - vert : vert;
                    if (!isFunction[y][x] && i < data.length * 8) {
                        modules[y][x] = bit(data[i >>> 3] & 0xFF, 7 - (i & 7));
                        i++;
                    }
                }
            }
        }
    }

    private void applyMask(int m) {
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                boolean inv;
                switch (m) {
                    case 0: inv = (x + y) % 2 == 0; break;
                    case 1: inv = y % 2 == 0; break;
                    case 2: inv = x % 3 == 0; break;
                    case 3: inv = (x + y) % 3 == 0; break;
                    case 4: inv = (x / 3 + y / 2) % 2 == 0; break;
                    case 5: inv = x * y % 2 + x * y % 3 == 0; break;
                    case 6: inv = (x * y % 2 + x * y % 3) % 2 == 0; break;
                    default: inv = ((x + y) % 2 + x * y % 3) % 2 == 0; break;
                }
                if (!isFunction[y][x] && inv) modules[y][x] = !modules[y][x];
            }
        }
    }

    /** rules 1, 2 and 4 of the standard's penalty (enough to pick a good mask) */
    private int penalty() {
        int p = 0, dark = 0;
        for (int y = 0; y < size; y++) {
            int runX = 1, runY = 1;
            for (int x = 0; x < size; x++) {
                if (modules[y][x]) dark++;
                if (x > 0) {
                    if (modules[y][x] == modules[y][x - 1]) runX++;
                    else { if (runX >= 5) p += runX - 2; runX = 1; }
                    if (modules[x][y] == modules[x - 1][y]) runY++;
                    else { if (runY >= 5) p += runY - 2; runY = 1; }
                }
                if (x > 0 && y > 0) {
                    boolean c = modules[y][x];
                    if (c == modules[y - 1][x] && c == modules[y][x - 1] && c == modules[y - 1][x - 1]) p += 3;
                }
            }
            if (runX >= 5) p += runX - 2;
            if (runY >= 5) p += runY - 2;
        }
        int total = size * size;
        int k = (Math.abs(dark * 20 - total * 10) + total - 1) / total - 1;
        return p + Math.max(0, k) * 10;
    }
}
