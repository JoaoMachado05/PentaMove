package pt.pentamove.backend.common;

/**
 * Regra de negócio que o utilizador pode decidir ultrapassar (devolvida como HTTP 409 com um código).
 * O frontend lê o código para mostrar a pergunta certa, ex.: VIAGEM_DUPLICADA -> "Queres comprar outra?".
 */
public class BusinessRuleException extends RuntimeException {

    private final String code;

    public BusinessRuleException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
