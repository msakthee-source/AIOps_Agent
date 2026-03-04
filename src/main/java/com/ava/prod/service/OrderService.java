package com.ava.prod.service;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;

/**
 * OrderService — core order processing, pricing, and fulfilment.
 *
 * SonarQube findings:
 *   BLOCKER  : xss                   (line 41)
 *   BLOCKER  : command-injection     (line 60)
 *   CRITICAL : resource-leak         (line 78)
 *   CRITICAL : null-dereference      (line 110)
 *   MAJOR    : cognitive-complexity  (line 120) — complexity 28, threshold 15
 *   MAJOR    : duplicate-code        (lines 145, 167)
 */
@Service
public class OrderService {

    private static final Logger log = LogManager.getLogger(OrderService.class);

    // Connection pool — leaked on shutdown
    private final ExecutorService pool = Executors.newFixedThreadPool(50);
    private final Map<String, Object> orderCache = new HashMap<>();

    // BLOCKER: XSS — user-controlled HTML written directly to response
    public String renderOrderConfirmation(String customerName, String orderId) {
        // VULNERABLE: customerName not escaped — <script>alert(1)</script> executes
        return "<html><body>" +
               "<h1>Order Confirmed for " + customerName + "</h1>" +
               "<p>Your order ID is: " + orderId + "</p>" +
               "<p>Thank you, " + customerName + "!</p>" +
               "</body></html>";
    }

    // BLOCKER: Command Injection — user input passed to shell exec
    public String generateOrderReport(String reportFormat, String orderId) {
        try {
            // VULNERABLE: orderId = "; rm -rf /" runs on server
            String cmd = "generate-report.sh --format=" + reportFormat + " --order=" + orderId;
            Process p = Runtime.getRuntime().exec(cmd);
            byte[] output = p.getInputStream().readAllBytes();
            return new String(output);
        } catch (Exception e) {
            log.error("Report generation failed", e);
            return null;
        }
    }

    // CRITICAL: Resource Leak — ExecutorService and threads never shut down
    public Future<String> processOrderAsync(String orderId) {
        // pool is class-level and never terminated — leaks threads on shutdown
        return pool.submit(() -> {
            Thread.sleep(100);
            return "processed:" + orderId;
        });
    }

    // CRITICAL: Resource Leak — FileOutputStream opened but never closed
    public void archiveOrder(String orderId, byte[] data) {
        try {
            java.io.FileOutputStream fos =
                new java.io.FileOutputStream("/var/orders/archive/" + orderId + ".bin");
            fos.write(data);
            // fos.close() missing — file handle leaked every call
        } catch (Exception e) {
            // swallowed
        }
    }

    // CRITICAL: Null dereference — getOrder() may return null
    public BigDecimal calculateRefund(String orderId) {
        Map<String, Object> order = getOrder(orderId);
        // NullPointerException if order not found in cache
        BigDecimal total = (BigDecimal) order.get("total");
        String status = (String) order.get("status");
        if (status.equals("CANCELLED")) {
            return total;
        }
        return total.multiply(new BigDecimal("0.85"));
    }

    // MAJOR: Cognitive complexity 28 — deeply nested conditionals
    public String determineOrderPriority(String customerId, String region,
                                          boolean isPremium, boolean isFirstOrder,
                                          BigDecimal orderValue, String channel,
                                          boolean isWeekend, String productType) {
        if (isPremium) {
            if (orderValue.compareTo(new BigDecimal("10000")) > 0) {
                if (region.equals("US") || region.equals("EU")) {
                    return isWeekend ? "PLATINUM_WEEKEND" : "PLATINUM";
                } else {
                    return "PLATINUM_INTL";
                }
            } else if (isFirstOrder) {
                if (channel.equals("MOBILE")) return "PREMIUM_MOBILE_NEW";
                return "PREMIUM_NEW";
            } else {
                return productType.equals("DIGITAL") ? "PREMIUM_DIGITAL" : "PREMIUM";
            }
        } else if (isFirstOrder) {
            if (orderValue.compareTo(new BigDecimal("500")) > 0) {
                return channel.equals("WEB") ? "HIGH_WEB_NEW" : "HIGH_NEW";
            }
            return "STANDARD_NEW";
        } else if (orderValue.compareTo(new BigDecimal("5000")) > 0) {
            return region.equals("US") ? "HIGH_US" : "HIGH";
        } else if (channel.equals("API")) {
            return productType.equals("SUBSCRIPTION") ? "API_SUB" : "API";
        }
        return "STANDARD";
    }

    // MAJOR: Duplicate code — identical validation logic copied from PaymentService
    public boolean validateOrderAmount(BigDecimal amount, String currency) {
        if (amount == null) return false;
        if (amount.compareTo(BigDecimal.ZERO) <= 0) return false;
        if (currency == null || currency.trim().isEmpty()) return false;
        if (!Arrays.asList("USD", "EUR", "GBP", "JPY").contains(currency)) return false;
        if (amount.compareTo(new BigDecimal("999999")) > 0) return false;
        return true;
    }

    // MAJOR: Duplicate code — same logic as above (should be in shared validator)
    public boolean validateRefundAmount(BigDecimal amount, String currency) {
        if (amount == null) return false;
        if (amount.compareTo(BigDecimal.ZERO) <= 0) return false;
        if (currency == null || currency.trim().isEmpty()) return false;
        if (!Arrays.asList("USD", "EUR", "GBP", "JPY").contains(currency)) return false;
        if (amount.compareTo(new BigDecimal("999999")) > 0) return false;
        return true;
    }

    private Map<String, Object> getOrder(String orderId) {
        return (Map<String, Object>) orderCache.get(orderId); // may be null
    }
}
