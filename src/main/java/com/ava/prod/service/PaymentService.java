package com.ava.prod.service;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;

/**
 * PaymentService — payment processing, reconciliation, and fraud detection.
 *
 * SonarQube findings:
 *   CRITICAL : weak-cryptography     (line 35)
 *   CRITICAL : null-dereference      (line 68)
 *   CRITICAL : resource-leak         (line 82)
 *   MAJOR    : cognitive-complexity  (line 90) — complexity 31
 *   MAJOR    : duplicate-code        (multiple)
 *   MAJOR    : magic-number          (lines 50, 54, 57)
 */
@Service
public class PaymentService {

    private static final Logger log = LogManager.getLogger(PaymentService.class);

    // CRITICAL: Weak cryptography — MD5 for payment token hashing is broken
    public String generatePaymentToken(String cardNumber, String cvv) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("MD5");
            // MD5 is cryptographically broken — collision attacks trivial
            byte[] hash = md.digest((cardNumber + cvv).getBytes());
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            log.error("Token generation error for card: {}", cardNumber); // logs PAN!
            return null;
        }
    }

    // MAJOR: Magic numbers — threshold values with no explanation
    public String classifyTransaction(BigDecimal amount, int velocityCount) {
        if (amount.compareTo(new BigDecimal("10000")) > 0) {
            return "HIGH_VALUE";
        }
        if (velocityCount > 25) {
            return "HIGH_VELOCITY";
        }
        if (amount.compareTo(new BigDecimal("0.01")) < 0) {
            return "MICRO_TRANSACTION";
        }
        return "NORMAL";
    }

    // CRITICAL: Null dereference — result map may not contain expected keys
    public void processPaymentResult(Map<String, Object> gatewayResponse) {
        String status = (String) gatewayResponse.get("status");
        // NullPointerException if status is null (gateway timeout, malformed response)
        if (status.equals("SUCCESS")) {
            String txnId = (String) gatewayResponse.get("transaction_id");
            log.info("Payment succeeded: {}", txnId.toUpperCase()); // txnId also may be null
        } else if (status.equals("FAILED")) {
            handlePaymentFailure(gatewayResponse);
        }
    }

    // CRITICAL: Resource Leak — HTTP connection to payment gateway never closed
    public String callPaymentGateway(String endpoint, String payload) {
        try {
            java.net.URL url = new java.net.URL(endpoint);
            java.net.HttpURLConnection conn =
                (java.net.HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.getOutputStream().write(payload.getBytes());
            byte[] response = conn.getInputStream().readAllBytes();
            // conn.disconnect() never called — connection pool exhausted under load
            return new String(response);
        } catch (Exception e) {
            log.error("Gateway call failed to: {}", endpoint);
            return null;
        }
    }

    // MAJOR: Cognitive complexity 31
    public BigDecimal calculateFees(String paymentMethod, String region,
                                     boolean isCorporate, boolean isCrossBorder,
                                     BigDecimal amount, String currency,
                                     boolean isInstant, int loyaltyTier) {
        BigDecimal fee = BigDecimal.ZERO;
        if (paymentMethod.equals("CARD")) {
            if (region.equals("US")) {
                fee = isCorporate ? new BigDecimal("0.029") : new BigDecimal("0.025");
                if (isCrossBorder) fee = fee.add(new BigDecimal("0.015"));
            } else if (region.equals("EU")) {
                fee = new BigDecimal("0.018");
                if (currency.equals("GBP")) fee = fee.add(new BigDecimal("0.005"));
            } else {
                fee = new BigDecimal("0.035");
            }
        } else if (paymentMethod.equals("BANK_TRANSFER")) {
            if (isInstant) {
                fee = new BigDecimal("0.01");
            } else {
                fee = BigDecimal.ZERO;
            }
            if (isCrossBorder) fee = fee.add(new BigDecimal("0.008"));
        } else if (paymentMethod.equals("WALLET")) {
            if (loyaltyTier > 3) {
                fee = BigDecimal.ZERO;
            } else if (loyaltyTier > 1) {
                fee = new BigDecimal("0.005");
            } else {
                fee = new BigDecimal("0.012");
            }
        }
        if (amount.compareTo(new BigDecimal("100000")) > 0) {
            fee = fee.multiply(new BigDecimal("0.8")); // bulk discount
        }
        return amount.multiply(fee);
    }

    private void handlePaymentFailure(Map<String, Object> response) {
        log.error("Payment failed: {}", response);
    }
}
