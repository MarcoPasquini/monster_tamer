import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * Generates an OpenBSD {@code $2a$} bcrypt hash from a secret read on standard input.
 *
 * <p>Uses only the Java standard library so secret generation works uniformly on developer
 * machines, GitHub Actions runners, and JDK-only deployment containers without external tools.
 */
public final class BcryptHash {
    private static final int DEFAULT_COST = 10;
    private static final int MAX_PASSWORD_BYTES = 72;
    private static final int SALT_BYTES = 16;
    private static final int HASH_BYTES = 23;
    private static final char[] BCRYPT_BASE64 =
        "./ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789".toCharArray();
    private static final byte[] MAGIC_CIPHERTEXT =
        "OrpheanBeholderScryDoubt".getBytes(StandardCharsets.US_ASCII);

    private BcryptHash() {}

    public static void main(String[] args) throws IOException {
        int cost = args.length > 0 ? Integer.parseInt(args[0]) : DEFAULT_COST;
        if (cost < 4 || cost > 31) {
            throw new IllegalArgumentException("bcrypt cost must be between 4 and 31");
        }
        String raw = new String(System.in.readAllBytes(), StandardCharsets.UTF_8);
        String secret = raw.replaceAll("[\\r\\n]+$", "");
        if (secret.isEmpty()) {
            throw new IllegalArgumentException("Secret on stdin must not be empty");
        }
        byte[] salt = new byte[SALT_BYTES];
        new SecureRandom().nextBytes(salt);
        System.out.println(hash(secret, cost, salt));
    }

    static String hash(String password, int cost, byte[] salt) {
        if (salt.length != SALT_BYTES) {
            throw new IllegalArgumentException("Salt must be 16 bytes");
        }
        byte[] utf8 = password.getBytes(StandardCharsets.UTF_8);
        int keyLen = Math.min(utf8.length + 1, MAX_PASSWORD_BYTES);
        byte[] key = Arrays.copyOf(utf8, keyLen);
        if (utf8.length < MAX_PASSWORD_BYTES) {
            key[utf8.length] = 0;
        }

        int[] p = new int[18];
        int[][] s = new int[4][256];
        initPiConstants(p, s);

        enhanceKey(p, s, salt, key);
        int rounds = 1 << cost;
        for (int i = 0; i < rounds; i++) {
            expandKey(p, s, key);
            expandKey(p, s, salt);
        }

        int[] cdata = new int[6];
        for (int i = 0; i < 6; i++) {
            cdata[i] = readWord(MAGIC_CIPHERTEXT, i * 4);
        }
        for (int round = 0; round < 64; round++) {
            for (int block = 0; block < 6; block += 2) {
                encipher(p, s, cdata, block);
            }
        }

        byte[] output = new byte[24];
        for (int i = 0; i < 6; i++) {
            int w = cdata[i];
            output[i * 4] = (byte) (w >>> 24);
            output[i * 4 + 1] = (byte) (w >>> 16);
            output[i * 4 + 2] = (byte) (w >>> 8);
            output[i * 4 + 3] = (byte) w;
        }

        return String.format("$2a$%02d$%s%s", cost, encodeBase64(salt, SALT_BYTES), encodeBase64(output, HASH_BYTES));
    }

    private static void enhanceKey(int[] p, int[][] s, byte[] salt, byte[] key) {
        int keyOff = 0;
        for (int i = 0; i < p.length; i++) {
            int word = 0;
            for (int b = 0; b < 4; b++) {
                word = (word << 8) | (key[keyOff] & 0xff);
                keyOff = (keyOff + 1) % key.length;
            }
            p[i] ^= word;
        }

        int[] lr = new int[2];
        int saltOff = 0;
        for (int i = 0; i < p.length; i += 2) {
            lr[0] ^= nextCyclicWord(salt, saltOff);
            saltOff = (saltOff + 4) % salt.length;
            lr[1] ^= nextCyclicWord(salt, saltOff);
            saltOff = (saltOff + 4) % salt.length;
            encipher(p, s, lr, 0);
            p[i] = lr[0];
            p[i + 1] = lr[1];
        }
        for (int box = 0; box < 4; box++) {
            for (int i = 0; i < 256; i += 2) {
                lr[0] ^= nextCyclicWord(salt, saltOff);
                saltOff = (saltOff + 4) % salt.length;
                lr[1] ^= nextCyclicWord(salt, saltOff);
                saltOff = (saltOff + 4) % salt.length;
                encipher(p, s, lr, 0);
                s[box][i] = lr[0];
                s[box][i + 1] = lr[1];
            }
        }
    }

    private static void expandKey(int[] p, int[][] s, byte[] data) {
        int off = 0;
        for (int i = 0; i < p.length; i++) {
            int word = 0;
            for (int b = 0; b < 4; b++) {
                word = (word << 8) | (data[off] & 0xff);
                off = (off + 1) % data.length;
            }
            p[i] ^= word;
        }
        int[] lr = new int[2];
        for (int i = 0; i < p.length; i += 2) {
            encipher(p, s, lr, 0);
            p[i] = lr[0];
            p[i + 1] = lr[1];
        }
        for (int box = 0; box < 4; box++) {
            for (int i = 0; i < 256; i += 2) {
                encipher(p, s, lr, 0);
                s[box][i] = lr[0];
                s[box][i + 1] = lr[1];
            }
        }
    }

