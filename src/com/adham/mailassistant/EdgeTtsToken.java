package com.adham.mailassistant;

// Port of edge-tts 7.4.x Sec-MS-GEC v2 token (custom SHA-256 midstates + CS64).
public class EdgeTtsToken {
    private static final String TRUSTED = "6A5AA1D4EAFF4E9FB37E23D68491D6F4";
    private static final long WIN_EPOCH = 11644473600L;

    private static final int[] INITIAL = {
        0x6A09E667, 0xBB67AE85, 0x3C6EF372, 0xA54FF53A,
        0x510E527F, 0x9B05688C, 0x1F83D9AB, 0x5BE0CD19 };
    private static final int[] STATE = {
        0xFD9FBEA2, 0x91243CE7, 0xBE499094, 0xCD2E1E0A,
        0x6C006F49, 0x04BD35AB, 0xFEB0A7E4, 0x03EFFBD2 };
    private static final int[] SCHEDULE = {
        0xEB24BF9E, 0x1558691F, 0xA0C09EE2, 0x0CFA32BA,
        0xA622EE8C, 0xD1DD9491, 0xC0DD25A0, 0xF9E70AB6,
        0xF0C31573, 0x7058CE4E, 0x7188E606, 0x00E5AB33,
        0xD258B060, 0x72766564 };
    private static final int[] K = {
        0x428A2F98, 0x71374491, 0xB5C0FBCF, 0xE9B5DBA5, 0x3956C25B, 0x59F111F1, 0x923F82A4, 0xAB1C5ED5,
        0xD807AA98, 0x12835B01, 0x243185BE, 0x550C7DC3, 0x72BE5D74, 0x80DEB1FE, 0x9BDC06A7, 0xC19BF174,
        0xE49B69C1, 0xEFBE4786, 0x0FC19DC6, 0x240CA1CC, 0x2DE92C6F, 0x4A7484AA, 0x5CB0A9DC, 0x76F988DA,
        0x983E5152, 0xA831C66D, 0xB00327C8, 0xBF597FC7, 0xC6E00BF3, 0xD5A79147, 0x06CA6351, 0x14292967,
        0x27B70A85, 0x2E1B2138, 0x4D2C6DFC, 0x53380D13, 0x650A7354, 0x766A0ABB, 0x81C2C92E, 0x92722C85,
        0xA2BFE8A1, 0xA81A664B, 0xC24B8B70, 0xC76C51A3, 0xD192E819, 0xD6990624, 0xF40E3585, 0x106AA070,
        0x19A4C116, 0x1E376C08, 0x2748774C, 0x34B0BCB5, 0x391C0CB3, 0x4ED8AA4A, 0x5B9CCA4F, 0x682E6FF3,
        0x748F82EE, 0x78A5636F, 0x84C87814, 0x8CC70208, 0x90BEFFFA, 0xA4506CEB, 0xBEF9A3F7, 0xC67178F2 };
    private static final int[] KB; // block constants: K[0..13], ADJ, K[15..63]
    static {
        KB = new int[64];
        System.arraycopy(K, 0, KB, 0, 14);
        KB[14] = 0xC9DC06A7;
        System.arraycopy(K, 15, KB, 15, 49);
    }
    private static final int SIGMA0_ADJ = 0x059C0B80;
    private static final int SIGMA1_ADJ = 0x000B92C0;
    private static final int ADJUSTMENT = 0xC9DC06A7;

    private static final int[][] CS64_COEF = {
        {0xE82E91B1, 0xB32700D0}, {0x44DE24C6, 0x88DFF51D}, {0x3BEB65BC, 0x29514038},
        {0xC89C5933, 0xB328CBDF}, {0x8D1EC211, 0xD405B4D5}, {0x314EF5D5, 0x26E55F3C},
        {0xE92491B1, 0x607801C6}, {0xF0A5B9D5, 0x82B2C1FB}, {0x06064CF3, 0xFA51A3DA},
        {0xDA79FA60, 0x207CC464}, {0xBED20560, 0x3C3C74F3}, {0x89F9C9F8, 0xD2D14B61},
        {0x35FA38C6, 0xBB04A2C1}, {0xCB49E3C6, 0xC5626167} };
    private static final int CS64_FACTOR = 0x82893933;
    private static final int CS64_ADJ0 = 0xF2F90B1A;
    private static final int CS64_ADJ1 = 0x0B1A0000;

