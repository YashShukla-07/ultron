import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.security.spec.KeySpec;
import java.util.List;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * crypto.encrypt / crypto.decrypt - password-based file encryption with AES-256-GCM. The key is
 * derived from the passphrase with PBKDF2 (210k iterations, SHA-256), a fresh 16-byte salt and
 * 12-byte nonce per file. On-disk layout: MAGIC(4) | salt(16) | nonce(12) | ciphertext+tag.
 * Fills the "no encryption/decryption utilities" gap. WRITE (produces a file). Authenticated: a
 * wrong passphrase or any tampering fails the GCM tag check instead of returning garbage.
 */
public class CryptoTool implements Tool {

    private static final byte[] MAGIC = {'V','Y','M','1'};
    private static final int SALT = 16, NONCE = 12, TAG_BITS = 128, ITER = 210_000, KEY_BITS = 256;

    private final boolean decryptMode;
    private final FileAccess access;

    public CryptoTool(FileAccess access, boolean decryptMode) {
        this.access = access; this.decryptMode = decryptMode;
    }

    public String name() { return decryptMode ? "crypto.decrypt" : "crypto.encrypt"; }

    public String description() {
        return decryptMode
            ? "Decrypt a file that was encrypted with crypto.encrypt. Args: input path, passphrase, "
              + "optional output path (default: strips the .vyomenc suffix). Fails loudly on a wrong passphrase."
            : "Encrypt a file with AES-256-GCM using a passphrase (PBKDF2-derived key). Args: input path, "
              + "passphrase, optional output path (default: input + '.vyomenc'). The source file is left intact.";
    }

    public List<String> argNames() { return List.of("input", "passphrase", "output"); }
    public List<String> requiredArgs() { return List.of("input", "passphrase"); }
    public Risk risk() { return Risk.WRITE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String input = Proc.str(args, "input");
        String pass  = Proc.str(args, "passphrase");
        if (input == null || pass == null) return ToolResult.fail("need 'input' and 'passphrase'");
        Path inP = access.resolve(input);
        if (inP == null || !Files.isRegularFile(inP)) return ToolResult.fail("input not found: " + input);

        String outArg = Proc.str(args, "output");
        try {
            byte[] data = Files.readAllBytes(inP);
            return decryptMode ? decrypt(inP, data, pass, outArg) : encrypt(inP, data, pass, outArg);
        } catch (javax.crypto.AEADBadTagException e) {
            return ToolResult.fail("decryption failed: wrong passphrase or the file was tampered with");
        } catch (Exception e) {
            return ToolResult.fail("crypto error: " + e.getMessage());
        }
    }

    private ToolResult encrypt(Path in, byte[] plain, String pass, String outArg) throws Exception {
        SecureRandom rng = new SecureRandom();
        byte[] salt = new byte[SALT]; rng.nextBytes(salt);
        byte[] nonce = new byte[NONCE]; rng.nextBytes(nonce);
        SecretKey key = deriveKey(pass, salt);

        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
        byte[] ct = c.doFinal(plain);

        byte[] blob = new byte[MAGIC.length + SALT + NONCE + ct.length];
        int off = 0;
        System.arraycopy(MAGIC, 0, blob, off, MAGIC.length); off += MAGIC.length;
        System.arraycopy(salt, 0, blob, off, SALT); off += SALT;
        System.arraycopy(nonce, 0, blob, off, NONCE); off += NONCE;
        System.arraycopy(ct, 0, blob, off, ct.length);

        Path out = outArg != null ? Path.of(outArg) : in.resolveSibling(in.getFileName() + ".vyomenc");
        Files.write(out, blob);
        return ToolResult.ok("encrypted -> " + out);
    }

    private ToolResult decrypt(Path in, byte[] blob, String pass, String outArg) throws Exception {
        if (blob.length < MAGIC.length + SALT + NONCE)
            return ToolResult.fail("not a vyom-encrypted file (too short)");
        for (int i = 0; i < MAGIC.length; i++)
            if (blob[i] != MAGIC[i]) return ToolResult.fail("not a vyom-encrypted file (bad header)");

        int off = MAGIC.length;
        byte[] salt = java.util.Arrays.copyOfRange(blob, off, off + SALT); off += SALT;
        byte[] nonce = java.util.Arrays.copyOfRange(blob, off, off + NONCE); off += NONCE;
        byte[] ct = java.util.Arrays.copyOfRange(blob, off, blob.length);

        SecretKey key = deriveKey(pass, salt);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
        byte[] plain = c.doFinal(ct);   // throws AEADBadTagException on wrong key / tamper

        String name = in.getFileName().toString();
        Path out = outArg != null ? Path.of(outArg)
                 : in.resolveSibling(name.endsWith(".vyomenc") ? name.substring(0, name.length() - 8)
                                                               : name + ".dec");
        Files.write(out, plain);
        return ToolResult.ok("decrypted -> " + out);
    }

    private static SecretKey deriveKey(String pass, byte[] salt) throws Exception {
        SecretKeyFactory f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
        KeySpec spec = new PBEKeySpec(pass.toCharArray(), salt, ITER, KEY_BITS);
        return new SecretKeySpec(f.generateSecret(spec).getEncoded(), "AES");
    }
}
