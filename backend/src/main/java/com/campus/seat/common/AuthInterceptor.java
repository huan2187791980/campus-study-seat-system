package com.campus.seat.common;

import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.Map;

@Component
public class AuthInterceptor implements HandlerInterceptor {
    private final JwtUtil jwtUtil;

    public AuthInterceptor(JwtUtil jwtUtil) {
        this.jwtUtil = jwtUtil;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String token = null;
        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            token = authHeader.substring(7).trim();
        } else if (request.getParameter("token") != null && !request.getParameter("token").trim().isEmpty()) {
            token = request.getParameter("token").trim();
        }
        if (token != null) {
            Map<String, Object> claims = jwtUtil.parseToken(token);
            if (claims != null) {
                Long uid = ((Number) claims.get("uid")).longValue();
                String sno = String.valueOf(claims.get("sno"));
                String role = String.valueOf(claims.get("role"));
                String name = String.valueOf(claims.get("name"));
                UserContext.set(new UserContext.CurrentUser(uid, sno, role, name));
            }
        }

        if (handler instanceof HandlerMethod) {
            HandlerMethod hm = (HandlerMethod) handler;
            RequireRole rr = hm.getMethodAnnotation(RequireRole.class);
            if (rr == null) {
                rr = hm.getBeanType().getAnnotation(RequireRole.class);
            }
            if (rr != null) {
                UserContext.CurrentUser current = UserContext.get();
                if (current == null) {
                    throw new BusinessException(401, "登录态已失效，请重新登录");
                }
                String[] allowed = rr.value();
                if (allowed.length > 0 && !Arrays.asList(allowed).contains(current.getRole())) {
                    throw new BusinessException(403, "当前账号无权执行该操作");
                }
            }
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        UserContext.clear();
    }
}
