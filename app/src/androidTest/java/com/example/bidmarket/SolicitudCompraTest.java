package com.example.bidmarket;

import android.content.Context;
import android.content.ContextWrapper;
import android.database.DatabaseErrorHandler;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.bidmarket.database.BidMarketDbHelper;
import com.example.bidmarket.repositories.PublicacionRepository;
import com.example.bidmarket.repositories.SolicitudCompraRepository;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class SolicitudCompraTest {
    private SQLiteDatabase db;
    private Context contexto;
    private SolicitudCompraRepository repo;

    @Before public void preparar() {
        db = SQLiteDatabase.create(null);
        db.setForeignKeyConstraintsEnabled(true);
        contexto = new ContextWrapper(InstrumentationRegistry.getInstrumentation().getTargetContext()) {
            @Override public Context getApplicationContext() { return this; }
            @Override public SQLiteDatabase openOrCreateDatabase(String nombre, int modo,
                    SQLiteDatabase.CursorFactory factory, DatabaseErrorHandler error) { return db; }
        };
        new BidMarketDbHelper(contexto).onCreate(db);
        db.setVersion(BidMarketDbHelper.DATABASE_VERSION);
        for (int id=1; id<=3; id++) {
            db.execSQL("INSERT INTO cuentas(id,user_name,email,password_hash) VALUES(?,?,?,?)",
                    new Object[]{id,"usuario"+id,id+"@test.local","hash"});
            db.execSQL("INSERT INTO usuarios(id,cuentas_id,user_name) VALUES(?,?,?)",
                    new Object[]{id,id,"usuario"+id});
        }
        db.execSQL("INSERT INTO publicaciones(id,vendedor_id,categoria_id,title,price,condition,location_name)" +
                " VALUES(1,1,1,'Producto',100,'Nuevo','Iquique')");
        repo = new SolicitudCompraRepository(contexto);
    }
    @After public void cerrar() { db.close(); }
    private long numero(String sql) { return DatabaseUtils.longForQuery(db,sql,null); }
    private String texto(String sql) { return DatabaseUtils.stringForQuery(db,sql,null); }
    private void rechazarOperacion(Runnable accion) {
        try { accion.run(); fail("Debe rechazar la operación"); }
        catch (IllegalArgumentException esperado) { }
    }

    @Test public void solicitar_noConfirmaVentaHastaAceptacionDelVendedor() {
        repo.solicitar(1,2);
        assertEquals("Activo",texto("SELECT status FROM publicaciones"));
        assertEquals(0,numero("SELECT COUNT(*) FROM compras"));
        rechazarOperacion(()->repo.resolver(1,3,"ACEPTADA"));
        repo.resolver(1,1,"ACEPTADA");
        assertEquals("Vendido",texto("SELECT status FROM publicaciones"));
        assertEquals(2,numero("SELECT comprador_id FROM compras"));
        assertEquals(100,numero("SELECT precio_acordado FROM compras"));
        rechazarOperacion(()->repo.resolver(1,1,"ACEPTADA"));
        assertEquals(1,numero("SELECT COUNT(*) FROM compras"));
    }

    @Test public void rechazoYCancelacion_permitenNuevaSolicitudSinPerderHistorial() {
        repo.solicitar(1,2);
        rechazarOperacion(()->repo.solicitar(1,3));
        repo.resolver(1,1,"RECHAZADA");
        repo.solicitar(1,3);
        rechazarOperacion(()->repo.resolver(1,2,"CANCELADA"));
        repo.resolver(1,3,"CANCELADA");
        repo.solicitar(1,2);
        assertEquals(3,numero("SELECT COUNT(*) FROM solicitudes_compra"));
        assertEquals(0,numero("SELECT COUNT(*) FROM compras"));
    }

    @Test public void estados_propietarioPuedeReactivarYTerminalesSonSoloLectura() {
        PublicacionRepository publicaciones = new PublicacionRepository(contexto);
        assertTrue(publicaciones.cambiarEstado(1,1,"Pausado"));
        assertEquals(1,publicaciones.listarPropias(1).size());
        assertTrue(publicaciones.cambiarEstado(1,1,"Activo"));
        assertFalse(publicaciones.cambiarEstado(1,1,"Vendido"));
        assertTrue(publicaciones.cambiarEstado(1,1,"Borrado"));
        assertEquals(1,publicaciones.listarPropias(1).size());
        assertFalse(publicaciones.cambiarEstado(1,1,"Activo"));
    }

    @Test public void pendiente_bloqueaCambiosYAutoCompra() {
        rechazarOperacion(()->repo.solicitar(1,1));
        repo.solicitar(1,2);
        PublicacionRepository publicaciones = new PublicacionRepository(contexto);
        rechazarOperacion(()->publicaciones.cambiarEstado(1,1,"Borrado"));
        assertEquals("Activo",texto("SELECT status FROM publicaciones"));
    }

    @Test public void migracionV4_preservaComprasConfirmadas() {
        db.execSQL("DROP TABLE solicitudes_compra");
        db.execSQL("INSERT INTO compras(publicacion_id,comprador_id,vendedor_id,precio_acordado,fecha_ms)" +
                " VALUES(1,2,1,100,123)");
        new BidMarketDbHelper(contexto).onUpgrade(db,4,5);
        assertEquals(1,numero("SELECT COUNT(*) FROM compras"));
        assertEquals(0,numero("SELECT COUNT(*) FROM solicitudes_compra"));
        assertEquals("CONFIRMADA",texto("SELECT status FROM compras"));
    }
}
