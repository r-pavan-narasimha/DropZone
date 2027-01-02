package com.dropzone.security;

import com.dropzone.common.api.ApiError.Problem;
import com.dropzone.security.RequestLimits.Action;
import com.dropzone.session.service.SessionService;
import com.dropzone.session.service.SessionTokens;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.TransactionException;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

final class SessionFilter extends OncePerRequestFilter {
    private static final Pattern ROOM_PATH = Pattern.compile(
            "/api/v1/rooms/[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}(?:/.*)?");
    private final SessionService sessions;
    private final SessionTokens tokens;
    private final RequestLimits limits;
    private final ObjectMapper mapper;
    private final String origin;

    SessionFilter(SessionService sessions, SessionTokens tokens, RequestLimits limits, ObjectMapper mapper,
                  String origin) {
        this.sessions = sessions;
        this.tokens = tokens;
        this.limits = limits;
        this.mapper = mapper;
        this.origin = origin;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        response.setHeader("Cache-Control", "no-store");
        String method = request.getMethod();
        String path = request.getRequestURI();
        boolean write = !method.equals("GET") && !method.equals("HEAD");
        boolean bootstrap = method.equals("POST") && path.equals("/api/v1/session");
        boolean socket = path.equals("/ws");
        if ((write || socket) && !origin.equals(singleHeader(request, "Origin"))) {
            reject(response, Problem.FORBIDDEN);
            return;
        }
        if (!validQuery(request, path) || (socket && !method.equals("GET")) || path.contains("%")
                || (path.startsWith("/api/v1/rooms/") && !path.equals("/api/v1/rooms/join")
                && !ROOM_PATH.matcher(path).matches())) {
            reject(response, Problem.INVALID);
            return;
        }
        UUID sessionId = null;
        Action action = Action.BOOTSTRAP;
        if (bootstrap) {
            if (!"1".equals(singleHeader(request, "X-DropZone-Bootstrap"))) {
                reject(response, Problem.FORBIDDEN);
                return;
            }
        } else {
            String token = tokens.read(request);
            try {
                var resolved = sessions.resolve(token);
                if (resolved.isEmpty()) {
                    reject(response, Problem.SESSION);
                    return;
                }
                sessionId = resolved.get().getId();
            } catch (DataAccessException | TransactionException unavailable) {
                reject(response, Problem.UNAVAILABLE);
                return;
            }
            if (write && !tokens.validCsrf(token, singleHeader(request, "X-CSRF-TOKEN"))) {
                reject(response, Problem.FORBIDDEN);
                return;
            }
            action = switch (method + " " + path) {
                case "POST /api/v1/rooms" -> Action.CREATE;
                case "POST /api/v1/rooms/join" -> Action.JOIN;
                default -> Action.READ;
            };
            Object principal = sessionId;
            if (socket) {
                action = Action.UPGRADE;
                principal = new SocketIdentity(sessionId, tokens.csrf(token));
            }
            SecurityContextHolder.getContext().setAuthentication(
                    UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of()));
        }
        int delay = limits.retryAfter(action, request.getRemoteAddr(), sessionId);
        if (delay > 0) {
            response.setHeader("Retry-After", Integer.toString(delay));
            reject(response, Problem.LIMITED);
            return;
        }
        chain.doFilter(request, response);
    }

    private boolean validQuery(HttpServletRequest request, String path) {
        String query = request.getQueryString();
        if (query == null) return true;
        if (!request.getMethod().equals("GET") || !path.matches("/api/v1/rooms/[^/]+/messages")
                || query.length() > 100) return false;
        var seen = new java.util.HashSet<String>();
        for (String pair : query.split("&", -1)) {
            if (!pair.matches("(afterSeq|throughSeq|limit)=[0-9]{1,19}")
                    || !seen.add(pair.substring(0, pair.indexOf('=')))) return false;
        }
        return true;
    }

    private String singleHeader(HttpServletRequest request, String name) {
        var values = request.getHeaders(name);
        String value = values.hasMoreElements() ? values.nextElement() : null;
        return values.hasMoreElements() ? null : value;
    }

    private void reject(HttpServletResponse response, Problem problem) throws IOException {
        response.setStatus(problem.status());
        response.setContentType("application/json");
        mapper.writeValue(response.getOutputStream(), problem.body());
    }
}
