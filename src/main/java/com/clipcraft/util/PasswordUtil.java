
package com.clipcraft.util;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * Cryptographic password utility using PBKDF2WithHmacSHA256 (210,000 iterations),
 * per-user random 16-byte salts, and constant-time hash verification.
 */
public class PasswordUtil {

    private static final int ITERATIONS = 210000;
    private static final int KEY_LENGTH = 256;
    private static final int SALT_LENGTH = 16;

    // Generate a random salt
    public static String generateSalt() {

        byte[] salt = new byte[SALT_LENGTH];

        SecureRandom random = new SecureRandom();
        random.nextBytes(salt);

        return Base64.getEncoder().encodeToString(salt);
    }

    // Generate password hash
    public static String hashPassword(
            char[] password, String saltString)
            throws GeneralSecurityException {

        byte[] salt =
                Base64.getDecoder().decode(saltString);

        PBEKeySpec spec = new PBEKeySpec(
                password,
                salt,
                ITERATIONS,
                KEY_LENGTH
        );

        try {

            SecretKeyFactory factory =
                    SecretKeyFactory.getInstance(
                            "PBKDF2WithHmacSHA256"
                    );

            byte[] hash = factory
                    .generateSecret(spec)
                    .getEncoded();

            return Base64.getEncoder()
                    .encodeToString(hash);

        } finally {
            spec.clearPassword();
        }
    }

    // Verify password during login
    public static boolean verifyPassword(
            char[] password,
            String storedHash,
            String storedSalt)
            throws GeneralSecurityException {

        String newHash =
                hashPassword(password, storedSalt);

        byte[] expected =
                Base64.getDecoder().decode(storedHash);

        byte[] actual =
                Base64.getDecoder().decode(newHash);

        return MessageDigest.isEqual(expected, actual);
    }
}

