package modelo;

public enum Valor {
    CERO, UNO, DOS, TRES, CUATRO, CINCO, SEIS, SIETE, OCHO, NUEVE,
    SALTO, REVERSA, MAS_DOS,
    COMODIN, MAS_CUATRO;

    public boolean esNumero() {
        return ordinal() <= NUEVE.ordinal();
    }

    public boolean esComodin() {
        return this == COMODIN || this == MAS_CUATRO;
    }
}
