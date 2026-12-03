package pt.pentamove.backend.common;

/** Recurso inexistente (devolvido como HTTP 404). */
public class NotFoundException extends RuntimeException {
    public NotFoundException(String message) {
        super(message);
    }
}
