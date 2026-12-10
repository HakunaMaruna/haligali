package com.haligali.messenger.util;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Encrypted container for backup payload.
 * Format: MAGIC + VERSION(1) + SALT(16) + IV(12) + AES-GCM ciphertext.
 */
public final class BackupFormat {
    public static final String MAGIC = "HGBACKUP1";
    public static final int VERSION = 1;
    static final int SALT_LEN = 16;
    static final int IV_LEN = 12;
    static final int ITERATIONS = 120000;
    static final int KEY_BITS = 256;
    private static final int GCM_TAG_BITS = 128;

    public static final class InvalidBackupException extends Exception {
        public InvalidBackupException(String m) { super(m); }
        public InvalidBackupException(String m, Throwable c) { super(m, c); }
    }

    private BackupFormat() {}

    public static byte[] encrypt(byte[] plainZip, char[] password) throws Exception {
        if (plainZip == null) throw new IllegalArgumentException("plainZip == null");
        if (password == null || password.length == 0) throw new IllegalArgumentException("password required");
        byte[] salt = new byte[SALT_LEN];
        byte[] iv = new byte[IV_LEN];
        SecureRandom rnd = new SecureRandom();
        rnd.nextBytes(salt);
        rnd.nextBytes(iv);
        SecretKeySpec key = deriveKey(password, salt);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
        byte[] cipher = c.doFinal(plainZip);
        byte[] magic = MAGIC.getBytes(StandardCharsets.US_ASCII);
        ByteArrayOutputStream out = new ByteArrayOutputStream(magic.length + 1 + SALT_LEN + IV_LEN + cipher.length);
        out.write(magic);
        out.write(VERSION);
        out.write(salt);
        out.write(iv);
        out.write(cipher);
        return out.toByteArray();
    }

    public static byte[] decrypt(byte[] container, char[] password) throws Exception {
        if (container == null) throw new InvalidBackupException("empty backup");
        if (password == null || password.length == 0) throw new InvalidBackupException("password required");
        byte[] magic = MAGIC.getBytes(StandardCharsets.US_ASCII);
        int header = magic.length + 1 + SALT_LEN + IV_LEN;
        if (container.length < header + 16) throw new InvalidBackupException("backup too short");
        for (int i = 0; i < magic.length; i++) {
            if (container[i] != magic[i]) throw new InvalidBackupException("not a HaliGali backup");
        }
        int ver = container[magic.length] & 0xFF;
        if (ver != VERSION) throw new InvalidBackupException("unsupported backup version: " + ver);
        int off = magic.length + 1;
        byte[] salt = Arrays.copyOfRange(container, off, off + SALT_LEN); off += SALT_LEN;
        byte[] iv = Arrays.copyOfRange(container, off, off + IV_LEN); off += IV_LEN;
        byte[] cipher = Arrays.copyOfRange(container, off, container.length);
        try {
            SecretKeySpec key = deriveKey(password, salt);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            return c.doFinal(cipher);
        } catch (GeneralSecurityException e) {
            throw new InvalidBackupException("wrong password or corrupted backup", e);
        }
    }

    private static SecretKeySpec deriveKey(char[] password, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password, salt, ITERATIONS, KEY_BITS);
        try {
            SecretKeyFactory f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            byte[] key = f.generateSecret(spec).getEncoded();
            return new SecretKeySpec(key, "AES");
        } finally {
            spec.clearPassword();
        }
    }
}
