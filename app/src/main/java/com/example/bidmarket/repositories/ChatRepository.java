package com.example.bidmarket.repositories;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import com.example.bidmarket.database.BidMarketDbHelper;
import java.util.ArrayList;
import java.util.List;

/** Conversaciones privadas por publicación e interesado, con lectura independiente. */
public final class ChatRepository {
    private final BidMarketDbHelper helper;
    public ChatRepository(Context context){helper=new BidMarketDbHelper(context.getApplicationContext());}

    public static final class Entrada {
        public final long id, publicacionId, fecha, ultimoId;
        public final String titulo, interlocutor, ultimo;
        public final boolean comoVendedor, noLeido;
        Entrada(Cursor c,int usuario){
            id=c.getLong(0);publicacionId=c.getLong(1);titulo=c.getString(2);
            interlocutor=c.getString(3);ultimo=c.getString(4);fecha=c.getLong(5);
            ultimoId=c.getLong(6);comoVendedor=c.getInt(7)==usuario;
            noLeido=ultimoId>c.getLong(8);
        }
    }
    public static final class Mensaje {
        public final long id;
        public final int autor;
        public final String texto;
        Mensaje(long id,int autor,String texto){this.id=id;this.autor=autor;this.texto=texto;}
    }
    public static final class Detalle {
        public final long chatId, publicacionId;
        public final String titulo;
        public final boolean puedeEnviar;
        Detalle(long chatId,long publicacionId,String titulo,boolean puedeEnviar){
            this.chatId=chatId;this.publicacionId=publicacionId;this.titulo=titulo;this.puedeEnviar=puedeEnviar;
        }
    }

    private void validarCuenta(SQLiteDatabase db,int usuario){
        try(Cursor c=db.rawQuery("SELECT u.id FROM usuarios u JOIN cuentas a ON a.id=u.cuentas_id " +
                "WHERE u.id=? AND a.status='ACTIVE'",new String[]{""+usuario})){
            if(!c.moveToFirst())throw new IllegalArgumentException("Sesión inválida");
        }
    }

    /** Abre un borrador sin crear registros. La conversación aparece al enviar el primer mensaje. */
    public Detalle preparar(long publicacion,int usuario){
        SQLiteDatabase db=helper.getWritableDatabase();
        SubastaLifecycle.actualizar(db,System.currentTimeMillis());
        validarCuenta(db,usuario);
        int vendedor,comprador;
        String titulo;
        try(Cursor c=db.rawQuery("SELECT vendedor_id,title FROM publicaciones WHERE id=?",
                new String[]{""+publicacion})){
            if(!c.moveToFirst())throw new IllegalArgumentException("Publicación inexistente");
            vendedor=c.getInt(0);titulo=c.getString(1);
        }
        PermisosPublicacion permisos=PermisosPublicacion.consultar(db,publicacion,usuario,System.currentTimeMillis());
        comprador=usuario==vendedor?permisos.comprador:usuario;
        try(Cursor c=db.rawQuery("SELECT id FROM chats WHERE publicacion_id=? AND comprador_id=? AND vendedor_id=?",
                new String[]{""+publicacion,""+comprador,""+vendedor})){
            if(c.moveToFirst())return detalle(c.getLong(0),usuario);
        }
        if(!permisos.chat||comprador<=0||comprador==vendedor)
            throw new IllegalArgumentException("Esta publicación no permite iniciar una conversación");
        int otro=usuario==vendedor?comprador:vendedor;
        return new Detalle(-1,publicacion,titulo+" · "+nombre(db,otro),true);
    }

    private String nombre(SQLiteDatabase db,int usuario){
        try(Cursor c=db.rawQuery("SELECT COALESCE(NULLIF(name,''),user_name) FROM usuarios WHERE id=?",
                new String[]{""+usuario})){
            return c.moveToFirst()?c.getString(0):"Usuario";
        }
    }

