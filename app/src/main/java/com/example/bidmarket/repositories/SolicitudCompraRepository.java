package com.example.bidmarket.repositories;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import com.example.bidmarket.database.BidMarketDbHelper;

/** Acceso al historial del flujo anterior; la interfaz actual usa conversaciones directas. */
@Deprecated
public final class SolicitudCompraRepository {
    private final BidMarketDbHelper helper;

    public SolicitudCompraRepository(Context context) {
        helper = new BidMarketDbHelper(context.getApplicationContext());
    }

    public static final class Solicitud {
        public final int comprador;
        public final String nombre;
        public final double precio;

        Solicitud(int comprador, String nombre, double precio) {
            this.comprador = comprador;
            this.nombre = nombre;
            this.precio = precio;
        }
    }

    /** Permite indicar disponibilidad sin exponer datos del comprador. */
    public boolean hayPendiente(long publicacion) {
        try (Cursor c = helper.getReadableDatabase().rawQuery(
                "SELECT id FROM solicitudes_compra WHERE publicacion_id=? AND status='PENDIENTE'",
                new String[]{"" + publicacion})) {
            return c.moveToFirst();
        }
    }

    /** Solo los participantes pueden consultar los datos de una solicitud. */
    public Solicitud pendiente(long publicacion, int usuario) {
        try (Cursor c = helper.getReadableDatabase().rawQuery(
                "SELECT s.comprador_id,u.user_name,s.precio FROM solicitudes_compra s " +
                "JOIN publicaciones p ON p.id=s.publicacion_id " +
                "JOIN usuarios u ON u.id=s.comprador_id " +
                "WHERE s.publicacion_id=? AND s.status='PENDIENTE' " +
                "AND (s.comprador_id=? OR p.vendedor_id=?)",
                new String[]{"" + publicacion, "" + usuario, "" + usuario})) {
            return c.moveToFirst() ? new Solicitud(c.getInt(0), c.getString(1), c.getDouble(2)) : null;
        }
    }

    public void solicitar(long publicacion, int comprador) {
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            int vendedor;
            double precio;
            try (Cursor c = db.rawQuery(
                    "SELECT vendedor_id,price FROM publicaciones WHERE id=? " +
                    "AND status='Activo' AND modalidad='VENTA'",
                    new String[]{"" + publicacion})) {
                if (!c.moveToFirst()) throw new IllegalArgumentException("Publicación no disponible");
                vendedor = c.getInt(0);
                precio = c.getDouble(1);
            }
            if (comprador == vendedor) throw new IllegalArgumentException("No puedes comprar tu producto");
            validarCuenta(db, comprador);
            if (!PermisosPublicacion.consultar(db,publicacion,comprador,System.currentTimeMillis()).comprar) {
                throw new IllegalArgumentException("La publicación no admite solicitudes de compra");
            }
            try (Cursor c = db.rawQuery("SELECT id FROM solicitudes_compra " +
                    "WHERE publicacion_id=? AND status='PENDIENTE'", new String[]{"" + publicacion})) {
                if (c.moveToFirst()) throw new IllegalArgumentException("Esta publicación ya tiene una solicitud pendiente");
            }
            ContentValues valores = new ContentValues();
            valores.put("publicacion_id", publicacion);
            valores.put("comprador_id", comprador);
            valores.put("precio", precio);
            valores.put("fecha_ms", System.currentTimeMillis());
            db.insertOrThrow("solicitudes_compra", null, valores);
            avisar(db, vendedor, "Nueva solicitud de compra para la publicación #" + publicacion +
                    ". Revísala en Mi espacio > Mis publicaciones.");
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    /** El vendedor acepta/rechaza; el comprador únicamente puede cancelar. */
    public void resolver(long publicacion, int usuario, String decision) {
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            long solicitud;
            int comprador, vendedor;
            double precio;
            String estado;
            try (Cursor c = db.rawQuery(
                    "SELECT s.id,s.comprador_id,p.vendedor_id,s.precio,p.status " +
                    "FROM solicitudes_compra s JOIN publicaciones p ON p.id=s.publicacion_id " +
                    "WHERE s.publicacion_id=? AND s.status='PENDIENTE'",
                    new String[]{"" + publicacion})) {
                if (!c.moveToFirst()) throw new IllegalArgumentException("Ya no hay una solicitud pendiente");
                solicitud = c.getLong(0); comprador = c.getInt(1); vendedor = c.getInt(2);
                precio = c.getDouble(3); estado = c.getString(4);
            }
            boolean cancelar = "CANCELADA".equals(decision);
            if (cancelar ? usuario != comprador :
                    (usuario != vendedor || !("ACEPTADA".equals(decision) || "RECHAZADA".equals(decision)))) {
                throw new IllegalArgumentException("Operación no autorizada");
            }
            validarCuenta(db, usuario);
            if ("ACEPTADA".equals(decision)) {
                if (!"Activo".equals(estado)) throw new IllegalArgumentException("La publicación no está activa");
                validarCuenta(db, comprador);
                ContentValues compra = new ContentValues();
                compra.put("publicacion_id", publicacion);
                compra.put("comprador_id", comprador);
                compra.put("vendedor_id", vendedor);
                compra.put("precio_acordado", precio);
                compra.put("fecha_ms", System.currentTimeMillis());
                db.insertOrThrow("compras", null, compra);
                ContentValues publicacionValores = new ContentValues();
                publicacionValores.put("status", "Vendido");
                publicacionValores.put("update_at", System.currentTimeMillis() / 1000);
                db.update("publicaciones", publicacionValores, "id=?", new String[]{"" + publicacion});
            }
            ContentValues valores = new ContentValues();
            valores.put("status", decision);
            db.update("solicitudes_compra", valores, "id=?", new String[]{"" + solicitud});
            avisar(db, cancelar ? vendedor : comprador,
                    "Solicitud " + decision.toLowerCase(java.util.Locale.ROOT) +
                            " para la publicación #" + publicacion);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    private static void validarCuenta(SQLiteDatabase db, int usuario) {
        try (Cursor c = db.rawQuery("SELECT u.id FROM usuarios u JOIN cuentas c ON c.id=u.cuentas_id " +
                "WHERE u.id=? AND c.status='ACTIVE'", new String[]{"" + usuario})) {
            if (!c.moveToFirst()) throw new IllegalArgumentException("Cuenta inexistente o inactiva");
        }
    }

    private static void avisar(SQLiteDatabase db, int usuario, String texto) {
        ContentValues valores = new ContentValues();
        valores.put("usuario_id", usuario);
        valores.put("mensaje", texto);
        valores.put("fecha_ms", System.currentTimeMillis());
        db.insertOrThrow("notificaciones", null, valores);
    }
}
