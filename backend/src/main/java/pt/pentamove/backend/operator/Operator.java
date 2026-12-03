package pt.pentamove.backend.operator;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** {0a.5.1.d} operadores de transporte (TUB, CP, Guimabus, Transdev). */
@Entity
@Table(name = "operators")
public class Operator {

    @Id
    @Column(name = "code", length = 20)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String transport;

    @Column(nullable = false)
    private boolean active = true;

    protected Operator() {
    }

    public Operator(String code, String name, String transport) {
        this.code = code;
        this.name = name;
        this.transport = transport;
    }

    public String getCode() { return code; }
    public String getName() { return name; }
    public String getTransport() { return transport; }
    public boolean isActive() { return active; }
}
