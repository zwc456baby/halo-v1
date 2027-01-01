package run.halo.app.controller.error;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.web.ServerProperties;
import org.springframework.boot.autoconfigure.web.servlet.error.BasicErrorController;
import org.springframework.boot.autoconfigure.web.servlet.error.ErrorViewResolver;
import org.springframework.boot.web.servlet.error.ErrorAttributes;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import run.halo.app.exception.AbstractHaloException;

/**
 * Default error controller.
 *
 * @author johnniang
 */
@Component
@Slf4j
public class DefaultErrorController extends BasicErrorController {

    public DefaultErrorController(
        ErrorAttributes errorAttributes,
        ServerProperties serverProperties,
        List<ErrorViewResolver> errorViewResolvers) {
        super(errorAttributes, serverProperties.getError(), errorViewResolvers);
    }

    @Override
    protected HttpStatus getStatus(HttpServletRequest request) {
        var status = super.getStatus(request);
        // deduce status
        Object exception = request.getAttribute(RequestDispatcher.ERROR_EXCEPTION);
        Throwable cause = exception instanceof Throwable ? (Throwable) exception : null;
        // Spring 6 wraps controller exceptions in a plain ServletException, while older
        // versions used NestedServletException. Unwrap both to keep the original status.
        while (cause instanceof ServletException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        if (cause instanceof AbstractHaloException) {
            status = resolveHaloException((AbstractHaloException) cause, request);
        }
        return status;
    }

    private HttpStatus resolveHaloException(AbstractHaloException haloException,
        HttpServletRequest request) {
        HttpStatus status = haloException.getStatus();
        if (log.isDebugEnabled()) {
            log.error("Halo exception occurred.", haloException);
        }
        // reset status
        request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, status.value());
        request.setAttribute(RequestDispatcher.ERROR_EXCEPTION, haloException);
        request.setAttribute(RequestDispatcher.ERROR_MESSAGE, haloException.getMessage());
        request.setAttribute(RequestDispatcher.ERROR_EXCEPTION_TYPE, haloException.getClass());
        return status;
    }
}
