package com.example.noise.interceptor;

import com.example.noise.common.Result;
import com.example.noise.util.JwtUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

public class LoginInterceptor implements HandlerInterceptor {

    private static final ObjectMapper mapper = new ObjectMapper();

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
                             Object handler) throws Exception {
        String authHeader = request.getHeader("Authorization");
        // Preserve the legacy unauthenticated sensor-ingest channel only for the exact
        // POST endpoint. GET /api/noise/records and every other method remain authenticated.
        String requestPath = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && requestPath.startsWith(contextPath)) {
            requestPath = requestPath.substring(contextPath.length());
        }
        boolean anonymousSensorIngest =
                "POST".equalsIgnoreCase(request.getMethod())
                && "/api/noise/records".equals(requestPath)
                && (authHeader == null || authHeader.isBlank());
        if (anonymousSensorIngest) {
            return true;
        }
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            response.setStatus(401);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(mapper.writeValueAsString(Result.error(401, "未登录")));
            return false;
        }

        String token = authHeader.substring(7);
        if (!JwtUtils.validateToken(token)) {
            response.setStatus(401);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(mapper.writeValueAsString(Result.error(401, "token无效或已过期")));
            return false;
        }

        Claims claims = JwtUtils.parseToken(token);
        request.setAttribute("userId", Long.valueOf(claims.getSubject()));
        request.setAttribute("role", claims.get("role"));
        return true;
    }
}
