package college.invictus.web;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class RequestBoundary extends OncePerRequestFilter {
  // Astryx 0.7.22 inserts this fixed stylesheet for selector popup positioning.
  private static final String ASTRYX_POSITION_STYLES = "'sha256-7RCzpugkJ4JcWivB/25TI7s8Lxo575bXK3fGWOd+B9E='";

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    response.setHeader("X-Content-Type-Options", "nosniff");
    response.setHeader("Referrer-Policy", "same-origin");
    response.setHeader(
        "Content-Security-Policy",
        "default-src 'self'; style-src 'self' " + ASTRYX_POSITION_STYLES
            + "; img-src 'self'; script-src 'self'; object-src"
            + " 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'");
    response.setHeader("Cache-Control", "no-store");
    if (request.getMethod().equals("POST")) {
      var session = request.getSession(false);
      Object expected = session == null ? null : session.getAttribute("token");
      if (expected == null || !expected.equals(request.getParameter("_csrf"))) {
        response.sendError(403, "Reload the form and try again.");
        return;
      }
    }
    chain.doFilter(request, response);
  }
}
