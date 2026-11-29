package com.example.bidmarket.repositories;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.example.bidmarket.database.BidMarketContract.*;

/** Actualiza y adjudica subastas locales en una transacción idempotente. */
public final class SubastaLifecycle {
    private SubastaLifecycle() {}

    public static void actualizar(SQLiteDatabase db, long ahora) {
        db.beginTransaction();
        try {
            try (Cursor c = db.rawQuery(
                    "SELECT s.id, s.publicacion_id, p.vendedor_id, p.status, s.fin_ms " +
                    "FROM subastas s JOIN publicaciones p ON p.id=s.publicacion_id " +
                    "WHERE s.status IN (?,?)",
                    new String[]{Subastas.PROGRAMADA, Subastas.ACTIVA})) {
                while (c.moveToNext()) {
                    long subasta = c.getLong(0), publicacion = c.getLong(1);
                    int vendedor = c.getInt(2);
                    String estado = c.getString(3);
                    if (Publicaciones.BORRADO.equals(estado) || Publicaciones.VENDIDO.equals(estado)) {
                        estadoSubasta(db, subasta, Subastas.CANCELADA);
                        continue;
                    }
                    if (ahora < c.getLong(4)) continue;

                    int ganador = -1;
                    long monto = 0;
                    try (Cursor puja = db.rawQuery(
                            "SELECT postor_id, monto_clp FROM pujas WHERE subasta_id=? " +
                            "ORDER BY monto_clp DESC, fecha_ms ASC, id ASC LIMIT 1",
                            new String[]{String.valueOf(subasta)})) {
                        if (puja.moveToFirst()) {
                            ganador = puja.getInt(0);
                            monto = puja.getLong(1);
                        }
                    }
                    ContentValues publicacionValores = new ContentValues();
                    publicacionValores.put(Publicaciones.STATUS,
                            ganador > 0 ? Publicaciones.VENDIDO : Publicaciones.PAUSADO);
                    publicacionValores.put(Publicaciones.UPDATE_AT, ahora);
                    db.update(Publicaciones.TABLE, publicacionValores, "id=?",
                            new String[]{String.valueOf(publicacion)});

                    if (ganador > 0) {
                        ContentValues compra = new ContentValues();
                        compra.put(Compras.PUBLICACION_ID, publicacion);
                        compra.put(Compras.COMPRADOR_ID, ganador);
                        compra.put(Compras.VENDEDOR_ID, vendedor);
                        compra.put(Compras.PRECIO_ACORDADO, monto);
                        compra.put(Compras.FECHA, c.getLong(4));
                        db.insertOrThrow(Compras.TABLE, null, compra);
                        avisar(db, ganador, "Ganaste la subasta de la publicación #" +
                                publicacion + " por CLP $" + monto, ahora);
                        avisar(db, vendedor, "Subasta adjudicada: publicación #" +
                                publicacion + ", comprador #" + ganador + ", CLP $" + monto, ahora);
                    } else {
                        avisar(db, vendedor, "La subasta de la publicación #" + publicacion +
                                " finalizó sin ofertas. La publicación quedó pausada.", ahora);
                    }
                    estadoSubasta(db, subasta, Subastas.FINALIZADA);
                }
            }
            db.execSQL("UPDATE subastas SET status=? WHERE status=? AND inicio_ms<=? AND fin_ms>?",
                    new Object[]{Subastas.ACTIVA, Subastas.PROGRAMADA, ahora, ahora});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static void estadoSubasta(SQLiteDatabase db, long id, String estado) {
        ContentValues valores = new ContentValues();
        valores.put(Subastas.STATUS, estado);
        db.update(Subastas.TABLE, valores, "id=?", new String[]{String.valueOf(id)});
    }

    private static void avisar(SQLiteDatabase db, int usuario, String mensaje, long ahora) {
        ContentValues valores = new ContentValues();
        valores.put(Notificaciones.USUARIO_ID, usuario);
        valores.put(Notificaciones.MENSAJE, mensaje);
        valores.put(Notificaciones.FECHA, ahora);
        db.insertOrThrow(Notificaciones.TABLE, null, valores);
    }
}
