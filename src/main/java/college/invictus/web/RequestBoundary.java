package college.invictus.web;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.multipart.MultipartResolver;
import org.springframework.web.multipart.support.StandardServletMultipartResolver;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class RequestBoundary extends OncePerRequestFilter {
  // Astryx 0.7.22 inserts this fixed stylesheet for selector popup positioning.
  private static final String ASTRYX_POSITION_STYLES = "'sha256-7RCzpugkJ4JcWivB/25TI7s8Lxo575bXK3fGWOd+B9E='";
  private final MultipartResolver multipartResolver;

  public RequestBoundary(ObjectProvider<MultipartResolver> multipartResolver) {
    this.multipartResolver = multipartResolver.getIfAvailable(StandardServletMultipartResolver::new);
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    response.setHeader("X-Content-Type-Options", "nosniff");
    response.setHeader("Referrer-Policy", "same-origin");
    response.setHeader(
        "Content-Security-Policy",
        "default-src 'self'; style-src 'self' " + ASTRYX_POSITION_STYLES
            + "; img-src 'self' data: blob:; script-src 'self'; object-src"
            + " 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'");
    response.setHeader("Cache-Control", "no-store");

    if ("POST".equals(request.getMethod()) && multipartResolver.isMultipart(request)) {
      MultipartHttpServletRequest resolved = null;
      try {
        resolved = multipartResolver.resolveMultipart(request);
        if (!validCsrf(resolved)) {
          response.sendError(403, "Reload the form and try again.");
          return;
        }
        chain.doFilter(resolved, response);
      } catch (MaxUploadSizeExceededException ex) {
        writeUploadError(response, 422,
            "Uploaded files exceed the maximum allowed request size (25 MB per file, 60 MB total).");
      } catch (MultipartException ex) {
        writeUploadError(response, 400, "The uploaded form data could not be processed. Try again.");
      } finally {
        if (resolved != null) {
          multipartResolver.cleanupMultipart(resolved);
        }
      }
      return;
    }

    if ("POST".equals(request.getMethod()) && !validCsrf(request)) {
      response.sendError(403, "Reload the form and try again.");
      return;
    }
    chain.doFilter(request, response);
  }

  private boolean validCsrf(HttpServletRequest request) {
    var session = request.getSession(false);
    Object expected = session == null ? null : session.getAttribute("token");
    if (expected == null) return false;
    String supplied = request.getParameter("_csrf");
    if (supplied == null) supplied = request.getHeader("X-CSRF-Token");
    return expected.equals(supplied);
  }

  private void writeUploadError(HttpServletResponse response, int status, String message) throws IOException {
    response.setStatus(status);
    response.setContentType("text/html;charset=UTF-8");
    String safe = message.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    response.getWriter().write("""
        <!doctype html><html lang="en"><body><main><div class="pageheading"><h1>Action needs attention</h1><p>%s</p></div></main></body></html>
        """.formatted(safe));
  }
}