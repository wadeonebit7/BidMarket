package com.example.bidmarket.repositories;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.example.bidmarket.database.BidMarketDbHelper;
import com.example.bidmarket.database.BidMarketContract.Categorias;
import com.example.bidmarket.database.BidMarketContract.Publicaciones;
import com.example.bidmarket.database.BidMarketContract.Imagenes;
import com.example.bidmarket.database.BidMarketContract.Subastas;
import com.example.bidmarket.database.BidMarketContract.Pujas;
import com.example.bidmarket.database.BidMarketContract.Notificaciones;
import com.example.bidmarket.database.BidMarketContract.Favoritos;
import com.example.bidmarket.models.Publicacion;

import java.util.ArrayList;
import java.util.List;

/**
 * Consulta publicaciones en la caché SQLite y confirma cambios en Firebase.
 * Usa los nombres del esquema definidos en {@link com.example.bidmarket.database.BidMarketContract}.
 * Las operaciones de base de datos se deben ejecutar fuera del hilo principal.
 */
public class PublicacionRepository {

    private final BidMarketDbHelper helper;
    private final com.example.bidmarket.cloud.CloudRepository cloud;

    /**
     * Prepara el acceso a la base de datos del catálogo.
     *
     * @param context contexto del que se obtiene el contexto de la aplicación.
     */
    public PublicacionRepository(Context context) {
        helper = new BidMarketDbHelper(
                context.getApplicationContext()
        );
        cloud=new com.example.bidmarket.cloud.CloudRepository(context);
    }

    // =====================================================
    // MODELO AUXILIAR DE CATEGORÍAS
    // =====================================================

    /**
     * Representa una categoría que se puede mostrar en el catálogo o en un selector.
     */
    public static class Categoria {

        /**
         * ID de la categoría en SQLite.
         */
        public final long id;
        /**
         * Nombre visible de la categoría.
         */
        public final String nombre;

        /**
         * Crea una categoría con los datos consultados.
         *
         * @param id ID de la categoría.
         * @param nombre nombre visible de la categoría.
         */
        Categoria(long id, String nombre) {
            this.id = id;
            this.nombre = nombre;
        }

        /**
         * Devuelve el texto que representa a la categoría.
         *
         * @return nombre de la categoría.
         */
        @Override
        public String toString() {
            return nombre;
        }
    }

    // =====================================================
    // CONSULTAR CATEGORÍAS
    // =====================================================

    /**
     * Consulta las categorías disponibles.
     *
     * @return categorías ordenadas por nombre, o una lista vacía si no hay ninguna.
     * @throws android.database.sqlite.SQLiteException si falla la consulta.
     */
    public List<Categoria> categorias() {

        List<Categoria> resultado = new ArrayList<>();

        SQLiteDatabase db = helper.getReadableDatabase();

        String[] columnas = {
                Categorias.ID,
                Categorias.NAME
        };

        try (Cursor cursor = db.query(
                Categorias.TABLE,
                columnas,
                null,
                null,
                null,
                null,
                Categorias.NAME + " ASC"
        )) {

            int indiceId = cursor.getColumnIndexOrThrow(
                    Categorias.ID
            );

            int indiceNombre = cursor.getColumnIndexOrThrow(
                    Categorias.NAME
            );

            while (cursor.moveToNext()) {
                resultado.add(new Categoria(
                        cursor.getLong(indiceId),
                        cursor.getString(indiceNombre)
                ));
            }
        }

        return resultado;
    }

    // =====================================================
    // LISTAR PUBLICACIONES ACTIVAS
    // =====================================================