    public static String generate() {
        long ticks = System.currentTimeMillis() / 1000L + WIN_EPOCH;
        ticks -= ticks % 300;
        long filetime = ticks * 10000000L;
        byte[] data = (filetime + TRUSTED).getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        return cs64Hex(data) + "-" + shaHex(data);
    }

    private static int rol16(int v) { return (v << 16) | (v >>> 16); }
    private static int sigma0(int v) { return (v >>> 7) ^ (v << 25) ^ (v >>> 18) ^ (v << 14) ^ (v >>> 3); }
    private static int sigma1(int v) { return (v >>> 17) ^ (v << 15) ^ (v >>> 19) ^ (v << 13) ^ (v >>> 10); }
    private static int beInt(byte[] d, int off, int len) {
        int v = 0;
        for (int i = 0; i < len; i++) v = (v << 8) | (d[off + i] & 0xFF);
        return v;
    }

    private static int[] sha256Rounds(int[] state, int[] words, int firstRound, int[] constants) {
        int a = state[0], b = state[1], c = state[2], d = state[3], e = state[4], f = state[5], g = state[6], h = state[7];
        if (firstRound == 0) {
            for (int i = 0; i < 64; i++) {
                int t1 = h + (Integer.rotateRight(e, 6) ^ Integer.rotateRight(e, 11) ^ Integer.rotateRight(e, 25))
                    + (g ^ (e & (f ^ g))) + constants[i] + words[i];
                int t2 = (Integer.rotateRight(a, 2) ^ Integer.rotateRight(a, 13) ^ Integer.rotateRight(a, 22))
                    + ((a & b) | (c & (a | b)));
                h = g; g = f; f = e; e = d + t1; d = c; c = b; b = a; a = t1 + t2;
            }
        } else {
            int aligned = Math.min(64, ((firstRound + 7) / 8) * 8);
            for (int i = firstRound; i < aligned; i++) {
                int t1 = h + (Integer.rotateRight(e, 6) ^ Integer.rotateRight(e, 11) ^ Integer.rotateRight(e, 25))
                    + (g ^ (e & (f ^ g))) + constants[i] + words[i];
                int t2 = (Integer.rotateRight(a, 2) ^ Integer.rotateRight(a, 13) ^ Integer.rotateRight(a, 22))
                    + ((a & b) | (c & (a | b)));
                h = g; g = f; f = e; e = d + t1; d = c; c = b; b = a; a = t1 + t2;
            }
            for (int i = aligned; i < 64; i += 8) {
                int t1 = h + (Integer.rotateRight(e, 6) ^ Integer.rotateRight(e, 11) ^ Integer.rotateRight(e, 25))
                    + (g ^ (e & (f ^ g))) + constants[i] + words[i];
                int t2 = (Integer.rotateRight(a, 2) ^ Integer.rotateRight(a, 13) ^ Integer.rotateRight(a, 22))
                    + ((a & b) | (c & (a | b)));
                d = d + t1;
                h = t1 + t2;
                t1 = g + (Integer.rotateRight(d, 6) ^ Integer.rotateRight(d, 11) ^ Integer.rotateRight(d, 25))
                    + (f ^ (d & (e ^ f))) + constants[i + 1] + words[i + 1];
                c = c + t1;
                g = t1 + ((Integer.rotateRight(h, 2) ^ Integer.rotateRight(h, 13) ^ Integer.rotateRight(h, 22)) + ((h & a) | (b & (h | a))));
                t1 = f + (Integer.rotateRight(c, 6) ^ Integer.rotateRight(c, 11) ^ Integer.rotateRight(c, 25))
                    + (e ^ (c & (d ^ e))) + constants[i + 2] + words[i + 2];
                b = b + t1;
                f = t1 + ((Integer.rotateRight(g, 2) ^ Integer.rotateRight(g, 13) ^ Integer.rotateRight(g, 22)) + ((g & h) | (a & (g | h))));
                t1 = e + (Integer.rotateRight(b, 6) ^ Integer.rotateRight(b, 11) ^ Integer.rotateRight(b, 25))
                    + (d ^ (b & (c ^ d))) + constants[i + 3] + words[i + 3];
                a = a + t1;
                e = t1 + ((Integer.rotateRight(f, 2) ^ Integer.rotateRight(f, 13) ^ Integer.rotateRight(f, 22)) + ((f & g) | (h & (f | g))));
                t1 = d + (Integer.rotateRight(a, 6) ^ Integer.rotateRight(a, 11) ^ Integer.rotateRight(a, 25))
                    + (c ^ (a & (b ^ c))) + constants[i + 4] + words[i + 4];
                h = h + t1;
                d = t1 + ((Integer.rotateRight(e, 2) ^ Integer.rotateRight(e, 13) ^ Integer.rotateRight(e, 22)) + ((e & f) | (g & (e | f))));
                t1 = c + (Integer.rotateRight(h, 6) ^ Integer.rotateRight(h, 11) ^ Integer.rotateRight(h, 25))
                    + (b ^ (h & (a ^ b))) + constants[i + 5] + words[i + 5];
                g = g + t1;
                c = t1 + ((Integer.rotateRight(d, 2) ^ Integer.rotateRight(d, 13) ^ Integer.rotateRight(d, 22)) + ((d & e) | (f & (d | e))));
                t1 = b + (Integer.rotateRight(g, 6) ^ Integer.rotateRight(g, 11) ^ Integer.rotateRight(g, 25))
                    + (a ^ (g & (h ^ a))) + constants[i + 6] + words[i + 6];
                f = f + t1;
                b = t1 + ((Integer.rotateRight(c, 2) ^ Integer.rotateRight(c, 13) ^ Integer.rotateRight(c, 22)) + ((c & d) | (e & (c | d))));
                t1 = a + (Integer.rotateRight(f, 6) ^ Integer.rotateRight(f, 11) ^ Integer.rotateRight(f, 25))
                    + (h ^ (f & (g ^ h))) + constants[i + 7] + words[i + 7];
                e = e + t1;
                a = t1 + ((Integer.rotateRight(b, 2) ^ Integer.rotateRight(b, 13) ^ Integer.rotateRight(b, 22)) + ((b & c) | (d & (b | c))));
            }
        }
        return new int[]{a, b, c, d, e, f, g, h};
    }

