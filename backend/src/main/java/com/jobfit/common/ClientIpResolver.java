package com.jobfit.common;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Resolves the originating client IP address from reverse-proxy headers or servlet remote address.
 */
public final class ClientIpResolver {

    private ClientIpResolver() {
    }

    /**
     * Extracts the leftmost valid IP from {@code X-Forwarded-For}, falling back to {@code X-Real-IP}
     * and {@link HttpServletRequest#getRemoteAddr()}.
     *
     * @param request incoming HTTP servlet request
     * @return resolved IP address string (max 45 characters for IPv6 compatibility)
     */
    public static String resolve(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String firstIp = forwarded.split(",")[0].trim();
            if (!firstIp.isEmpty()) {
                return truncate(firstIp);
            }
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return truncate(realIp.trim());
        }
        String remoteAddr = request.getRemoteAddr();
        return remoteAddr == null || remoteAddr.isBlank() ? "unknown" : truncate(remoteAddr.trim());
    }

    private static String truncate(String ip) {
        return ip.length() <= 45 ? ip : ip.substring(0, 45);
    }
}
