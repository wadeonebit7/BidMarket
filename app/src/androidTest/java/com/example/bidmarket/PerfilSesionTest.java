package com.example.bidmarket;

import android.content.Context;
import android.content.ContextWrapper;
import android.database.Cursor;
import android.database.DatabaseErrorHandler;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.bidmarket.database.BidMarketDbHelper;
import com.example.bidmarket.repositories.PerfilRepository;
import com.example.bidmarket.repositories.SesionRepository;
import com.example.bidmarket.repositories.AuthRepository;
import com.example.bidmarket.utils.SecurityUtils;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class PerfilSesionTest {
    private SQLiteDatabase db;
    private Context contexto;
    private PerfilRepository perfiles;
    private SesionRepository sesiones;
    @Before public void preparar(){
        db=SQLiteDatabase.create(null);db.setForeignKeyConstraintsEnabled(true);
        contexto=new ContextWrapper(InstrumentationRegistry.getInstrumentation().getTargetContext()){
            @Override public Context getApplicationContext(){return this;}
            @Override public SQLiteDatabase openOrCreateDatabase(String nombre,int modo,
                    SQLiteDatabase.CursorFactory factory,DatabaseErrorHandler error){return db;}
        };
        new BidMarketDbHelper(contexto).onCreate(db);
        db.setVersion(BidMarketDbHelper.DATABASE_VERSION);
        String hash=SecurityUtils.hashPassword("claveactual123");
        for(int id=1;id<=2;id++){
            db.execSQL("INSERT INTO cuentas(id,name,user_name,email,password_hash) VALUES(?,?,?,?,?)",
                    new Object[]{id,"Nombre "+id,"usuario"+id,id+"@test.local",hash});
            db.execSQL("INSERT INTO usuarios(id,cuentas_id,name,user_name) VALUES(?,?,?,?)",
                    new Object[]{id,id,"Nombre "+id,"usuario"+id});
        }
        perfiles=new PerfilRepository(contexto);sesiones=new SesionRepository(contexto);
    }
    @After public void cerrar(){db.close();}
    private void denegar(Runnable accion){
        try{accion.run();fail("Debe rechazar la operación");}catch(IllegalArgumentException esperado){}
    }
    @Test public void sesion_exigePerfilExistenteYCuentaActiva(){
        assertTrue(sesiones.esValida(1,"LOCAL",null));
        assertFalse(sesiones.esValida(999,"LOCAL",null));
        for(String estado:new String[]{"SUSPENDED","DELETED"}){
            db.execSQL("UPDATE cuentas SET status=? WHERE id=1",new Object[]{estado});
            assertFalse(sesiones.esValida(1,"LOCAL",null));
        }
    }
    @Test public void sesionGoogle_exigeIdentidadCoincidente(){
        db.execSQL("INSERT INTO auth_identities(usuario_id,provider,provider_uid) VALUES(1,'GOOGLE','uid-1')");
        assertTrue(sesiones.esValida(1,"GOOGLE","uid-1"));
        assertFalse(sesiones.esValida(1,"GOOGLE","otro"));
        assertFalse(sesiones.esValida(1,"GOOGLE",null));
        assertFalse(sesiones.esValida(1,"LOCAL",null));
    }
    @Test public void perfil_sincronizaCuentaYUsuarioYConservaCorreo(){
        perfiles.guardar(1,"Nuevo nombre","@nuevo_usuario","Mi descripción",null);
        PerfilRepository.Perfil perfil=perfiles.obtener(1);
        assertEquals("nuevo_usuario",perfil.usuario);
        assertEquals("Mi descripción",perfil.descripcion);
        assertEquals("1@test.local",perfil.correo);
        assertEquals("Nuevo nombre",DatabaseUtils.stringForQuery(db,"SELECT name FROM cuentas WHERE id=1",null));
        assertEquals("nuevo_usuario",DatabaseUtils.stringForQuery(db,"SELECT user_name FROM cuentas WHERE id=1",null));
    }
    @Test public void usuarioUnico_excluyePropioYRechazaMayusculasDeOtro(){
        assertTrue(perfiles.disponible(1,"@usuario1"));
        assertFalse(perfiles.disponible(1,"USUARIO2"));
        denegar(()->perfiles.guardar(1,"Nombre","USUARIO2","",null));
        assertEquals("usuario1",perfiles.obtener(1).usuario);
        denegar(()->new AuthRepository(contexto).registrarUsuario("Otro","USUARIO1","3@test.local","clave12345"));
    }
    @Test public void contrasena_exigeActualYConfirmacionYActualizaHash(){
        denegar(()->perfiles.cambiarContrasena(1,"incorrecta","nuevaclave123","nuevaclave123"));
        denegar(()->perfiles.cambiarContrasena(1,"claveactual123","nuevaclave123","otra"));
        perfiles.cambiarContrasena(1,"claveactual123","nuevaclave123","nuevaclave123");
        AuthRepository auth=new AuthRepository(contexto);
        assertEquals(-1,auth.iniciarSesion("1@test.local","claveactual123"));
        assertEquals(1,auth.iniciarSesion("1@test.local","nuevaclave123"));
    }
    @Test public void cuentaGoogle_noPermiteCambiarHashLocal(){
        db.execSQL("INSERT INTO auth_identities(usuario_id,provider,provider_uid) VALUES(1,'GOOGLE','uid-1')");
        denegar(()->perfiles.cambiarContrasena(1,"claveactual123","nuevaclave123","nuevaclave123"));
    }
    @Test public void migracionV5_agregaDescripcionSinPerderPerfil(){
        try(SQLiteDatabase anterior=SQLiteDatabase.create(null)){
            anterior.execSQL("CREATE TABLE usuarios(id INTEGER PRIMARY KEY,name TEXT)");
            anterior.execSQL("INSERT INTO usuarios VALUES(1,'Nombre anterior')");
            new BidMarketDbHelper(contexto).onUpgrade(anterior,5,6);
            try(Cursor c=anterior.rawQuery("SELECT name,description FROM usuarios WHERE id=1",null)){
                assertTrue(c.moveToFirst());assertEquals("Nombre anterior",c.getString(0));assertEquals("",c.getString(1));
            }
        }
    }
}