    private static int[] sha256Init(byte[] data) {
        int[] words = new int[64];
        words[14] = beInt(data, 0, 3);
        words[15] = beInt(data, 3, 4);
        for (int i = 16; i < 30; i++) {
            int value = SCHEDULE[i - 16];
            if (i - 2 >= 14) value += (i == 16) ? (sigma1(words[14]) ^ SIGMA1_ADJ) : sigma1(words[i - 2]);
            if (i - 7 >= 14) value += words[i - 7];
            if (i - 15 >= 14) value += (i == 29) ? (sigma0(words[14]) ^ SIGMA0_ADJ) : sigma0(words[i - 15]);
            words[i] = value;
        }
        words[30] = sigma1(words[28]) + words[23] + sigma0(words[15]) + words[14] + ADJUSTMENT - K[14];
        expand(words, 31);
        int[] working = sha256Rounds(STATE, words, 14, KB);
        int[] out = new int[8];
        for (int i = 0; i < 8; i++) out[i] = INITIAL[i] + working[i];
        return out;
    }

    private static void expand(int[] words, int from) {
        for (int i = from; i < 64; i++)
            words[i] = sigma1(words[i - 2]) + words[i - 7] + sigma0(words[i - 15]) + words[i - 16];
    }

    private static byte[] sha256Digest(byte[] data) {
        int length = 57 + data.length;
        java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
        buf.write(data, 7, data.length - 7);
        buf.write(0x80);
        int zeros = ((55 - length) % 64 + 64) % 64;
        for (int i = 0; i < zeros; i++) buf.write(0);
        long bits = (long) length * 8;
        for (int i = 7; i >= 0; i--) buf.write((int) (bits >> (8 * i)) & 0xFF);
        byte[] padded = buf.toByteArray();
        int[] state = sha256Init(data);
        for (int off = 0; off < padded.length; off += 64) {
            int[] words = new int[64];
            for (int i = 0; i < 16; i++) words[i] = beInt(padded, off + i * 4, 4);
            expand(words, 16);
            int[] working = sha256Rounds(state, words, 0, K);
            for (int i = 0; i < 8; i++) state[i] += working[i];
        }
        byte[] digest = new byte[32];
        for (int i = 0; i < 8; i++) {
            digest[i * 4] = (byte) (state[i] >>> 24);
            digest[i * 4 + 1] = (byte) (state[i] >>> 16);
            digest[i * 4 + 2] = (byte) (state[i] >>> 8);
            digest[i * 4 + 3] = (byte) state[i];
        }
        return digest;
    }

