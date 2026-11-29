package com.example.bidmarket.repositories;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import com.example.bidmarket.database.BidMarketDbHelper;
import com.example.bidmarket.utils.SecurityUtils;

/** Perfil local y credenciales de BidMarket. Mantiene sincronizadas cuenta y usuario. */
public final class PerfilRepository {
    private final BidMarketDbHelper helper;
    public PerfilRepository(Context context){helper=new BidMarketDbHelper(context.getApplicationContext());}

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
        SQLiteDatabase db=helper.getReadableDatabase();
        Perfil perfil=obtener(db,usuario);
        return disponible(db,usuario,perfil.cuenta,normalizarUsuario(nombre));
    }
    public static boolean disponible(SQLiteDatabase db,int usuario,long cuenta,String nombre){
        if(nombre==null||nombre.trim().isEmpty()) return false;
        try(Cursor c=db.rawQuery(
                "SELECT 1 FROM cuentas WHERE user_name=? COLLATE NOCASE AND id<>? " +
                "UNION ALL SELECT 1 FROM usuarios WHERE user_name=? COLLATE NOCASE AND id<>? LIMIT 1",
                new String[]{nombre,""+cuenta,nombre,""+usuario})){
            return !c.moveToFirst();
        }
    }
    public void guardar(int id,String nombre,String usuario,String descripcion,String foto){
        nombre=nombre==null?"":nombre.trim();
        usuario=normalizarUsuario(usuario);
        descripcion=descripcion==null?"":descripcion.trim();
        if(nombre.isEmpty()||nombre.length()>80) throw new IllegalArgumentException("Nombre: entre 1 y 80 caracteres");
        if(descripcion.length()>500) throw new IllegalArgumentException("Descripción: máximo 500 caracteres");
        SQLiteDatabase db=helper.getWritableDatabase();
        db.beginTransaction();
        try{
            Perfil perfil=obtener(db,id);
            if(!usuario.equals(perfil.usuario)&&!usuario.matches("[A-Za-z0-9_]{3,30}"))
                throw new IllegalArgumentException("Usuario: 3 a 30 letras, números o guiones bajos");
            if(!disponible(db,id,perfil.cuenta,usuario)) throw new IllegalArgumentException("Ese nombre de usuario ya está en uso");
            ContentValues valores=new ContentValues();
            valores.put("name",nombre);valores.put("user_name",usuario);
            db.update("cuentas",valores,"id=?",new String[]{""+perfil.cuenta});
            valores.put("description",descripcion);
            if(foto==null) valores.putNull("profile_picture_url"); else valores.put("profile_picture_url",foto);
            db.update("usuarios",valores,"id=?",new String[]{""+id});
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    public void cambiarContrasena(int usuario,String actual,String nueva,String repetida){
        if(nueva==null||nueva.length()<8||nueva.length()>128||!nueva.equals(repetida))
            throw new IllegalArgumentException("Contraseña: 8 a 128 caracteres y confirmación igual");
        if(nueva.equals(actual)) throw new IllegalArgumentException("La nueva contraseña debe ser diferente");
        SQLiteDatabase db=helper.getWritableDatabase();
        db.beginTransaction();
        try{
            Perfil perfil=obtener(db,usuario);
            if(!perfil.permiteClave) throw new IllegalArgumentException("La contraseña de esta cuenta se administra en Google");
            String hash;
            try(Cursor c=db.rawQuery("SELECT password_hash FROM cuentas WHERE id=?",new String[]{""+perfil.cuenta})){
                if(!c.moveToFirst()) throw new IllegalArgumentException("Cuenta inexistente");
                hash=c.getString(0);
            }
            if(actual==null||!SecurityUtils.verificar(actual,hash)) throw new IllegalArgumentException("La contraseña actual no es correcta");
            ContentValues valores=new ContentValues();
            valores.put("password_hash",SecurityUtils.hashPassword(nueva));
            db.update("cuentas",valores,"id=?",new String[]{""+perfil.cuenta});
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
}
