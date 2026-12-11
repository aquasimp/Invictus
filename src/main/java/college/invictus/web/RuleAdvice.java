package college.invictus.web;

import college.invictus.domain.EventRuleException;
import college.invictus.service.CampusEventService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;

@ControllerAdvice
public class RuleAdvice {
  private final Workspace ws;

  public RuleAdvice(Workspace ws) {
    this.ws = ws;
  }

  @ExceptionHandler(EventRuleException.class)
  public ModelAndView rule(EventRuleException problem) {
    return explain(HttpStatus.UNPROCESSABLE_CONTENT, problem.getMessage());
  }

  @ExceptionHandler(MaxUploadSizeExceededException.class)
  public ModelAndView uploadTooLarge() {
    return explain(HttpStatus.UNPROCESSABLE_CONTENT,
        "Uploaded files exceed the maximum allowed size (25 MB per file).");
  }

  @ExceptionHandler(MultipartException.class)
  public ModelAndView invalidUpload() {
    return explain(HttpStatus.BAD_REQUEST, "Could not process the uploaded file. Check the form and try again.");
  }

  @ExceptionHandler(CampusEventService.NotFound.class)
  public ModelAndView unavailable(CampusEventService.NotFound problem) {
    return explain(HttpStatus.NOT_FOUND, problem.getMessage());
  }

  @ExceptionHandler({
    MissingServletRequestParameterException.class,
    MethodArgumentTypeMismatchException.class
  })
  public ModelAndView invalidInput() {
    return explain(HttpStatus.BAD_REQUEST, "Check the submitted fields and try again.");
  }

  @ExceptionHandler(ResponseStatusException.class)
  public ModelAndView access(ResponseStatusException problem) {
    return explain(HttpStatus.valueOf(problem.getStatusCode().value()), problem.getReason());
  }

  private ModelAndView explain(HttpStatus status, String reason) {
    var page = ws.page("problem", "Event desk", "Action needs attention", reason);
    page.setStatus(status);
    return page;
  }
}