    /** Se usa dentro del envío inicial; la clave única evita duplicar chats. */
    public long iniciar(long publicacion,int usuario){
        SQLiteDatabase db=helper.getWritableDatabase();
        SubastaLifecycle.actualizar(db,System.currentTimeMillis());
        db.beginTransaction();
        try{
            validarCuenta(db,usuario);
            PermisosPublicacion p=PermisosPublicacion.consultar(db,publicacion,usuario,System.currentTimeMillis());
            if(!p.chat)throw new IllegalArgumentException("No puedes iniciar este chat");
            int vendedor;
            try(Cursor c=db.rawQuery("SELECT vendedor_id FROM publicaciones WHERE id=?",new String[]{""+publicacion})){
                if(!c.moveToFirst())throw new IllegalArgumentException("Publicación inexistente");
                vendedor=c.getInt(0);
            }
            int comprador=usuario==vendedor?p.comprador:usuario;
            if(comprador<=0||comprador==vendedor)throw new IllegalArgumentException("No puedes escribirte a ti mismo");
            ContentValues v=new ContentValues();v.put("publicacion_id",publicacion);
            v.put("comprador_id",comprador);v.put("vendedor_id",vendedor);v.put("creado_ms",System.currentTimeMillis());
            db.insertWithOnConflict("chats",null,v,SQLiteDatabase.CONFLICT_IGNORE);
            try(Cursor c=db.rawQuery("SELECT id FROM chats WHERE publicacion_id=? AND comprador_id=? AND vendedor_id=?",
                    new String[]{""+publicacion,""+comprador,""+vendedor})){
                if(!c.moveToFirst())throw new IllegalStateException("No se pudo iniciar el chat");
                long id=c.getLong(0);db.setTransactionSuccessful();return id;
            }
        }finally{db.endTransaction();}
    }

    private boolean autorizado(SQLiteDatabase db,long chat,int usuario){
        try(Cursor c=db.rawQuery(
                "SELECT p.modalidad,s.status,s.fin_ms,o.comprador_id,c.comprador_id " +
                "FROM chats c JOIN publicaciones p ON p.id=c.publicacion_id AND p.vendedor_id=c.vendedor_id " +
                "LEFT JOIN subastas s ON s.publicacion_id=p.id " +
                "LEFT JOIN compras o ON o.publicacion_id=p.id AND o.vendedor_id=c.vendedor_id AND o.status='CONFIRMADA' " +
                "JOIN usuarios u ON u.id=? JOIN cuentas a ON a.id=u.cuentas_id AND a.status='ACTIVE' " +
                "WHERE c.id=? AND (c.comprador_id=? OR c.vendedor_id=?)",
                new String[]{""+usuario,""+chat,""+usuario,""+usuario})){
            if(!c.moveToFirst())return false;
            return !"SUBASTA".equals(c.getString(0))
                    ||("FINALIZADA".equals(c.getString(1))&&System.currentTimeMillis()>=c.getLong(2)
                    &&!c.isNull(3)&&c.getInt(3)==c.getInt(4));
        }
    }
    public boolean participante(long chat,int usuario){
        SQLiteDatabase db=helper.getWritableDatabase();
        SubastaLifecycle.actualizar(db,System.currentTimeMillis());
        return autorizado(db,chat,usuario);
    }
    public Detalle detalle(long chat,int usuario){
        SQLiteDatabase db=helper.getWritableDatabase();
        SubastaLifecycle.actualizar(db,System.currentTimeMillis());
        if(!autorizado(db,chat,usuario))throw new IllegalArgumentException("Chat no autorizado");
        try(Cursor c=db.rawQuery("SELECT c.publicacion_id,p.title,c.comprador_id,c.vendedor_id,p.status " +
                "FROM chats c JOIN publicaciones p ON p.id=c.publicacion_id WHERE c.id=?",new String[]{""+chat})){
            if(!c.moveToFirst())throw new IllegalArgumentException("Chat inexistente");
            int otro=c.getInt(2)==usuario?c.getInt(3):c.getInt(2);
            return new Detalle(chat,c.getLong(0),c.getString(1)+" · "+nombre(db,otro),
                    !"Borrado".equals(c.getString(4)));
        }
    }
    public String titulo(long chat,int usuario){return detalle(chat,usuario).titulo;}

