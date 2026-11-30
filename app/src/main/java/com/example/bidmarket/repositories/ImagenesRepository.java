package com.example.bidmarket.repositories;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.example.bidmarket.database.BidMarketContract.Imagenes;
import com.example.bidmarket.database.BidMarketDbHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Consulta las fotografías confirmadas en la caché de cada publicación.
 * El orden empieza en 1 y la primera ruta corresponde a la portada.
 */
public final class ImagenesRepository {

    private final BidMarketDbHelper helper;

    /**
     * Prepara el acceso a las rutas guardadas en SQLite.
     *
     * @param context contexto del que se obtiene el contexto de la aplicación.
     */
    public ImagenesRepository(Context context) {
        helper = new BidMarketDbHelper(
                context.getApplicationContext()
        );
    }

    /**
     * Consulta las rutas de una publicación en el orden en que se muestran.
     *
     * @param publicacionId ID de la publicación que se quiere consultar.
     * @return rutas desde la portada hasta la última imagen, o una lista vacía
     *         si la publicación no tiene fotografías asociadas.
     * @throws android.database.sqlite.SQLiteException si falla la consulta.
     */
    public List<String> listar(long publicacionId) {

        List<String> imagenes = new ArrayList<>();

        SQLiteDatabase db = helper.getReadableDatabase();

        String[] columnas = {
                Imagenes.IMAGE_URL
        };

        String seleccion =
                Imagenes.PUBLICACION_ID + " = ?";

        String[] argumentos = {
                String.valueOf(publicacionId)
        };

        String orden =
                Imagenes.DISPLAY_ORDER + " ASC";

        try (Cursor cursor = db.query(
                Imagenes.TABLE,
                columnas,
                seleccion,
                argumentos,
                null,
                null,
                orden
        )) {

            int indiceImagen = cursor.getColumnIndexOrThrow(
                    Imagenes.IMAGE_URL
            );

            while (cursor.moveToNext()) {
                imagenes.add(
                        cursor.getString(indiceImagen)
                );
            }
        }

        return imagenes;
    }

}
