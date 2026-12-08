package ro.usv.rrm.common.error;

import java.time.temporal.Temporal;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Transformă excepțiile în răspunsuri {@link ApiError}, cu codurile HTTP din
 * api-contract/openapi.yaml.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

  static final String DATE_TIME_FORMAT_MESSAGE =
      "Data și ora trebuie să fie în format ISO 8601, cu fus orar"
          + " (ex. 2026-11-16T00:00:00+02:00).";

  static final String MISSING_PARAMETER_MESSAGE = "Parametrul este obligatoriu.";

  @ExceptionHandler(ApiException.class)
  ResponseEntity<ApiError> handleApiException(ApiException ex) {
    return ResponseEntity.status(ex.getStatus())
        .body(new ApiError(ex.getCode(), ex.getMessage(), null, ex.getFreeIntervals()));
  }

  /**
   * 403 de la {@code @PreAuthorize}: excepția apare în controller, deci ajunge aici, nu la {@code
   * SecurityErrorHandler}. Fără acest handler, ar deveni 500.
   */
  @ExceptionHandler(AccessDeniedException.class)
  ResponseEntity<ApiError> handleAccessDenied(AccessDeniedException ex) {
    return ResponseEntity.status(HttpStatus.FORBIDDEN)
        .body(ApiError.of("ACCES_INTERZIS", "Nu ai drepturi pentru această operație."));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex) {
    Map<String, String> fields = new LinkedHashMap<>();
    for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
      fields.putIfAbsent(fe.getField(), fe.getDefaultMessage());
    }
    return ResponseEntity.badRequest()
        .body(new ApiError("DATE_INVALIDE", "Datele trimise nu sunt valide.", fields));
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ResponseEntity<ApiError> handleUnreadable(Exception ex) {
    return ResponseEntity.badRequest()
        .body(ApiError.of("CERERE_INVALIDA", "Cererea nu are un format valid."));
  }

  /**
   * Un parametru din URL cu o valoare care nu se poate converti (ex. un id care nu e număr, o stare
   * necunoscută). Pentru parametrii de tip dată-oră (ex. {@code from}, {@code to}), {@code fields}
   * spune și formatul așteptat, ca frontend-ul să poată corecta cererea.
   */
  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  ResponseEntity<ApiError> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
    if (ex.getRequiredType() == null || !Temporal.class.isAssignableFrom(ex.getRequiredType())) {
      return handleUnreadable(ex);
    }
    return ResponseEntity.badRequest()
        .body(
            new ApiError(
                "CERERE_INVALIDA",
                "Cererea nu are un format valid.",
                Map.of(ex.getName(), DATE_TIME_FORMAT_MESSAGE)));
  }

  /**
   * Lipsește un parametru obligatoriu din URL (ex. {@code from} la disponibilitatea unei resurse).
   * Fără acest handler, cererea ar ajunge la {@link #handleUnexpected} și ar întoarce 500.
   */
  @ExceptionHandler(MissingServletRequestParameterException.class)
  ResponseEntity<ApiError> handleMissingParameter(MissingServletRequestParameterException ex) {
    return ResponseEntity.badRequest()
        .body(
            new ApiError(
                "CERERE_INVALIDA",
                "Cererea nu are un format valid.",
                Map.of(ex.getParameterName(), MISSING_PARAMETER_MESSAGE)));
  }

  /**
   * Constrângerile din baza de date (chei străine, unicitate, excluderea suprapunerilor) sunt
   * ultima linie de apărare; dacă sunt încălcate, operația intră în conflict cu datele existente.
   */
  @ExceptionHandler(DataIntegrityViolationException.class)
  ResponseEntity<ApiError> handleDataIntegrity(DataIntegrityViolationException ex) {
    log.warn("Constrângere încălcată în baza de date: {}", ex.getMostSpecificCause().getMessage());
    return ResponseEntity.status(HttpStatus.CONFLICT)
        .body(ApiError.of("CONFLICT_DATE", "Operația intră în conflict cu datele existente."));
  }

  /** Fișierul trimis depășește {@code spring.servlet.multipart.max-file-size} (TO-37). */
  @ExceptionHandler(MaxUploadSizeExceededException.class)
  ResponseEntity<ApiError> handleMaxUploadSize(MaxUploadSizeExceededException ex) {
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(ApiError.of("FISIER_PREA_MARE", "Fișierul poate avea cel mult 10 MB."));
  }

  /** Lipsește partea {@code fisier} sau cererea nu este multipart. */
  @ExceptionHandler({MissingServletRequestPartException.class, MultipartException.class})
  ResponseEntity<ApiError> handleMissingFile(Exception ex) {
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(ApiError.of("FISIER_GOL", "Alege un fișier PDF."));
  }

  @ExceptionHandler(NoResourceFoundException.class)
  ResponseEntity<ApiError> handleNoEndpoint(NoResourceFoundException ex) {
    return ResponseEntity.status(HttpStatus.NOT_FOUND)
        .body(ApiError.of("ENDPOINT_INEXISTENT", "Endpoint-ul cerut nu există."));
  }

  @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
  ResponseEntity<ApiError> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
    return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
        .body(
            ApiError.of("METODA_NEPERMISA", "Metoda HTTP nu este permisă pentru acest endpoint."));
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<ApiError> handleUnexpected(Exception ex) {
    log.error("Eroare neașteptată", ex);
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
        .body(ApiError.of("EROARE_INTERNA", "A apărut o eroare neașteptată pe server."));
  }
}
