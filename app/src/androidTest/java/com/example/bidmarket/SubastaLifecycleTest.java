package com.example.bidmarket;

import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.bidmarket.database.BidMarketDbHelper;
import com.example.bidmarket.repositories.SubastaLifecycle;
import com.example.bidmarket.repositories.PublicacionRepository;
import android.content.Context;
import android.content.ContextWrapper;
import android.database.DatabaseErrorHandler;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Regresiones de adjudicación contra el esquema SQLite real, en memoria. */
@RunWith(AndroidJUnit4.class)
public class SubastaLifecycleTest {
    private SQLiteDatabase db;

    @Before public void preparar() {
        db = SQLiteDatabase.create(null);
        db.setForeignKeyConstraintsEnabled(true);
        new BidMarketDbHelper(InstrumentationRegistry.getInstrumentation().getTargetContext())
                .onCreate(db);
        for (int id = 1; id <= 3; id++) {
            db.execSQL("INSERT INTO cuentas(id,user_name,email,password_hash) VALUES(?,?,?,?)",
                    new Object[]{id, "usuario" + id, id + "@test.local", "hash"});
            db.execSQL("INSERT INTO usuarios(id,cuentas_id,user_name) VALUES(?,?,?)",
                    new Object[]{id, id, "usuario" + id});
        }
        db.execSQL("INSERT INTO publicaciones(id,vendedor_id,categoria_id,title,price," +
                "condition,location_name,modalidad) VALUES(1,1,1,'Producto',100,'Nuevo','Iquique','SUBASTA')");
        db.execSQL("INSERT INTO subastas(id,publicacion_id,inicio_ms,fin_ms,precio_inicial,status)" +
                " VALUES(1,1,100,200,100,'ACTIVA')");
    }

    @After public void cerrar() { db.close(); }

    private long numero(String sql) { return DatabaseUtils.longForQuery(db, sql, null); }
    private String texto(String sql) { return DatabaseUtils.stringForQuery(db, sql, null); }
    private void pujar(int usuario, int monto) {
        db.execSQL("INSERT INTO pujas(subasta_id,postor_id,monto,fecha_ms) VALUES(1,?,?,150)",
                new Object[]{usuario, monto});
    }

    private PublicacionRepository repositorioAislado() {
        db.setVersion(BidMarketDbHelper.DATABASE_VERSION);
        Context contexto = new ContextWrapper(
                InstrumentationRegistry.getInstrumentation().getTargetContext()) {
            @Override public Context getApplicationContext() { return this; }
            @Override public SQLiteDatabase openOrCreateDatabase(String nombre, int modo,
                    SQLiteDatabase.CursorFactory factory, DatabaseErrorHandler errorHandler) {
                return db;
            }
        };
        return new PublicacionRepository(contexto);
    }

    @Test public void ofertar_rechazaEstadosTerminalesAunqueElPlazoEsteVigente() {
        long ahora = System.currentTimeMillis();
        db.execSQL("UPDATE subastas SET inicio_ms=?,fin_ms=?",
                new Object[]{ahora - 1000, ahora + 60000});
        PublicacionRepository repo = repositorioAislado();
        for (String estado : new String[]{"CANCELADA", "FINALIZADA"}) {
            db.execSQL("UPDATE subastas SET status=?", new Object[]{estado});
            try {
                repo.ofertar(1, 2, 120);
                fail("No se permiten ofertas en " + estado);
            } catch (IllegalArgumentException esperado) {
                assertEquals(0, numero("SELECT COUNT(*) FROM pujas"));
            }
        }
    }

    @Test public void ofertar_activaProgramadaYValidaMontoYPostor() {
        long ahora = System.currentTimeMillis();
        db.execSQL("UPDATE subastas SET status='PROGRAMADA',inicio_ms=?,fin_ms=?",
                new Object[]{ahora - 1000, ahora + 60000});
        PublicacionRepository repo = repositorioAislado();
        repo.ofertar(1, 2, 120);
        for (int postor : new int[]{1, 99, 3}) {
            try {
                repo.ofertar(1, postor, 120);
                fail("Debe rechazar vendedor, usuario inexistente u oferta igual");
            } catch (IllegalArgumentException esperado) {
                assertEquals(1, numero("SELECT COUNT(*) FROM pujas"));
            }
        }
        assertEquals("ACTIVA", texto("SELECT status FROM subastas"));
    }

    @Test public void cierre_adjudicaMayorOfertaUnaSolaVez() {
        pujar(2, 120);
        pujar(3, 160);
        SubastaLifecycle.actualizar(db, 200);
        SubastaLifecycle.actualizar(db, 300);
        assertEquals("FINALIZADA", texto("SELECT status FROM subastas"));
        assertEquals("Vendido", texto("SELECT status FROM publicaciones"));
        assertEquals(1, numero("SELECT COUNT(*) FROM compras"));
        assertEquals(3, numero("SELECT comprador_id FROM compras"));
        assertEquals(160, numero("SELECT precio_acordado FROM compras"));
        assertEquals(2, numero("SELECT COUNT(*) FROM notificaciones"));
    }

    @Test public void sinOfertas_finalizaYPausaSinCompra() {
        SubastaLifecycle.actualizar(db, 200);
        assertEquals("FINALIZADA", texto("SELECT status FROM subastas"));
        assertEquals("Pausado", texto("SELECT status FROM publicaciones"));
        assertEquals(0, numero("SELECT COUNT(*) FROM compras"));
        assertEquals(1, numero("SELECT COUNT(*) FROM notificaciones"));
    }

    @Test public void cancelada_noAdjudicaAunqueTengaOfertas() {
        pujar(2, 120);
        db.execSQL("UPDATE subastas SET status='CANCELADA'");
        SubastaLifecycle.actualizar(db, 300);
        assertEquals("CANCELADA", texto("SELECT status FROM subastas"));
        assertEquals(0, numero("SELECT COUNT(*) FROM compras"));
    }

    @Test public void programada_soloSeActivaAlLlegarElInicio() {
        db.execSQL("UPDATE subastas SET status='PROGRAMADA'");
        SubastaLifecycle.actualizar(db, 99);
        assertEquals("PROGRAMADA", texto("SELECT status FROM subastas"));
        SubastaLifecycle.actualizar(db, 100);
        assertEquals("ACTIVA", texto("SELECT status FROM subastas"));
        assertEquals(0, numero("SELECT COUNT(*) FROM compras"));
    }

    @Test public void falloAlNotificar_revierteTodaLaAdjudicacion() {
        pujar(2, 120);
        db.execSQL("CREATE TRIGGER impedir_aviso BEFORE INSERT ON notificaciones " +
                "BEGIN SELECT RAISE(ABORT,'fallo simulado'); END");
        try {
            SubastaLifecycle.actualizar(db, 200);
            fail("La transacción debe fallar");
        } catch (android.database.SQLException esperado) {
            assertEquals("ACTIVA", texto("SELECT status FROM subastas"));
            assertEquals("Activo", texto("SELECT status FROM publicaciones"));
            assertEquals(0, numero("SELECT COUNT(*) FROM compras"));
        }
    }
}
