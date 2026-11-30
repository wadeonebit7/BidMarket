package com.example.bidmarket.repositories;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.example.bidmarket.database.BidMarketContract.Favoritos;
import com.example.bidmarket.database.BidMarketContract.Imagenes;
import com.example.bidmarket.database.BidMarketContract.Publicaciones;
import com.example.bidmarket.database.BidMarketDbHelper;
import com.example.bidmarket.models.Publicacion;

import java.util.ArrayList;
import java.util.List;

/** Gestiona las publicaciones guardadas por cada usuario local. */
public final class FavoritoRepository {
    private final BidMarketDbHelper helper;
    private final com.example.bidmarket.cloud.CloudRepository cloud;

    public FavoritoRepository(Context context) {
        helper = new BidMarketDbHelper(context.getApplicationContext());
        cloud=new com.example.bidmarket.cloud.CloudRepository(context);
    }

    /** Devuelve si una publicación está guardada por el usuario. */
    public boolean esFavorita(int usuarioId, long publicacionId) {
        try (Cursor cursor = helper.getReadableDatabase().query(
                Favoritos.TABLE, new String[]{Favoritos.PUBLICACION_ID},
                Favoritos.USUARIO_ID + " = ? AND " + Favoritos.PUBLICACION_ID + " = ?",
                new String[]{String.valueOf(usuarioId), String.valueOf(publicacionId)},
                null, null, null, "1")) {
            return cursor.moveToFirst();
        }
    }

    /**
     * Guarda o quita una publicación. Las publicaciones propias no pueden guardarse.
     * @return el nuevo estado de favorito.
     */
    public boolean alternar(int usuarioId, long publicacionId) {
        return cloud.saved(usuarioId,publicacionId,!esFavorita(usuarioId,publicacionId));
    }

    /** Lista los favoritos que todavía están activos. */
    public List<Publicacion> listar(int usuarioId) {
        List<Publicacion> resultado = new ArrayList<>();
        String sql =
                "SELECT p." + Publicaciones.ID + ", p." + Publicaciones.TITLE +
                        ", p." + Publicaciones.PRICE + ", p." + Publicaciones.CURRENCY +
                        ", p." + Publicaciones.CONDITION + ", i." + Imagenes.IMAGE_URL +
                        ", p." + Publicaciones.MODALIDAD + ", p." + Publicaciones.VENDEDOR_ID +
                        ", p." + Publicaciones.STATUS + " FROM " + Favoritos.TABLE + " f " +
                        "JOIN " + Publicaciones.TABLE + " p ON p." + Publicaciones.ID +
                        " = f." + Favoritos.PUBLICACION_ID + " " +
                        "LEFT JOIN " + Imagenes.TABLE + " i ON i." + Imagenes.PUBLICACION_ID +
                        " = p." + Publicaciones.ID + " AND i." + Imagenes.DISPLAY_ORDER + " = ? " +
                        "WHERE f." + Favoritos.USUARIO_ID + " = ? AND p." + Publicaciones.STATUS +
                        " = ? ORDER BY f." + Favoritos.SAVE_AT + " DESC";

        try (Cursor cursor = helper.getReadableDatabase().rawQuery(sql, new String[]{
                String.valueOf(Imagenes.ORDEN_PORTADA), String.valueOf(usuarioId),
                Publicaciones.ACTIVO
        })) {
            while (cursor.moveToNext()) {
                resultado.add(new Publicacion(
                        cursor.getInt(0), cursor.getString(1), cursor.getLong(2),
                        cursor.getString(3), cursor.getString(4), cursor.getString(5),
                        cursor.getString(6), cursor.getInt(7), cursor.getString(8), true
                ));
            }
        }
        return resultado;
    }

    private boolean esFavorita(SQLiteDatabase db, int usuarioId, long publicacionId) {
        try (Cursor cursor = db.query(
                Favoritos.TABLE, new String[]{Favoritos.PUBLICACION_ID},
                Favoritos.USUARIO_ID + " = ? AND " + Favoritos.PUBLICACION_ID + " = ?",
                new String[]{String.valueOf(usuarioId), String.valueOf(publicacionId)},
                null, null, null, "1")) {
            return cursor.moveToFirst();
        }
    }
}
