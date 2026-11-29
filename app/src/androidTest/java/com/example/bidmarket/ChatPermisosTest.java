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
    @Test public void borrador_noCreaConversacionHastaPrimerMensaje(){
        assertEquals(-1,chats.preparar(1,2).chatId);
        assertEquals(0,android.database.DatabaseUtils.longForQuery(db,"SELECT COUNT(*) FROM chats",null));
        assertTrue(chats.historial(1).isEmpty());
        long id=chats.enviarPrimero(1,2,"Me interesa");
        assertEquals(id,chats.preparar(1,2).chatId);
        assertEquals(1,chats.historial(1).size());
        assertTrue(chats.historial(1).get(0).comoVendedor);
        assertFalse(chats.historial(2).get(0).comoVendedor);
    }
    @Test public void interesados_tienenConversacionesSeparadasYPrivadas(){
        long primero=chats.enviarPrimero(1,2,"Consulta A");
        long segundo=chats.enviarPrimero(1,3,"Consulta B");
        assertNotEquals(primero,segundo);
        assertEquals(2,chats.historial(1).size());
        assertEquals(1,chats.historial(2).size());
        assertEquals(segundo,chats.historial(1).get(0).id);
        denegar(()->chats.mensajes(primero,3));
        denegar(()->chats.enviar(primero,3,"Intruso"));
        denegar(()->chats.marcarLeido(primero,3,999));
        denegar(()->chats.iniciar(1,1));
        chats.enviar(primero,1,"Respuesta reciente");
        assertEquals(primero,chats.historial(1).get(0).id);
    }
    @Test public void noLeido_esIndependienteYSeReiniciaParaAmbosEnCadaEnvio(){
        long id=chats.enviarPrimero(1,2,"Primero");
        assertTrue(chats.historial(1).get(0).noLeido);
        assertTrue(chats.historial(2).get(0).noLeido);
        long hasta=chats.mensajes(id,2).get(0).id;
        chats.marcarLeido(id,2,hasta);
        assertFalse(chats.historial(2).get(0).noLeido);
        assertTrue(chats.historial(1).get(0).noLeido);
        chats.marcarLeido(id,1,hasta);
        assertFalse(chats.historial(1).get(0).noLeido);
        chats.enviar(id,1,"Segundo");
        assertTrue(chats.historial(1).get(0).noLeido);
        assertTrue(chats.historial(2).get(0).noLeido);
        chats.marcarLeido(id,2,hasta);
        assertTrue(chats.historial(2).get(0).noLeido);
    }
    @Test public void retirada_preservaHistorialPeroNoAceptaMensajes(){
        long id=chats.enviarPrimero(1,2,"Primero");
        db.execSQL("UPDATE publicaciones SET status='Borrado'");
        assertEquals(1,chats.mensajes(id,2).size());
        assertFalse(chats.detalle(id,2).puedeEnviar);
        denegar(()->chats.enviar(id,1,"No disponible"));
        denegar(()->chats.preparar(1,3));
    }
    @Test public void subasta_soloGanadorYVendedorDespuesDelCierre(){
        long ahora=System.currentTimeMillis();
        db.execSQL("UPDATE publicaciones SET modalidad='SUBASTA'");
        db.execSQL("INSERT INTO subastas(id,publicacion_id,inicio_ms,fin_ms,precio_inicial,status) VALUES(1,1,?,?,100,'ACTIVA')",
                new Object[]{ahora-1000,ahora+60000});
        db.execSQL("INSERT INTO pujas(subasta_id,postor_id,monto,fecha_ms) VALUES(1,2,120,?)",new Object[]{ahora});
        denegar(()->chats.preparar(1,2));
        denegar(()->chats.preparar(1,1));
        db.execSQL("UPDATE subastas SET fin_ms=?",new Object[]{ahora});
        long id=chats.enviarPrimero(1,1,"Ganaste la subasta");
        assertEquals(id,chats.preparar(1,2).chatId);
        denegar(()->chats.preparar(1,3));
        chats.enviar(id,2,"Gracias");
        assertEquals(2,chats.mensajes(id,1).size());
    }
    @Test public void migracionV6_preservaChatsYSolicitudesHistoricas(){
        try(SQLiteDatabase anterior=SQLiteDatabase.create(null)){
            anterior.execSQL("CREATE TABLE chats(id INTEGER PRIMARY KEY,publicacion_id INTEGER)");
            anterior.execSQL("INSERT INTO chats VALUES(10,1)");
            anterior.execSQL("CREATE TABLE solicitudes_compra(id INTEGER PRIMARY KEY,status TEXT)");
            anterior.execSQL("INSERT INTO solicitudes_compra VALUES(1,'PENDIENTE')");
            new BidMarketDbHelper(InstrumentationRegistry.getInstrumentation().getTargetContext()).onUpgrade(anterior,6,7);
            assertEquals(10,android.database.DatabaseUtils.longForQuery(anterior,"SELECT id FROM chats",null));
            assertEquals(0,android.database.DatabaseUtils.longForQuery(anterior,"SELECT lectura_comprador FROM chats",null));
            assertEquals("PENDIENTE",android.database.DatabaseUtils.stringForQuery(anterior,"SELECT status FROM solicitudes_compra",null));
        }
    }
}
