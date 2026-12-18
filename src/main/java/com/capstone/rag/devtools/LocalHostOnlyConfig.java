package com.capstone.rag.devtools;

import com.capstone.rag.error.NotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Locale;
import java.util.Set;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Rejects {@code /internal/dev/**} requests whose {@code Host} header is not loopback, closing the
 * DNS-rebinding gap. The answer is the normal 404 {@code NOT_FOUND} envelope.
 */
@Configuration
@Profile("local")
public class LocalHostOnlyConfig implements WebMvcConfigurer {

  private static final Set<String> ALLOWED_HOSTS = Set.of("127.0.0.1", "localhost");

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry.addInterceptor(new LoopbackHostInterceptor()).addPathPatterns("/internal/dev/**");
  }

  private static final class LoopbackHostInterceptor implements HandlerInterceptor {
    @Override
    public boolean preHandle(
        HttpServletRequest request, HttpServletResponse response, Object handler) {
      if (!isLoopbackHost(request.getServerName())) {
        throw new NotFoundException("Not found");
      }
      return true;
    }
  }

  /** {@code serverName} is the Host header without its port, as the servlet container parsed it. */
  static boolean isLoopbackHost(String serverName) {
    return serverName != null && ALLOWED_HOSTS.contains(serverName.trim().toLowerCase(Locale.ROOT));
  }
}
