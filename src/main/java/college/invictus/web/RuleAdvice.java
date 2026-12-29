package college.invictus.web;

import college.invictus.data.StoredDataException;
import college.invictus.domain.EventRuleException;
import college.invictus.service.CampusEventService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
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

  // These responses must still work when Workspace cannot read the database.
  @ExceptionHandler(StoredDataException.class)
  public ResponseEntity<String> invalidRecord(StoredDataException problem) {
    logger.error("{}", problem.getMessage());
    return ResponseEntity.internalServerError().contentType(MediaType.TEXT_PLAIN)
        .body("A saved record could not be verified. Contact the event organiser before trying again.");
  }

  @ExceptionHandler({DataAccessException.class, TransactionException.class})
  public ResponseEntity<String> databaseUnavailable(RuntimeException problem) {
    logger.error("Database operation failed ({})", problem.getClass().getSimpleName());
    return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).contentType(MediaType.TEXT_PLAIN)
        .body("The database could not confirm this request. Check your workspace before trying again.");
  }

  private static final org.slf4j.Logger logger = org.slf4j.LoggerFactory.getLogger(RuleAdvice.class);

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
    MethodArgumentNotValidException.class,
    MissingServletRequestPartException.class,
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