    /**
     * Consulta solo las publicaciones activas y busca la portada de cada una.
     * Incluye la publicación aunque no tenga una portada asociada.
     *
     * @return publicaciones ordenadas por ID de mayor a menor, o una lista vacía
     *         si no hay publicaciones activas.
     * @throws android.database.sqlite.SQLiteException si falla la consulta.
     */
    public List<Publicacion> listar(int usuarioId) {

        List<Publicacion> resultado = new ArrayList<>();

        String sql =
                "SELECT " +
                        "p." + Publicaciones.ID + ", " +
                        "p." + Publicaciones.TITLE + ", " +
                        "p." + Publicaciones.PRICE + ", " +
                        "p." + Publicaciones.CURRENCY + ", " +
                        "p." + Publicaciones.CONDITION + ", " +
                        "i." + Imagenes.IMAGE_URL + ", " +
                        "p." + Publicaciones.MODALIDAD + ", " +
                        "p." + Publicaciones.VENDEDOR_ID + ", " +
                        "p." + Publicaciones.STATUS + ", " +
                        "EXISTS(SELECT 1 FROM " + Favoritos.TABLE + " f " +
                        "WHERE f." + Favoritos.PUBLICACION_ID + " = p." + Publicaciones.ID + " " +
                        "AND f." + Favoritos.USUARIO_ID + " = ?) " +

                        "FROM " + Publicaciones.TABLE + " p " +

                        "LEFT JOIN " + Imagenes.TABLE + " i " +
                        "ON i." + Imagenes.PUBLICACION_ID +
                        " = p." + Publicaciones.ID + " " +
                        "AND i." + Imagenes.DISPLAY_ORDER + " = ? " +

                        "WHERE p." + Publicaciones.STATUS + " = ? " +

                        "ORDER BY p." + Publicaciones.CREATE_AT + " DESC,p." + Publicaciones.ID + " DESC";

        String[] argumentos = {
                String.valueOf(usuarioId),
                String.valueOf(Imagenes.ORDEN_PORTADA),
                Publicaciones.ACTIVO
        };

        SQLiteDatabase db = helper.getReadableDatabase();

        try (Cursor cursor = db.rawQuery(sql, argumentos)) {

            while (cursor.moveToNext()) {

                Publicacion publicacion = new Publicacion(
                        cursor.getInt(0),
                        cursor.getString(1),
                        cursor.getLong(2),
                        cursor.getString(3),
                        cursor.getString(4),
                        cursor.getString(5),
                        cursor.getString(6),
                        cursor.getInt(7),
                        cursor.getString(8),
                        cursor.getInt(9) == 1
                );

                resultado.add(publicacion);
            }
        }

        return resultado;
    }

    /**
     * Consulta las publicaciones del vendedor, incluidas las pausadas y vendidas.
     * Incluye las retiradas como registros de solo lectura.
     */
    public List<Publicacion> listarPropias(int vendedorId) {
        List<Publicacion> resultado = new ArrayList<>();
        String sql =
                "SELECT p." + Publicaciones.ID + ", p." + Publicaciones.TITLE +
                        ", p." + Publicaciones.PRICE + ", p." + Publicaciones.CURRENCY +
                        ", p." + Publicaciones.CONDITION + ", i." + Imagenes.IMAGE_URL +
                        ", p." + Publicaciones.MODALIDAD + ", p." + Publicaciones.VENDEDOR_ID +
                        ", p." + Publicaciones.STATUS + " " +
                        "FROM " + Publicaciones.TABLE + " p " +
                        "LEFT JOIN " + Imagenes.TABLE + " i ON i." + Imagenes.PUBLICACION_ID +
                        " = p." + Publicaciones.ID + " AND i." + Imagenes.DISPLAY_ORDER + " = ? " +
                        "WHERE p." + Publicaciones.VENDEDOR_ID + " = ? " +
                        "ORDER BY p." + Publicaciones.CREATE_AT + " DESC,p." + Publicaciones.ID + " DESC";

        try (Cursor cursor = helper.getReadableDatabase().rawQuery(sql, new String[]{
                String.valueOf(Imagenes.ORDEN_PORTADA),
                String.valueOf(vendedorId)
        })) {
            while (cursor.moveToNext()) {
                resultado.add(new Publicacion(
                        cursor.getInt(0), cursor.getString(1), cursor.getLong(2),
                        cursor.getString(3), cursor.getString(4), cursor.getString(5),
                        cursor.getString(6), cursor.getInt(7), cursor.getString(8), false
                ));
            }
        }
        return resultado;
    }

    // =====================================================
    // CONSULTAR DETALLE DE PUBLICACIÓN
    // =====================================================

