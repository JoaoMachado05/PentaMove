package pt.pentamove.backend.operator;

/** O sistema de bilhética de um operador não respondeu dentro do tempo limite. */
public class OperatorUnavailableException extends RuntimeException {

    public OperatorUnavailableException(String message) {
        super(message);
    }

    public OperatorUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
