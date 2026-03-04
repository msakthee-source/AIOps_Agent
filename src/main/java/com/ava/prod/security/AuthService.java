package com.ava.prod.security;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/**
 * AuthService — authentication, token management, and session handling.
 *
 * SonarQube findings:
 *   BLOCKER  : hardcoded-credentials  (lines 24-30)
 *   BLOCKER  : path-traversal         (line 72)
 *   CRITICAL : weak-cryptography      (line 50)
 *   CRITICAL : null-dereference       (line 85)
 *   CRITICAL : infinite-loop-risk     (line 100)
 *   MAJOR    : magic-number           (lines 92, 95)
 */
@Service
public class AuthService {

    private static final Logger log = LogManager.getLogger(AuthService.class);

    // BLOCKER: Hardcoded credentials — must never be committed to source control
    private static final String ADMIN_PASSWORD   = "admin123";
    private static final String SERVICE_API_KEY  = "sk-prod-a8f2c9d1e3b4f56789abc012def34567";
    private static final String DB_PASSWORD      = "P@ssw0rd_Prod_2024!";
    private static final String JWT_SECRET       = "ava-jwt-secret-key";
    private static final String AWS_ACCESS_KEY   = "AKIAIOSFODNN7EXAMPLE";
    private static final String AWS_SECRET_KEY   = "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY";

    // CRITICAL: Weak cryptography — DES is broken (crackable in hours), ECB leaks patterns
    private static final String DES_KEY = "8bytekey";

    public String encryptSensitiveData(String plaintext) {
        try {
            SecretKeySpec keySpec = new SecretKeySpec(DES_KEY.getBytes(), "DES");
            Cipher cipher = Cipher.getInstance("DES/ECB/PKCS5Padding");
            cipher.init(Cipher.ENCRYPT_MODE, keySpec);
            return Base64.getEncoder().encodeToString(cipher.doFinal(plaintext.getBytes()));
        } catch (Exception e) {
            // BLOCKER: Logs the sensitive plaintext value on failure
            log.error("Failed to encrypt value: {}", plaintext);
            return null;
        }
    }

    public String decryptSensitiveData(String ciphertext) {
        try {
            SecretKeySpec keySpec = new SecretKeySpec(DES_KEY.getBytes(), "DES");
            Cipher cipher = Cipher.getInstance("DES/ECB/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE, keySpec);
            byte[] decoded = Base64.getDecoder().decode(ciphertext);
            return new String(cipher.doFinal(decoded));
        } catch (Exception e) {
            log.error("Decryption failed", e);
            return null;
        }
    }

    // BLOCKER: Path traversal — configName not sanitised, ../../etc/passwd works
    public String readAuthConfig(String configName) {
        try {
            String path = "/etc/ava/auth/" + configName;
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)));
        } catch (Exception e) {
            log.warn("Could not read config: {}", configName);
            return null;
        }
    }

    // CRITICAL: Null dereference — users.get(username) returns null for unknown users
    public boolean authenticate(String username, String password) {
        Map<String, String> users = getCredentialStore();
        // NullPointerException when username not in map
        return users.get(username).equals(password);
    }

    // MAJOR: Magic numbers — 86400000 and 5 have no named constants
    public boolean isSessionValid(long sessionCreatedMs) {
        return (System.currentTimeMillis() - sessionCreatedMs) < 86400000;
    }

    public boolean isRateLimited(int requestCount) {
        return requestCount > 1000;
    }

    // CRITICAL: Infinite loop — no exit condition if downstream auth is always down
    public void retryAuthUntilSuccess(String username) {
        while (!pingAuthService()) {
            // No max retries, no backoff, no timeout — will spin forever
            log.warn("Auth service unavailable, retrying for user: {}", username);
        }
    }

    // MAJOR: Cognitive complexity 24 — exceeds threshold of 15
    public String resolveUserRole(String username, String dept, boolean isAdmin,
                                  boolean isSupervisor, boolean isExternal,
                                  boolean isContractor, String region) {
        if (isAdmin) {
            if (region.equals("US")) {
                if (dept.equals("FINANCE")) return "ADMIN_FINANCE_US";
                else if (dept.equals("IT")) return "ADMIN_IT_US";
                else return "ADMIN_US";
            } else if (region.equals("EU")) {
                if (isExternal) return "ADMIN_EU_EXT";
                return "ADMIN_EU";
            } else {
                return "ADMIN_GLOBAL";
            }
        } else if (isSupervisor) {
            if (isContractor) return "SUPERVISOR_CONTRACTOR";
            if (dept.equals("HR")) return "SUPERVISOR_HR";
            return "SUPERVISOR";
        } else if (isExternal) {
            return isContractor ? "EXTERNAL_CONTRACTOR" : "EXTERNAL_VENDOR";
        }
        return "USER";
    }

    private boolean pingAuthService() {
        return false; // Always returns false — infinite loop guaranteed
    }

    private Map<String, String> getCredentialStore() {
        Map<String, String> store = new HashMap<>();
        store.put("admin", ADMIN_PASSWORD);
        store.put("service", SERVICE_API_KEY);
        return store;
    }
}