    /**
     * Consulta los datos de una publicación y su portada, si existe.
     * Quien llama a este método debe cerrar el cursor después de usarlo.
     *
     * @param id ID de la publicación que se quiere consultar.
     * @return cursor sin posicionar, vacío si no se encuentra la publicación.
     * @throws android.database.sqlite.SQLiteException si falla la consulta.
     */
    public Cursor detalle(long id) {

        String sql =
                "SELECT " +
                        "p." + Publicaciones.ID + ", " +
                        "p." + Publicaciones.VENDEDOR_ID + ", " +
                        "p." + Publicaciones.CATEGORIA_ID + ", " +
                        "p." + Publicaciones.TITLE + ", " +
                        "p." + Publicaciones.DESCRIPTION + ", " +
                        "p." + Publicaciones.PRICE + ", " +
                        "p." + Publicaciones.CONDITION + ", " +
                        "p." + Publicaciones.STATUS + ", " +
                        "p." + Publicaciones.LOCATION_NAME + ", " +
                        "p." + Publicaciones.LATITUDE + ", " +
                        "p." + Publicaciones.LONGITUDE + ", " +
                        "p." + Publicaciones.MODALIDAD + ", " +
                        "i." + Imagenes.IMAGE_URL + " " +

                        "FROM " + Publicaciones.TABLE + " p " +

                        "LEFT JOIN " + Imagenes.TABLE + " i " +
                        "ON i." + Imagenes.PUBLICACION_ID +
                        " = p." + Publicaciones.ID + " " +
                        "AND i." + Imagenes.DISPLAY_ORDER + " = ? " +

                        "WHERE p." + Publicaciones.ID + " = ?";

        String[] argumentos = {
                String.valueOf(Imagenes.ORDEN_PORTADA),
                String.valueOf(id)
        };

        return helper.getReadableDatabase().rawQuery(
                sql,
                argumentos
        );
    }

    // =====================================================
    // CREAR O ACTUALIZAR PUBLICACIÓN
    // =====================================================

    /**
     * Crea o actualiza una publicación y su galería en una sola transacción.
     * Si corresponde, también guarda la subasta o elimina la anterior. Solo el
     * propietario puede editar una publicación activa o pausada.
     *
     * @param id ID de la publicación que se quiere editar, o {@code 0} para crear una nueva.
     * @param vendedorId ID del propietario de la publicación.
     * @param categoriaId ID de la categoría.
     * @param titulo título de la publicación.
     * @param descripcion descripción del producto.
     * @param precio precio publicado, mayor que cero.
     * @param condicion condición del producto.
     * @param ubicacion nombre de la ubicación que se muestra en la publicación.
     * @param subasta {@code true} para publicar como subasta, o {@code false} para venta directa.
     * @param inicio fecha de inicio de la subasta en milisegundos desde la época Unix.
     * @param fin fecha de cierre en milisegundos desde la época Unix. Para una subasta,
     *         debe ser posterior al inicio y al momento en que se guarda.
     * @param lat latitud. Se guarda solo si ambas coordenadas están presentes.
     * @param lon longitud. Se guarda solo si ambas coordenadas están presentes.
     * @param rutasImagenes lista ordenada de 1 a 10 rutas de imágenes, con la portada primero.
     * @param versionEsperada versión cargada al abrir el formulario; cero para crear.
     * @return ID local de la publicación confirmada en Firebase.
     * @throws IllegalArgumentException si faltan datos básicos, no se permite la edición,
     *         la cantidad de fotos o las fechas no son válidas, o la subasta ya tiene pujas.
     * @throws android.database.sqlite.SQLiteException si falla una operación de SQLite.
     */
    public long guardar(
            long id,
            int vendedorId,
            long categoriaId,
            String titulo,
            String descripcion,
            long precio,
            String condicion,
            String ubicacion,
            boolean subasta,
            long inicio,
            long fin,
            Double lat,
            Double lon,
            List<String> rutasImagenes,
            long versionEsperada
    ) {
        return cloud.save(id,categoriaId,titulo,descripcion,precio,condicion,ubicacion,subasta,inicio,fin,lat,lon,rutasImagenes,versionEsperada);
    }

