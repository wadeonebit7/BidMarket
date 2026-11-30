package com.example.bidmarket.utils;

import java.text.NumberFormat;
import java.util.Locale;

/** Pesos chilenos enteros; nunca se usa coma flotante para importes. */
public final class MontoClp {
    public static final long MAXIMO=1_000_000_000_000L;
    private MontoClp(){}
    public static long validar(long pesos){
        if(pesos<=0||pesos>MAXIMO)
            throw new IllegalArgumentException("El monto debe estar entre 1 y "+formatear(MAXIMO)+" CLP");
        return pesos;
    }
    public static long interpretar(String valor){
        String texto=valor==null?"":valor.trim();
        if(!texto.matches("[0-9]+"))throw new IllegalArgumentException("Ingresa pesos enteros, sin decimales ni separadores");
        try{return validar(Long.parseLong(texto));}
        catch(NumberFormatException e){throw new IllegalArgumentException("Monto fuera de rango");}
    }
    public static String formatear(long pesos){
        return NumberFormat.getIntegerInstance(Locale.forLanguageTag("es-CL")).format(pesos);
    }
}
