package cl.rankkings.social_service;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Trust the API Gateway key, or the dedicated key for internal AI moderation calls. */
@Component @Order(Ordered.HIGHEST_PRECEDENCE)
public class GatewayTrustFilter extends OncePerRequestFilter {
    @Value("${rankkings.internal-key:}") private String internalKey;
    @Value("${rankkings.ai-service-key:}") private String aiServiceKey;
    @Value("${rankkings.swagger-local-access:false}") private boolean swaggerLocalAccess;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!swaggerLocalAccess) {
            return false;
        }
        String path = request.getRequestURI();
        return "/swagger-ui.html".equals(path)
                || path.startsWith("/swagger-ui/")
                || "/v3/api-docs".equals(path)
                || path.startsWith("/v3/api-docs/");
    }

    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws ServletException,IOException {
        String given=request.getHeader("X-Internal-Key");
        String expectedKey = request.getRequestURI().startsWith("/internal/ai/moderation/")
                ? aiServiceKey
                : internalKey;
        if(expectedKey.isBlank() || given==null || !MessageDigest.isEqual(expectedKey.getBytes(StandardCharsets.UTF_8),given.getBytes(StandardCharsets.UTF_8))){
            response.sendError(403,"Sólo API Gateway"); return;
        }
        chain.doFilter(request,response);
    }
}
