package com.example.noise.interceptor;

import com.example.noise.common.Result;
import com.example.noise.util.JwtUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
public class LoginInterceptor implements HandlerInterceptor {

    public static final String SENSOR_INGEST_AUTHENTICATED_ATTRIBUTE =
            LoginInterceptor.class.getName() + ".sensorIngestAuthenticated";

    private static final ObjectMapper mapper = new ObjectMapper();
    private static final String SENSOR_INGEST_PATH = "/api/noise/records";

    private final String sensorIngestToken;

    public LoginInterceptor(@Value("${sensor.ingest-token:}") String sensorIngestToken) {
        this.sensorIngestToken = sensorIngestToken == null ? "" : sensorIngestToken;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
                             Object handler) throws Exception {
        String authHeader = request.getHeader("Authorization");
        String requestPath = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && requestPath.startsWith(contextPath)) {
            requestPath = requestPath.substring(contextPath.length());
        }

        boolean sensorEndpoint = "POST".equalsIgnoreCase(request.getMethod())
                && SENSOR_INGEST_PATH.equals(requestPath);
        if (sensorEndpoint && (authHeader == null || authHeader.isBlank())) {
            String suppliedDeviceToken = request.getHeader("X-Device-Token");
            if (constantTimeTokenMatch(sensorIngestToken, suppliedDeviceToken)) {
                request.setAttribute(SENSOR_INGEST_AUTHENTICATED_ATTRIBUTE, Boolean.TRUE);
                return true;
            }
            writeUnauthorized(response, "传感器设备令牌无效或未配置");
            return false;
        }

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            writeUnauthorized(response, "未登录");
            return false;
        }

        String token = authHeader.substring(7);
        if (!JwtUtils.validateToken(token)) {
            writeUnauthorized(response, "token无效或已过期");
            return false;
        }

        Claims claims = JwtUtils.parseToken(token);
        request.setAttribute("userId", claims.get("userId"));
        request.setAttribute("username", claims.getSubject());
        request.setAttribute("role", claims.get("role"));
        return true;
    }

    private boolean constantTimeTokenMatch(String configured, String supplied) {
        if (configured == null || configured.isBlank() || supplied == null || supplied.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                configured.getBytes(StandardCharsets.UTF_8),
                supplied.getBytes(StandardCharsets.UTF_8)
        );
    }

    private void writeUnauthorized(HttpServletResponse response, String message) throws Exception {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(mapper.writeValueAsString(Result.error(401, message)));
    }
}