    private static void encipher(int[] p, int[][] s, int[] lr, int off) {
        int l = lr[off];
        int r = lr[off + 1];
        for (int i = 0; i < 16; i += 2) {
            l ^= p[i];
            r ^= f(s, l);
            r ^= p[i + 1];
            l ^= f(s, r);
        }
        l ^= p[16];
        r ^= p[17];
        lr[off] = r;
        lr[off + 1] = l;
    }

    private static int f(int[][] s, int x) {
        int a = s[0][(x >>> 24) & 0xff];
        int b = s[1][(x >>> 16) & 0xff];
        int c = s[2][(x >>> 8) & 0xff];
        int d = s[3][x & 0xff];
        return ((a + b) ^ c) + d;
    }

    private static int nextCyclicWord(byte[] bytes, int off) {
        int word = 0;
        for (int i = 0; i < 4; i++) {
            word = (word << 8) | (bytes[(off + i) % bytes.length] & 0xff);
        }
        return word;
    }

    private static int readWord(byte[] bytes, int off) {
        return ((bytes[off] & 0xff) << 24)
            | ((bytes[off + 1] & 0xff) << 16)
            | ((bytes[off + 2] & 0xff) << 8)
            | (bytes[off + 3] & 0xff);
    }

    private static String encodeBase64(byte[] data, int len) {
        StringBuilder out = new StringBuilder();
        int off = 0;
        while (off < len) {
            int c1 = data[off++] & 0xff;
            out.append(BCRYPT_BASE64[(c1 >>> 2) & 0x3f]);
            c1 = (c1 & 0x03) << 4;
            if (off >= len) {
                out.append(BCRYPT_BASE64[c1 & 0x3f]);
                break;
            }
            int c2 = data[off++] & 0xff;
            c1 |= (c2 >>> 4) & 0x0f;
            out.append(BCRYPT_BASE64[c1 & 0x3f]);
            c1 = (c2 & 0x0f) << 2;
            if (off >= len) {
                out.append(BCRYPT_BASE64[c1 & 0x3f]);
                break;
            }
            int c3 = data[off++] & 0xff;
            c1 |= (c3 >>> 6) & 0x03;
            out.append(BCRYPT_BASE64[c1 & 0x3f]);
            out.append(BCRYPT_BASE64[c3 & 0x3f]);
        }
        return out.toString();
    }

    /**
     * Computes Blowfish's initial P-array and S-boxes from the fractional hexadecimal digits of pi
     * using Machin's formula: pi / 4 = 4 * arctan(1/5) - arctan(1/239).
     */
    private static void initPiConstants(int[] p, int[][] s) {
        int words = 18 + 4 * 256; // 1042 32-bit words
        int bits = words * 32;
        int guard = 64;
        BigInteger scale = BigInteger.ONE.shiftLeft(bits + guard);
        BigInteger pi = arctanInv(5, scale).shiftLeft(4).subtract(arctanInv(239, scale).shiftLeft(2));
        BigInteger fractional = pi.shiftRight(guard).and(BigInteger.ONE.shiftLeft(bits).subtract(BigInteger.ONE));

        byte[] raw = fractional.toByteArray();
        byte[] padded = new byte[words * 4];
        if (raw.length >= padded.length) {
            System.arraycopy(raw, raw.length - padded.length, padded, 0, padded.length);
        } else {
            System.arraycopy(raw, 0, padded, padded.length - raw.length, raw.length);
        }

        int wordIdx = 0;
        for (int i = 0; i < 18; i++) {
            p[i] = readWord(padded, (wordIdx++) * 4);
        }
        for (int box = 0; box < 4; box++) {
            for (int i = 0; i < 256; i++) {
                s[box][i] = readWord(padded, (wordIdx++) * 4);
            }
        }
        if (p[0] != 0x243f6a88 || p[17] != 0x8979fb1b || s[0][0] != 0xd1310ba6 || s[3][255] != 0x3ac372e6) {
            throw new IllegalStateException("Blowfish pi constant initialization self-check failed");
        }
    }

    private static BigInteger arctanInv(int invX, BigInteger scale) {
        BigInteger invXBig = BigInteger.valueOf(invX);
        BigInteger invXSq = invXBig.multiply(invXBig);
        BigInteger power = scale.divide(invXBig);
        BigInteger sum = power;
        boolean subtract = true;
        for (int denom = 3; ; denom += 2) {
            power = power.divide(invXSq);
            BigInteger term = power.divide(BigInteger.valueOf(denom));
            if (term.signum() == 0) {
                break;
            }
            sum = subtract ? sum.subtract(term) : sum.add(term);
            subtract = !subtract;
        }
        return sum;
    }
}
