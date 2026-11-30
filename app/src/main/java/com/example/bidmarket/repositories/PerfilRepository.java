package com.example.bidmarket.repositories;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import com.example.bidmarket.database.BidMarketDbHelper;

/** Perfil local y credenciales de BidMarket. Mantiene sincronizadas cuenta y usuario. */
public final class PerfilRepository {
    private final BidMarketDbHelper helper;
    private final com.example.bidmarket.cloud.CloudRepository cloud;
    public PerfilRepository(Context context){helper=new BidMarketDbHelper(context.getApplicationContext());
        cloud=new com.example.bidmarket.cloud.CloudRepository(context);}

    public static final class Perfil {
        public final long cuenta;
        public final String nombre, usuario, descripcion, foto, correo;
        public final boolean google,permiteClave;
        Perfil(Cursor c){
            cuenta=c.getLong(0); nombre=c.getString(1); usuario=c.getString(2);
            descripcion=c.getString(3); foto=c.getString(4); correo=c.getString(5); google=c.getInt(6)==1;permiteClave=c.getInt(7)==1;
        }
    }
    public Perfil obtener(int usuario){
        return obtener(helper.getReadableDatabase(),usuario);
    }
    private Perfil obtener(SQLiteDatabase db,int usuario){
        try(Cursor c=db.rawQuery(
                "SELECT c.id,u.name,u.user_name,u.description,u.profile_picture_url,c.email," +
                "EXISTS(SELECT 1 FROM auth_identities a WHERE a.usuario_id=u.id AND a.provider='GOOGLE'),c.local_password_enabled " +
                "FROM usuarios u JOIN cuentas c ON c.id=u.cuentas_id WHERE u.id=? AND c.status='ACTIVE'",
                new String[]{""+usuario})){
            if(!c.moveToFirst()) throw new IllegalArgumentException("La cuenta no está activa");
            return new Perfil(c);
        }
    }

    public static String normalizarUsuario(String valor){
        String usuario=valor==null?"":valor.trim();
        return usuario.startsWith("@")?usuario.substring(1):usuario;
    }
    public boolean disponible(int usuario,String nombre){
        return cloud.username(normalizarUsuario(nombre));
    }

    public void guardar(int id,String nombre,String usuario,String descripcion,String foto){
        cloud.saveProfile(nombre,normalizarUsuario(usuario),descripcion,foto);
    }
    public void cambiarContrasena(int usuario,String actual,String nueva,String repetida){
        cloud.password(actual,nueva,repetida);
    }
}
