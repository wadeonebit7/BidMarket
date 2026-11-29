package com.example.bidmarket;

import android.content.Context;
import android.content.ContextWrapper;
import android.database.DatabaseErrorHandler;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.bidmarket.database.BidMarketDbHelper;
import com.example.bidmarket.repositories.ChatRepository;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class ChatPermisosTest {
    private SQLiteDatabase db;
    private ChatRepository chats;

    @Before public void preparar() {
        db=SQLiteDatabase.create(null);
        db.setForeignKeyConstraintsEnabled(true);
        Context contexto=new ContextWrapper(InstrumentationRegistry.getInstrumentation().getTargetContext()) {
            @Override public Context getApplicationContext(){return this;}
            @Override public SQLiteDatabase openOrCreateDatabase(String nombre,int modo,
                    SQLiteDatabase.CursorFactory factory,DatabaseErrorHandler error){return db;}
        };
        new BidMarketDbHelper(contexto).onCreate(db);
        db.setVersion(BidMarketDbHelper.DATABASE_VERSION);
        for(int id=1;id<=3;id++){
            db.execSQL("INSERT INTO cuentas(id,user_name,email,password_hash) VALUES(?,?,?,?)",
                    new Object[]{id,"usuario"+id,id+"@test.local","hash"});
            db.execSQL("INSERT INTO usuarios(id,cuentas_id,user_name) VALUES(?,?,?)",
                    new Object[]{id,id,"usuario"+id});
        }
        db.execSQL("INSERT INTO publicaciones(id,vendedor_id,categoria_id,title,price,condition,location_name)" +
                " VALUES(1,1,1,'Producto',100,'Nuevo','Iquique')");
        chats=new ChatRepository(contexto);
    }
    @After public void cerrar(){db.close();}
    private void denegar(Runnable accion){
        try{accion.run();fail("Debe denegar el acceso");}
        catch(IllegalArgumentException esperado){}
    }
    private void confirmar(){
        db.execSQL("INSERT INTO compras(publicacion_id,comprador_id,vendedor_id,precio_acordado,fecha_ms)" +
                " VALUES(1,2,1,100,100)");
        db.execSQL("UPDATE publicaciones SET status='Vendido'");
    }

    @Test public void antesDeConfirmar_noSePuedeIniciarChat(){
        denegar(()->chats.iniciar(1,2));
        denegar(()->chats.iniciar(1,1));
    }
    @Test public void compraConfirmada_ambasPartesAbrenMismoChat(){
        confirmar();
        long id=chats.iniciar(1,1);
        assertEquals(id,chats.iniciar(1,2));
        denegar(()->chats.iniciar(1,3));
        chats.enviar(id,1,"Hola comprador");
        chats.enviar(id,2,"Hola vendedor");
        assertEquals(2,chats.mensajes(id,2).size());
        denegar(()->chats.mensajes(id,3));
        denegar(()->chats.enviar(id,3,"Intruso"));
        denegar(()->chats.titulo(id,3));
    }
    @Test public void chatsHeredadosDeNoCompradores_noPermitenLecturaNiEnvio(){
        db.execSQL("INSERT INTO chats(id,publicacion_id,comprador_id,vendedor_id,creado_ms)" +
                " VALUES(10,1,3,1,1)");
        confirmar();
        assertTrue(chats.historial(3).isEmpty());
        assertTrue(chats.historial(1).isEmpty());
        denegar(()->chats.mensajes(10,3));
        denegar(()->chats.enviar(10,1,"No autorizado"));
        denegar(()->chats.titulo(10,1));
    }
    @Test public void subastaAdjudicada_soloGanadorPuedeContactar(){
        db.execSQL("UPDATE publicaciones SET modalidad='SUBASTA'");
        db.execSQL("INSERT INTO subastas(id,publicacion_id,inicio_ms,fin_ms,precio_inicial,status)" +
                " VALUES(1,1,1,2,100,'ACTIVA')");
        db.execSQL("INSERT INTO pujas(subasta_id,postor_id,monto,fecha_ms) VALUES(1,2,120,1)");
        long id=chats.iniciar(1,2);
        assertEquals(id,chats.iniciar(1,1));
        denegar(()->chats.iniciar(1,3));
        db.execSQL("UPDATE compras SET status='CANCELADA'");
        denegar(()->chats.enviar(id,2,"Compra cancelada"));
        assertTrue(chats.historial(2).isEmpty());
    }
}
