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
import com.example.bidmarket.database.BidMarketContract.Compras;
import com.example.bidmarket.database.BidMarketContract.Notificaciones;
import com.example.bidmarket.database.BidMarketContract.Favoritos;
import com.example.bidmarket.models.Publicacion;

import java.util.ArrayList;
import java.util.List;

/**
 * Consulta y guarda publicaciones, ventas directas y subastas en SQLite.
 * Usa los nombres del esquema definidos en {@link com.example.bidmarket.database.BidMarketContract}.
 * Las operaciones de base de datos se deben ejecutar fuera del hilo principal.
 */
public class PublicacionRepository {

    private final BidMarketDbHelper helper;
    private final Context contexto;

    /**
     * Prepara el acceso a la base de datos del catálogo.
     *
     * @param context contexto del que se obtiene el contexto de la aplicación.
     */
    public PublicacionRepository(Context context) {
        contexto = context.getApplicationContext();
        helper = new BidMarketDbHelper(
                context.getApplicationContext()
        );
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
        actualizarSubastas();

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

                        "ORDER BY p." + Publicaciones.ID + " DESC";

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
                        cursor.getDouble(2),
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
        actualizarSubastas();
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
                        "ORDER BY p." + Publicaciones.ID + " DESC";

        try (Cursor cursor = helper.getReadableDatabase().rawQuery(sql, new String[]{
                String.valueOf(Imagenes.ORDEN_PORTADA),
                String.valueOf(vendedorId)
        })) {
            while (cursor.moveToNext()) {
                resultado.add(new Publicacion(
                        cursor.getInt(0), cursor.getString(1), cursor.getDouble(2),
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
        actualizarSubastas();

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
     * @param imagen parámetro conservado por compatibilidad. Este método no lo usa.
     * @param subasta {@code true} para publicar como subasta, o {@code false} para venta directa.
     * @param inicio fecha de inicio de la subasta en milisegundos desde la época Unix.
     * @param fin fecha de cierre en milisegundos desde la época Unix. Para una subasta,
     *         debe ser posterior al inicio y al momento en que se guarda.
     * @param lat latitud. Se guarda solo si ambas coordenadas están presentes.
     * @param lon longitud. Se guarda solo si ambas coordenadas están presentes.
     * @param rutasImagenes lista ordenada de 1 a 10 rutas de imágenes, con la portada primero.
     * @return ID de la publicación creada o actualizada.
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
            double precio,
            String condicion,
            String ubicacion,
            String imagen,
            boolean subasta,
            long inicio,
            long fin,
            Double lat,
            Double lon,
            List<String> rutasImagenes
    ) {

        actualizarSubastas();
        if (precio <= 0
                || titulo == null
                || titulo.trim().isEmpty()
                || ubicacion == null
                || ubicacion.trim().isEmpty()
                || vendedorId <= 0) {

            throw new IllegalArgumentException(
                    "Datos de publicación inválidos"
            );
        }

        SQLiteDatabase db = helper.getWritableDatabase();

        db.beginTransaction();

        try {
            if (id > 0) comprobarSinSolicitud(db, id);
            if (id > 0 && !PermisosPublicacion.consultar(db, id, vendedorId,
                    System.currentTimeMillis()).editar) {
                throw new IllegalArgumentException("Esta publicación no admite edición");
            }
            ContentValues valores = new ContentValues();

            valores.put(
                    Publicaciones.VENDEDOR_ID,
                    vendedorId
            );

            valores.put(
                    Publicaciones.CATEGORIA_ID,
                    categoriaId
            );

            valores.put(
                    Publicaciones.TITLE,
                    titulo
            );

            valores.put(
                    Publicaciones.DESCRIPTION,
                    descripcion
            );

            valores.put(
                    Publicaciones.PRICE,
                    precio
            );

            valores.put(
                    Publicaciones.CONDITION,
                    condicion
            );

            valores.put(
                    Publicaciones.LOCATION_NAME,
                    ubicacion
            );

            valores.put(
                    Publicaciones.MODALIDAD,
                    subasta
                            ? Publicaciones.SUBASTA
                            : Publicaciones.VENTA
            );

            // Se conserva el formato usado por el código original.
            valores.put(
                    Publicaciones.UPDATE_AT,
                    System.currentTimeMillis() / 1000
            );

            if (lat != null && lon != null) {
                valores.put(Publicaciones.LATITUDE, lat);
                valores.put(Publicaciones.LONGITUDE, lon);
            }

            long publicacionId = id;

            if (id == 0) {

                valores.put(
                        Publicaciones.STATUS,
                        Publicaciones.ACTIVO
                );

                valores.put(
                        Publicaciones.CURRENCY,
                        Publicaciones.CLP
                );

                publicacionId = db.insertOrThrow(
                        Publicaciones.TABLE,
                        null,
                        valores
                );

            } else {

                String seleccion =
                        Publicaciones.ID + " = ? AND " +
                                Publicaciones.VENDEDOR_ID + " = ? AND " +
                                Publicaciones.STATUS + " IN (?, ?)";

                String[] argumentos = {
                        String.valueOf(id),
                        String.valueOf(vendedorId),
                        Publicaciones.ACTIVO,
                        Publicaciones.PAUSADO
                };

                int actualizados = db.update(
                        Publicaciones.TABLE,
                        valores,
                        seleccion,
                        argumentos
                );

                if (actualizados != 1) {
                    throw new IllegalArgumentException(
                            "Solo el propietario puede editar " +
                                    "una publicación vigente"
                    );
                }
            }

            // -------------------------------------------------
            // FOTOGRAFÍAS
            // -------------------------------------------------

            if (rutasImagenes == null
                    || rutasImagenes.size() < Imagenes.MIN_IMAGENES
                    || rutasImagenes.size() > Imagenes.MAX_IMAGENES) {

                throw new IllegalArgumentException(
                        "Agrega de 1 a 10 imágenes"
                );
            }

            db.delete(
                    Imagenes.TABLE,
                    Imagenes.PUBLICACION_ID + " = ?",
                    new String[]{
                            String.valueOf(publicacionId)
                    }
            );

            int orden = Imagenes.ORDEN_PORTADA;

            for (String ruta : rutasImagenes) {

                ContentValues imagenValores =
                        new ContentValues();

                imagenValores.put(
                        Imagenes.PUBLICACION_ID,
                        publicacionId
                );

                imagenValores.put(
                        Imagenes.IMAGE_URL,
                        ruta
                );

                imagenValores.put(
                        Imagenes.DISPLAY_ORDER,
                        orden++
                );

                db.insertOrThrow(
                        Imagenes.TABLE,
                        null,
                        imagenValores
                );
            }

            // -------------------------------------------------
            // SUBASTAS
            // -------------------------------------------------

            if (subasta) {

                long ahora = System.currentTimeMillis();

                if (fin <= inicio || fin <= ahora) {
                    throw new IllegalArgumentException(
                            "La subasta debe finalizar en el futuro"
                    );
                }

                if (id > 0) {

                    if (tienePujas(db, id)) {
                        throw new IllegalArgumentException(
                                "No es posible modificar " +
                                        "una subasta con pujas"
                        );
                    }

                    eliminarSubasta(db, id);
                }

                ContentValues subastaValores =
                        new ContentValues();

                subastaValores.put(
                        Subastas.PUBLICACION_ID,
                        publicacionId
                );

                subastaValores.put(
                        Subastas.INICIO,
                        inicio
                );

                subastaValores.put(
                        Subastas.FIN,
                        fin
                );

                subastaValores.put(
                        Subastas.MINIMO,
                        (long) Math.ceil(precio)
                );

                subastaValores.put(
                        Subastas.STATUS,
                        inicio > ahora
                                ? Subastas.PROGRAMADA
                                : Subastas.ACTIVA
                );

                db.insertOrThrow(
                        Subastas.TABLE,
                        null,
                        subastaValores
                );

            } else if (id > 0) {

                if (tienePujas(db, id)) {
                    throw new IllegalArgumentException(
                            "No es posible convertir " +
                                    "una subasta con pujas"
                    );
                }

                eliminarSubasta(db, id);
            }

            db.setTransactionSuccessful();

            return publicacionId;

        } finally {
            db.endTransaction();
        }
    }

    // =====================================================
    // MÉTODOS PRIVADOS DE SUBASTAS
    // =====================================================

    /**
     * Comprueba si la subasta de una publicación tiene ofertas registradas.
     *
     * @param db base de datos donde se hace la consulta.
     * @param publicacionId ID de la publicación asociada.
     * @return {@code true} si hay al menos una puja, o {@code false} si no.
     * @throws android.database.sqlite.SQLiteException si falla la consulta.
     */
    private boolean tienePujas(
            SQLiteDatabase db,
            long publicacionId
    ) {

        String sql =
                "SELECT COUNT(*) " +
                        "FROM " + Pujas.TABLE + " " +
                        "WHERE " + Pujas.SUBASTA_ID + " = (" +
                        "SELECT " + Subastas.ID + " " +
                        "FROM " + Subastas.TABLE + " " +
                        "WHERE " + Subastas.PUBLICACION_ID + " = ?" +
                        ")";

        try (Cursor cursor = db.rawQuery(
                sql,
                new String[]{String.valueOf(publicacionId)}
        )) {
            return cursor.moveToFirst()
                    && cursor.getInt(0) > 0;
        }
    }

    /**
     * Elimina la subasta asociada a la publicación, si existe.
     *
     * @param db base de datos donde se hace la eliminación.
     * @param publicacionId ID de la publicación asociada.
     * @throws android.database.sqlite.SQLiteException si falla la eliminación.
     */
    private void eliminarSubasta(
            SQLiteDatabase db,
            long publicacionId
    ) {
        db.delete(
                Subastas.TABLE,
                Subastas.PUBLICACION_ID + " = ?",
                new String[]{String.valueOf(publicacionId)}
        );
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
        actualizarSubastas();

        if (!Publicaciones.ACTIVO.equals(estado)
                && !Publicaciones.PAUSADO.equals(estado)
                && !Publicaciones.BORRADO.equals(estado)) {

            return false;
        }

        ContentValues valores = new ContentValues();

        long ahora = System.currentTimeMillis() / 1000;

        valores.put(Publicaciones.STATUS, estado);
        valores.put(Publicaciones.UPDATE_AT, ahora);

        if (Publicaciones.BORRADO.equals(estado)) {
            valores.put(Publicaciones.DELETE_AT, ahora);
        }

        String seleccion =
                Publicaciones.ID + " = ? AND " +
                        Publicaciones.VENDEDOR_ID + " = ? AND " +
                        Publicaciones.STATUS + " IN (?, ?)";

        String[] argumentos = {
                String.valueOf(id),
                String.valueOf(propietario),
                Publicaciones.ACTIVO,
                Publicaciones.PAUSADO
        };

        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            comprobarSinSolicitud(db, id);
            PermisosPublicacion permisos=PermisosPublicacion.consultar(db,id,propietario,System.currentTimeMillis());
            boolean permitido=Publicaciones.ACTIVO.equals(estado)?permisos.reactivar:
                    Publicaciones.PAUSADO.equals(estado)?permisos.pausar:permisos.borrar;
            if(!permitido) return false;
            int actualizados = db.update(
                    Publicaciones.TABLE,
                    valores,
                    seleccion,
                    argumentos
            );

            db.setTransactionSuccessful();
            return actualizados == 1;
        } finally { db.endTransaction(); }
    }

    private void comprobarSinSolicitud(SQLiteDatabase db, long publicacion) {
        try (Cursor cursor = db.rawQuery("SELECT id FROM solicitudes_compra " +
                "WHERE publicacion_id=? AND status='PENDIENTE'",
                new String[]{String.valueOf(publicacion)})) {
            if (cursor.moveToFirst()) throw new IllegalArgumentException(
                    "Resuelve la solicitud de compra antes de modificar la publicación");
        }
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
        actualizarSubastas();

        SQLiteDatabase db = helper.getWritableDatabase();

        db.beginTransaction();

        try {
            // Reconciliar con el mismo bloqueo de escritura que protege la puja.
            SubastaLifecycle.actualizar(db, System.currentTimeMillis());
            long subastaId;
            long inicio;
            long fin;
            long minimo;
            long ofertaActual;
            int vendedor;
            String estadoSubasta;

            String sql =
                    "SELECT " +
                            "s." + Subastas.ID + ", " +
                            "s." + Subastas.INICIO + ", " +
                            "s." + Subastas.FIN + ", " +
                            "s." + Subastas.MINIMO + ", " +
                            "p." + Publicaciones.VENDEDOR_ID + ", " +

                            "COALESCE((" +
                            "SELECT MAX(" + Pujas.MONTO + ") " +
                            "FROM " + Pujas.TABLE + " " +
                            "WHERE " + Pujas.SUBASTA_ID +
                            " = s." + Subastas.ID +
                            "), 0), s." + Subastas.STATUS + " " +

                            "FROM " + Subastas.TABLE + " s " +

                            "JOIN " + Publicaciones.TABLE + " p " +
                            "ON p." + Publicaciones.ID +
                            " = s." + Subastas.PUBLICACION_ID + " " +

                            "WHERE p." + Publicaciones.ID + " = ? " +
                            "AND p." + Publicaciones.STATUS + " = ?";

            String[] argumentos = {
                    String.valueOf(publicacionId),
                    Publicaciones.ACTIVO
            };

            try (Cursor cursor = db.rawQuery(sql, argumentos)) {

                if (!cursor.moveToFirst()) {
                    db.setTransactionSuccessful();
                    throw new IllegalArgumentException(
                            "Subasta no disponible"
                    );
                }

                subastaId = cursor.getLong(0);
                inicio = cursor.getLong(1);
                fin = cursor.getLong(2);
                minimo = cursor.getLong(3);
                vendedor = cursor.getInt(4);
                ofertaActual = cursor.getLong(5);
                estadoSubasta = cursor.getString(6);
            }

            long ahora = System.currentTimeMillis();

            if (!PermisosPublicacion.consultar(db,publicacionId,postorId,ahora).pujar) {
                db.setTransactionSuccessful();
                throw new IllegalArgumentException(
                        "La subasta no está en curso"
                );
            }

            if (postorId == vendedor) {
                throw new IllegalArgumentException(
                        "No puedes pujar por tu propia publicación"
                );
            }

            try (Cursor usuario = db.rawQuery(
                    "SELECT u.id FROM usuarios u JOIN cuentas c ON c.id=u.cuentas_id " +
                    "WHERE u.id=? AND c.status=?",
                    new String[]{String.valueOf(postorId), "ACTIVE"})) {
                if (!usuario.moveToFirst()) {
                    throw new IllegalArgumentException("Postor inválido o cuenta inactiva");
                }
            }

            if (monto <= ofertaActual || monto < minimo) {
                throw new IllegalArgumentException(
                        "La puja debe superar la mayor oferta " +
                                "y alcanzar el precio inicial"
                );
            }

            // Buscar al anterior postor con la oferta más alta.
            int postorAnterior = -1;

            String consultaAnterior =
                    "SELECT " + Pujas.POSTOR_ID + " " +
                            "FROM " + Pujas.TABLE + " " +
                            "WHERE " + Pujas.SUBASTA_ID + " = ? " +
                            "ORDER BY " + Pujas.MONTO + " DESC, " +
                            Pujas.ID + " DESC LIMIT 1";

            try (Cursor cursor = db.rawQuery(
                    consultaAnterior,
                    new String[]{String.valueOf(subastaId)}
            )) {
                if (cursor.moveToFirst()) {
                    postorAnterior = cursor.getInt(0);
                }
            }

            ContentValues valores = new ContentValues();

            valores.put(Pujas.SUBASTA_ID, subastaId);
            valores.put(Pujas.POSTOR_ID, postorId);
            valores.put(Pujas.MONTO, monto);
            valores.put(Pujas.FECHA, ahora);

            db.insertOrThrow(
                    Pujas.TABLE,
                    null,
                    valores
            );

            if (postorAnterior > 0
                    && postorAnterior != postorId) {

                ContentValues notificacion =
                        new ContentValues();

                notificacion.put(
                        Notificaciones.USUARIO_ID,
                        postorAnterior
                );

                notificacion.put(
                        Notificaciones.MENSAJE,
                        "Tu oferta fue superada en la publicación #"
                                + publicacionId
                );

                notificacion.put(
                        Notificaciones.FECHA,
                        ahora
                );

                db.insertOrThrow(
                        Notificaciones.TABLE,
                        null,
                        notificacion
                );
            }

            db.setTransactionSuccessful();

        } finally {
            db.endTransaction();
        }
    }

    // =====================================================
    // REGISTRAR COMPRA LOCAL
    // =====================================================

    /**
     * Envía una solicitud pendiente de compra directa al vendedor.
     * La compra solo se registra cuando el vendedor la acepta. No procesa pagos.
     *
     * @param pubId ID de la publicación que se quiere comprar.
     * @param comprador ID del usuario que realiza la compra.
     * @throws IllegalArgumentException si la publicación no está disponible para
     *         venta directa o si el comprador es el vendedor.
     * @throws android.database.sqlite.SQLiteException si falla una operación de SQLite.
     */
    public void comprar(long pubId, int comprador) {
        new SolicitudCompraRepository(contexto).solicitar(pubId, comprador);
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
        actualizarSubastas();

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

    /** Reconciliación local; no depende de que la aplicación permanezca abierta. */
    public void actualizarSubastas() {
        SubastaLifecycle.actualizar(helper.getWritableDatabase(), System.currentTimeMillis());
    }

    public PermisosPublicacion permisos(long publicacion, int usuario) {
        actualizarSubastas();
        return PermisosPublicacion.consultar(helper.getReadableDatabase(),publicacion,usuario,
                System.currentTimeMillis());
    }

    /** Estado persistido de la subasta, además de las fechas y montos del resumen. */
    public String estadoActualSubasta(long publicacionId) {
        actualizarSubastas();
        try (Cursor cursor = helper.getReadableDatabase().rawQuery(
                "SELECT status FROM subastas WHERE publicacion_id=?",
                new String[]{String.valueOf(publicacionId)})) {
            return cursor.moveToFirst() ? cursor.getString(0) : null;
        }
    }
}