    /** Omite los borradores; ordena por el último mensaje y desempata por su ID. */
    public List<Entrada> historial(int usuario){
        SQLiteDatabase db=helper.getWritableDatabase();
        SubastaLifecycle.actualizar(db,System.currentTimeMillis());
        validarCuenta(db,usuario);
        List<Entrada> resultado=new ArrayList<>();
        try(Cursor c=db.rawQuery(
                "SELECT c.id,c.publicacion_id,p.title," +
                "CASE WHEN c.comprador_id=? THEN COALESCE(NULLIF(v.name,''),v.user_name) ELSE COALESCE(NULLIF(b.name,''),b.user_name) END," +
                "m.texto,m.enviado_ms,m.id,c.vendedor_id," +
                "CASE WHEN c.comprador_id=? THEN c.lectura_comprador ELSE c.lectura_vendedor END " +
                "FROM chats c JOIN publicaciones p ON p.id=c.publicacion_id " +
                "JOIN usuarios v ON v.id=c.vendedor_id JOIN usuarios b ON b.id=c.comprador_id " +
                "JOIN mensajes m ON m.id=(SELECT MAX(id) FROM mensajes WHERE chat_id=c.id) " +
                "WHERE c.comprador_id=? OR c.vendedor_id=? ORDER BY m.enviado_ms DESC,m.id DESC,c.id DESC",
                new String[]{""+usuario,""+usuario,""+usuario,""+usuario})){
            while(c.moveToNext())if(autorizado(db,c.getLong(0),usuario))resultado.add(new Entrada(c,usuario));
        }
        return resultado;
    }
    public List<Mensaje> mensajes(long chat,int usuario){
        SQLiteDatabase db=helper.getReadableDatabase();
        if(!autorizado(db,chat,usuario))throw new IllegalArgumentException("Chat no autorizado");
        List<Mensaje> resultado=new ArrayList<>();
        try(Cursor c=db.rawQuery("SELECT id,remitente_id,texto FROM mensajes WHERE chat_id=? ORDER BY id",
                new String[]{""+chat})){
            while(c.moveToNext())resultado.add(new Mensaje(c.getLong(0),c.getInt(1),c.getString(2)));
        }
        return resultado;
    }

    /** Solo avanza hasta los mensajes mostrados, sin marcar envíos posteriores como leídos. */
    public void marcarLeido(long chat,int usuario,long hasta){
        SQLiteDatabase db=helper.getWritableDatabase();db.beginTransaction();
        try{
            if(!autorizado(db,chat,usuario))throw new IllegalArgumentException("Chat no autorizado");
            String columna;
            try(Cursor c=db.rawQuery("SELECT comprador_id FROM chats WHERE id=?",new String[]{""+chat})){
                if(!c.moveToFirst())throw new IllegalArgumentException("Chat inexistente");
                columna=c.getInt(0)==usuario?"lectura_comprador":"lectura_vendedor";
            }
            db.execSQL("UPDATE chats SET "+columna+"=MAX("+columna+",COALESCE((SELECT MAX(id) FROM mensajes " +
                    "WHERE chat_id=? AND id<=?),0)) WHERE id=?",new Object[]{chat,hasta,chat});
            ContentValues v=new ContentValues();v.put("leido",1);
            db.update("mensajes",v,"chat_id=? AND id<=? AND remitente_id<>?",
                    new String[]{""+chat,""+hasta,""+usuario});
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    private String validarTexto(String texto){
        String limpio=texto==null?"":texto.trim();
        if(limpio.isEmpty()||limpio.length()>2000)throw new IllegalArgumentException("Escribe un mensaje de 1 a 2000 caracteres");
        return limpio;
    }
    public long enviarPrimero(long publicacion,int usuario,String texto){
        String limpio=validarTexto(texto);
        SQLiteDatabase db=helper.getWritableDatabase();db.beginTransaction();
        try{
            long chat=iniciar(publicacion,usuario);
            insertar(db,chat,usuario,limpio);
            db.setTransactionSuccessful();return chat;
        }finally{db.endTransaction();}
    }
    public void enviar(long chat,int usuario,String texto){
        String limpio=validarTexto(texto);
        SQLiteDatabase db=helper.getWritableDatabase();db.beginTransaction();
        try{insertar(db,chat,usuario,limpio);db.setTransactionSuccessful();}
        finally{db.endTransaction();}
    }
    private void insertar(SQLiteDatabase db,long chat,int usuario,String texto){
        if(!autorizado(db,chat,usuario))throw new IllegalArgumentException("Chat no autorizado");
        try(Cursor c=db.rawQuery("SELECT p.status FROM chats c JOIN publicaciones p ON p.id=c.publicacion_id WHERE c.id=?",
                new String[]{""+chat})){
            if(!c.moveToFirst()||"Borrado".equals(c.getString(0)))throw new IllegalArgumentException("Publicación retirada: conversación de solo lectura");
        }
        ContentValues v=new ContentValues();v.put("chat_id",chat);v.put("remitente_id",usuario);
        v.put("texto",texto);v.put("enviado_ms",System.currentTimeMillis());
        db.insertOrThrow("mensajes",null,v);
        // El nuevo ID supera ambos marcadores: queda no leído para ambos participantes.
    }
}
