package pt.pentamove.pipeline;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NomesParagensTest {

    @Test
    void nomes_em_maiusculas_ficam_com_maiuscula_inicial() {
        assertEquals("Cons Torres Almeida (Pópulo)", NomesParagens.uniformizar("CONS TORRES ALMEIDA (PÓPULO)"));
        assertEquals("Ventosa I (Cruzeiro)", NomesParagens.uniformizar("VENTOSA I (CRUZEIRO)"));
        assertEquals("Estação de São Bento", NomesParagens.uniformizar("ESTAÇÃO DE SÃO BENTO"));
    }

    @Test
    void nomes_que_ja_tem_minusculas_nao_mudam() {
        assertEquals("Braga (Avenida Central)", NomesParagens.uniformizar("Braga (Avenida Central)"));
        assertEquals("123", NomesParagens.uniformizar("123"));
    }
}