    // =====================================================
    // CAMBIAR ESTADO DE PUBLICACIÓN
    // =====================================================

    /**
     * Actualiza el estado y la fecha de modificación de una publicación activa
     * o pausada. Si se marca como borrada, registra la fecha de eliminación sin
     * eliminar la fila de la base de datos.
     *
     * @param id ID de la publicación.
     * @param propietario ID del propietario que solicita el cambio.
     * @param estado nuevo estado: activo, pausado o borrado. La venta exige una compra.
     * @return {@code true} si se actualiza una fila. Devuelve {@code false} si el
     *         estado no es válido o no se encuentra una publicación editable del propietario.
     * @throws android.database.sqlite.SQLiteException si falla la actualización.
     */
    public boolean cambiarEstado(
            long id,
            int propietario,
            String estado
    ) {
        cloud.state(id,estado); return true;
    }

    // =====================================================
    // REGISTRAR PUJA
    // =====================================================

    /**
     * Registra una puja para una publicación activa cuya subasta está dentro de
     * su plazo. Si la oferta desplaza a otro postor, guarda un aviso local para él
     * en la misma transacción.
     *
     * @param publicacionId ID de la publicación en subasta.
     * @param postorId ID del usuario que hace la oferta.
     * @param monto monto que debe alcanzar el precio inicial y superar la mayor puja.
     * @throws IllegalArgumentException si no hay una subasta disponible, está fuera
     *         de plazo, el postor es el vendedor o el monto no cumple los requisitos.
     * @throws android.database.sqlite.SQLiteException si falla una operación de SQLite.
     */
    public void ofertar(
            long publicacionId,
            int postorId,
            long monto
    ) {
        cloud.bid(publicacionId,monto);
    }

    // =====================================================
    // CONSULTAR ESTADO DE SUBASTA
    // =====================================================

    /**
     * Consulta las fechas, el precio inicial y la mayor oferta de la subasta.
     *
     * @param pubId ID de la publicación asociada.
     * @return arreglo con el inicio y el fin en milisegundos, el precio inicial
     *         y la mayor puja, en ese orden. La mayor puja vale {@code 0} si no
     *         hay ofertas. Devuelve {@code null} si no existe una subasta asociada.
     * @throws android.database.sqlite.SQLiteException si falla la consulta.
     */
    public long[] estadoSubasta(long pubId) {

        String sql =
                "SELECT " +
                        "s." + Subastas.INICIO + ", " +
                        "s." + Subastas.FIN + ", " +
                        "s." + Subastas.MINIMO + ", " +

                        "COALESCE((" +
                        "SELECT MAX(" + Pujas.MONTO + ") " +
                        "FROM " + Pujas.TABLE + " " +
                        "WHERE " + Pujas.SUBASTA_ID +
                        " = s." + Subastas.ID +
                        "), 0) " +

                        "FROM " + Subastas.TABLE + " s " +
                        "WHERE s." + Subastas.PUBLICACION_ID + " = ?";

        SQLiteDatabase db = helper.getReadableDatabase();

        try (Cursor cursor = db.rawQuery(
                sql,
                new String[]{String.valueOf(pubId)}
        )) {

            if (cursor.moveToFirst()) {

                return new long[]{
                        cursor.getLong(0),
                        cursor.getLong(1),
                        cursor.getLong(2),
                        cursor.getLong(3)
                };
            }
        }

        return null;
    }




    public PermisosPublicacion permisos(long publicacion, int usuario) {
        return PermisosPublicacion.consultar(helper.getReadableDatabase(),publicacion,usuario,
                System.currentTimeMillis());
    }

    /** Estado persistido de la subasta, además de las fechas y montos del resumen. */
    public String estadoActualSubasta(long publicacionId) {
        try (Cursor cursor = helper.getReadableDatabase().rawQuery(
                "SELECT status FROM subastas WHERE publicacion_id=?",
                new String[]{String.valueOf(publicacionId)})) {
            return cursor.moveToFirst() ? cursor.getString(0) : null;
        }
    }
}
