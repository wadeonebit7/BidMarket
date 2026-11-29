package com.example.bidmarket.repositories;

import android.content.Context;
import android.database.Cursor;
import com.example.bidmarket.database.BidMarketDbHelper;

/** Valida siempre la relación entre perfil, cuenta activa e identidad de acceso. */
public final class SesionRepository {
    private final BidMarketDbHelper helper;
    public SesionRepository(Context context) {
        helper=new BidMarketDbHelper(context.getApplicationContext());
    }

    public boolean esValida(int usuario, String proveedor, String uidGoogle) {
        if(usuario<=0) return false;
        try(Cursor c=helper.getReadableDatabase().rawQuery(
                "SELECT a.provider_uid,c.local_password_enabled FROM usuarios u JOIN cuentas c ON c.id=u.cuentas_id " +
                "LEFT JOIN auth_identities a ON a.usuario_id=u.id AND a.provider='GOOGLE' " +
                "WHERE u.id=? AND c.status='ACTIVE'",new String[]{""+usuario})){
            if(!c.moveToFirst()) return false;
            if("GOOGLE".equals(proveedor)) return uidGoogle!=null&&uidGoogle.equals(c.getString(0));
            return ("LOCAL".equals(proveedor)||proveedor.isEmpty())&&c.getInt(1)==1;
        }
    }
}
