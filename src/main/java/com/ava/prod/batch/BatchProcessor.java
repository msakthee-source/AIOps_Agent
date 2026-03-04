package com.ava.prod.batch;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.*;
import java.nio.file.*;
import java.sql.*;
import java.util.*;

/**
 * BatchProcessor — scheduled jobs for order reconciliation and reporting.
 *
 * SonarQube findings:
 *   CRITICAL : infinite-loop-risk    (line 44)
 *   CRITICAL : resource-leak         (lines 67, 88)
 *   MAJOR    : cognitive-complexity  (line 105) — complexity 22
 *   MAJOR    : exception-swallowed   (multiple)
 *   MAJOR    : magic-number          (multiple)
 */
@Component
public class BatchProcessor {

    private static final Logger log = LogManager.getLogger(BatchProcessor.class);

    // DB credentials hardcoded — BLOCKER
    private static final String DB_URL  = "jdbc:postgresql://prod-db-01:5432/avadb";
    private static final String DB_USER = "ava_app";
    private static final String DB_PASS = "Pr0d_DB_P@ss2024";

    // CRITICAL: Infinite loop — no exit condition if queue never empties
    @Scheduled(fixedRate = 30000)
    public void processOrderQueue() {
        List<String> queue = fetchPendingOrders();
        int processed = 0;
        // VULNERABLE: if fetchPendingOrders() keeps returning items (bug in query),
        // this loop never exits — blocks the scheduler thread indefinitely
        while (!queue.isEmpty()) {
            String orderId = queue.remove(0);
            try {
                processOrder(orderId);
                processed++;
            } catch (Exception e) {
                // MAJOR: swallowed — failed orders silently dropped
                queue.add(orderId); // re-add on failure → infinite loop guaranteed
            }
        }
        log.info("Processed {} orders", processed);
    }

    // CRITICAL: Resource Leak — Connection never closed
    @Scheduled(cron = "0 0 2 * * *")
    public void nightly_reconciliation() {
        Connection conn = null;
        try {
            conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS);
            Statement stmt = conn.createStatement();
            ResultSet rs = stmt.executeQuery(
                "SELECT * FROM orders WHERE status = 'PENDING' AND created_at < NOW() - INTERVAL '24 hours'"
            );
            List<String> stale = new ArrayList<>();
            while (rs.next()) {
                stale.add(rs.getString("id"));
            }
            // rs, stmt, conn never closed — pool exhausted after a few runs
            log.info("Found {} stale orders", stale.size());
            for (String id : stale) {
                updateOrderStatus(id, "EXPIRED");
            }
        } catch (SQLException e) {
            log.error("Reconciliation failed", e);
            // conn still not closed in catch
        }
    }

    // CRITICAL: Resource Leak — FileWriter, BufferedWriter never closed
    @Scheduled(cron = "0 30 6 * * MON")
    public void generateWeeklyReport() {
        try {
            FileWriter fw = new FileWriter("/var/reports/weekly_" +
                System.currentTimeMillis() + ".csv");
            BufferedWriter bw = new BufferedWriter(fw);
            bw.write("order_id,customer,total,status\n");

            List<Map<String, Object>> orders = loadOrdersFromDb();
            for (Map<String, Object> o : orders) {
                bw.write(o.get("id") + "," + o.get("customer") + ","
                    + o.get("total") + "," + o.get("status") + "\n");
            }
            // bw.close() missing — file handle leaked, data may not be flushed
        } catch (Exception e) {
            // MAJOR: swallowed — report silently not written
        }
    }

    // MAJOR: Cognitive complexity 22 — deeply nested with multiple exit paths
    public String classifyOrder(String type, String region, BigDecimal amount,
                                 boolean urgent, boolean international,
                                 String channel, int priority) {
        if (type.equals("DIGITAL")) {
            if (urgent) return "DIGITAL_URGENT";
            if (international) {
                if (region.equals("APAC")) return "DIGITAL_INTL_APAC";
                return "DIGITAL_INTL";
            }
            return "DIGITAL_STANDARD";
        } else if (type.equals("PHYSICAL")) {
            if (amount.compareTo(new java.math.BigDecimal("1000")) > 0) {
                if (urgent) return "PHYSICAL_HIGH_URGENT";
                if (international) return "PHYSICAL_HIGH_INTL";
                return "PHYSICAL_HIGH";
            } else {
                if (channel.equals("API")) return "PHYSICAL_API";
                if (priority > 5) return "PHYSICAL_PRIORITY";
                return "PHYSICAL_STANDARD";
            }
        } else if (type.equals("SERVICE")) {
            return international ? "SERVICE_INTL" : "SERVICE_DOMESTIC";
        }
        return "UNKNOWN";
    }

    private List<String> fetchPendingOrders() {
        return new ArrayList<>(Arrays.asList("ORD-001", "ORD-002", "ORD-003"));
    }

    private void processOrder(String orderId) throws Exception {
        log.info("Processing order: {}", orderId);
    }

    private void updateOrderStatus(String orderId, String status) {
        log.info("Updating {} to {}", orderId, status);
    }

    private List<Map<String, Object>> loadOrdersFromDb() {
        return new ArrayList<>();
    }
}
