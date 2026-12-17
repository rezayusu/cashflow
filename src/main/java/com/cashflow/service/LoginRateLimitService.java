package com.cashflow.service;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory sliding-window rate limiter untuk proteksi brute-force login,
 * forgot password, dan kirim ulang email verifikasi.
 */
@Service
public class LoginRateLimitService {

    private static final int LOGIN_IP_LIMIT = 15;
    private static final long LOGIN_WINDOW_MS = 15 * 60 * 1000L; // 15 menit

    private static final int EMAIL_ACTION_LIMIT = 3;
    private static final long EMAIL_ACTION_WINDOW_MS = 15 * 60 * 1000L; // 15 menit

    private final Map<String, Deque<Long>> buckets = new ConcurrentHashMap<>();

    public boolean isLoginIpBlocked(String ip) {
        return isBlocked("login-ip:" + normalize(ip), LOGIN_IP_LIMIT, LOGIN_WINDOW_MS);
    }

    public void recordLoginAttempt(String ip) {
        record("login-ip:" + normalize(ip), LOGIN_WINDOW_MS);
    }

    public boolean allowEmailAction(String action, String key) {
        String bucketKey = "mail:" + action + ":" + normalize(key);
        if (isBlocked(bucketKey, EMAIL_ACTION_LIMIT, EMAIL_ACTION_WINDOW_MS)) {
            return false;
        }
        record(bucketKey, EMAIL_ACTION_WINDOW_MS);
        return true;
    }

    public void resetAll() {
        buckets.clear();
    }

    private boolean isBlocked(String key, int limit, long windowMs) {
        Deque<Long> q = buckets.get(key);
        if (q == null) return false;
        long cutoff = Instant.now().toEpochMilli() - windowMs;
        synchronized (q) {
            prune(q, cutoff);
            return q.size() >= limit;
        }
    }

    private void record(String key, long windowMs) {
        long now = Instant.now().toEpochMilli();
        long cutoff = now - windowMs;
        Deque<Long> q = buckets.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (q) {
            prune(q, cutoff);
            q.addLast(now);
        }
    }

    private void prune(Deque<Long> q, long cutoff) {
        while (!q.isEmpty() && q.peekFirst() < cutoff) {
            q.pollFirst();
        }
    }

    private String normalize(String s) {
        return s == null ? "unknown" : s.trim().toLowerCase();
    }
}
