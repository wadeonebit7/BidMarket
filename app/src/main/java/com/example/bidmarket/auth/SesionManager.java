package com.example.bidmarket.auth;

import android.content.Context;
import android.content.SharedPreferences;
import com.example.bidmarket.repositories.SesionRepository;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

/** Comprobación en segundo plano; descarta preferencias huérfanas o cuentas inactivas. */
public final class SesionManager {
    private SesionManager(){}
    public static int validar(Context context) {
        SharedPreferences prefs=context.getSharedPreferences("MisPreferencias",Context.MODE_PRIVATE);
        int id=prefs.getInt("usuario_id",-1);
        String proveedor=prefs.getString("auth_provider","");
        FirebaseUser google=FirebaseAuth.getInstance().getCurrentUser();
        boolean valida=false;
        try {
            valida=new SesionRepository(context).esValida(id,proveedor,
                    google==null?null:google.getUid());
        } catch(RuntimeException error) {
            android.util.Log.w("BidMarketSession","No se pudo validar la sesión",error);
        }
        if(valida) return id;
        if(prefs.getInt("usuario_id",-1)==id
                &&proveedor.equals(prefs.getString("auth_provider",""))){
            prefs.edit().remove("usuario_id").remove("auth_provider").apply();
            if("GOOGLE".equals(proveedor)) FirebaseAuth.getInstance().signOut();
        }
        return -1;
    }
}