    private static int leInt(byte[] d, int off) {
        return (d[off] & 0xFF) | ((d[off + 1] & 0xFF) << 8) | ((d[off + 2] & 0xFF) << 16) | ((d[off + 3] & 0xFF) << 24);
    }

    private static int[] cs64Digest(byte[] data, byte[] digest) {
        int keyA = leInt(digest, 0) | 1;
        int keyB = leInt(digest, 4) | 1;
        int[] factors = { keyA * CS64_FACTOR, keyB * CS64_FACTOR };
        java.util.List<Integer> terms = new java.util.ArrayList<Integer>();
        java.util.List<Integer> offsets = new java.util.ArrayList<Integer>();
        for (int i = 0; i < CS64_COEF.length; i++) { terms.add(CS64_COEF[i][0] * factors[i % 2]); offsets.add(CS64_COEF[i][1]); }
        // words of b"\x00" + data as little-endian ints, zero-padded, even count
        byte[] wd = new byte[1 + data.length];
        System.arraycopy(data, 0, wd, 1, data.length);
        int padded = (wd.length + 3) & ~3;
        java.util.List<Integer> words = new java.util.ArrayList<Integer>();
        for (int off = 0; off < padded; off += 4) {
            int v = 0;
            for (int j = 0; j < 4 && off + j < wd.length; j++) v |= (wd[off + j] & 0xFF) << (8 * j);
            words.add(v);
        }
        if (words.size() % 2 == 1) words.add(0);
        for (int i = 0; i < words.size(); i++) {
            int word = words.get(i);
            int term = word * ((i % 2 == 0) ? keyA : keyB);
            int offset = rol16(word) * ((i % 2 == 0) ? 0xEF0569FB : 0xC31713DB);
            if (i == 0) { term += CS64_ADJ0 * factors[0]; offset += CS64_ADJ1; }
            terms.add(term);
            offsets.add(offset);
        }
        int swapAcc = 0, swapLast = 0, state = 0, acc = 0;
        for (int i = 0; i < terms.size(); i += 2) {
            int x = terms.get(i), y = terms.get(i + 1);
            int t = rol16(offsets.get(i) + x);
            int q = t * 0x76F50F34;
            swapAcc += rol16(q) * 0xC3EFEA97 + q;
            t = rol16(offsets.get(i + 1) + y);
            q = t * 0x1881CE3C;
            swapLast = rol16(q) * 0x35BD1EC9 + q;
            swapAcc = swapAcc + swapLast;

            state = state * keyA + x;
            state = rol16(state) * 0xCF98B111;
            state = rol16(state) * 0x87085B9F;
            state = rol16(state) * 0x12CEB96D;
            state = rol16(state) * 0x257E1D83;
            acc += state;
            t = state * keyB + y;
            t = rol16(t) * 0xA27416F5;
            t = rol16(t) * 0xD38396FF;
            state = rol16(rol16(t) * 0x7C932B89) * 0xBFA49F69;
            acc = acc + state;
        }
        return new int[]{ swapLast ^ state, swapAcc ^ acc };
    }

    private static String toHex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format(java.util.Locale.US, "%02X", x));
        return sb.toString();
    }

    static String shaHex(byte[] data) { return toHex(sha256Digest(data)); }

    static String cs64Hex(byte[] data) {
        int[] r = cs64Digest(data, sha256Digest(data));
        byte[] packed = new byte[8];
        for (int i = 0; i < 2; i++) {
            packed[i * 4] = (byte) r[i];
            packed[i * 4 + 1] = (byte) (r[i] >>> 8);
            packed[i * 4 + 2] = (byte) (r[i] >>> 16);
            packed[i * 4 + 3] = (byte) (r[i] >>> 24);
        }
        return toHex(packed);
    }
}
