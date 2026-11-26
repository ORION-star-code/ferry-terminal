package com.sky.ferry.security;

import com.sky.context.BaseContext;
import com.sky.ferry.service.FerryAccountService;
import com.sky.utils.CredentialUtil;
import com.sky.vo.FerryUserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.util.Arrays;

@Component
@RequiredArgsConstructor
public class FerryAccountInterceptor implements HandlerInterceptor {
    public static final String SESSION_TOKEN_HASH = "ferry.sessionTokenHash";
    public static final String SESSION_ROLE = "ferry.sessionRole";
    private static final String BEARER_PREFIX = "Bearer ";

    private final FerryAccountService accounts;
    private final FerryTokens tokens;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }
        String authorization = request.getHeader("Authorization");
        if (authorization == null || !authorization.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            throw unauthorized();
        }
        String token = authorization.substring(BEARER_PREFIX.length());
        Long subject = null;
        if (!token.matches("[A-Za-z0-9_-]{43}")) {
            try {
                subject = tokens.subject(token);
            } catch (io.jsonwebtoken.JwtException | IllegalArgumentException ex) {
                throw unauthorized();
            }
        }
        String tokenHash = CredentialUtil.hashToken(token);
        FerryUserVO user = accounts.findSessionUser(tokenHash);
        if (user == null || (subject != null && !subject.equals(user.getId()))) {
            throw unauthorized();
        }

        HandlerMethod method = (HandlerMethod) handler;
        RequireFerryRole classRole = method.getBeanType().getAnnotation(RequireFerryRole.class);
        RequireFerryRole methodRole = method.getMethodAnnotation(RequireFerryRole.class);
        if (!allowed(classRole, user) || !allowed(methodRole, user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前角色无权访问");
        }

        request.setAttribute(SESSION_TOKEN_HASH, tokenHash);
        request.setAttribute(SESSION_ROLE, user.getRole());
        BaseContext.setCurrentId(user.getId());
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        BaseContext.removeCurrentId();
    }

    private static boolean allowed(RequireFerryRole rule, FerryUserVO user) {
        return rule == null || Arrays.asList(rule.value()).contains(user.getRole());
    }

    private static ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "请登录或重新登录");
    }
}
