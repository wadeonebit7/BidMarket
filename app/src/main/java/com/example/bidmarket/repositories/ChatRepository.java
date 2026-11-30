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
    private final Context context;
    private final com.example.bidmarket.cloud.CloudRepository cloud;
    public ChatRepository(Context context){this.context=context.getApplicationContext();helper=new BidMarketDbHelper(context.getApplicationContext());
        cloud=new com.example.bidmarket.cloud.CloudRepository(context);}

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
        return new Detalle(-1,publicacion,titulo+" · "+nombre(db,otro),new com.example.bidmarket.cloud.CloudClient(context).online());
    }

    private String nombre(SQLiteDatabase db,int usuario){
        try(Cursor c=db.rawQuery("SELECT COALESCE(NULLIF(name,''),user_name) FROM usuarios WHERE id=?",
                new String[]{""+usuario})){
            return c.moveToFirst()?c.getString(0):"Usuario";
        }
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
                    ||("FINALIZADA".equals(c.getString(1))
                    &&!c.isNull(3)&&c.getInt(3)==c.getInt(4));
        }
    }
    public boolean participante(long chat,int usuario){
        SQLiteDatabase db=helper.getWritableDatabase();
        return autorizado(db,chat,usuario);
    }
    public Detalle detalle(long chat,int usuario){
        SQLiteDatabase db=helper.getWritableDatabase();
        if(!autorizado(db,chat,usuario))throw new IllegalArgumentException("Chat no autorizado");
        try(Cursor c=db.rawQuery("SELECT c.publicacion_id,p.title,c.comprador_id,c.vendedor_id,p.status " +
                "FROM chats c JOIN publicaciones p ON p.id=c.publicacion_id WHERE c.id=?",new String[]{""+chat})){
            if(!c.moveToFirst())throw new IllegalArgumentException("Chat inexistente");
            int otro=c.getInt(2)==usuario?c.getInt(3):c.getInt(2);
            return new Detalle(chat,c.getLong(0),c.getString(1)+" · "+nombre(db,otro),
                    !"Borrado".equals(c.getString(4))&&new com.example.bidmarket.cloud.CloudClient(context).online());
        }
    }
    public String titulo(long chat,int usuario){return detalle(chat,usuario).titulo;}

    /** Omite los borradores; ordena por el último mensaje y desempata por su ID. */
    public List<Entrada> historial(int usuario){
        SQLiteDatabase db=helper.getWritableDatabase();
        validarCuenta(db,usuario);
        List<Entrada> resultado=new ArrayList<>();
        try(Cursor c=db.rawQuery(
                "SELECT c.id,c.publicacion_id,p.title," +
                "CASE WHEN c.comprador_id=? THEN COALESCE(NULLIF(v.name,''),v.user_name) ELSE COALESCE(NULLIF(b.name,''),b.user_name) END," +
                "m.texto,m.enviado_ms,m.cloud_sequence,c.vendedor_id," +
                "CASE WHEN c.comprador_id=? THEN c.lectura_comprador ELSE c.lectura_vendedor END " +
                "FROM chats c JOIN publicaciones p ON p.id=c.publicacion_id " +
                "JOIN usuarios v ON v.id=c.vendedor_id JOIN usuarios b ON b.id=c.comprador_id " +
                "JOIN mensajes m ON m.id=(SELECT id FROM mensajes WHERE chat_id=c.id ORDER BY cloud_sequence DESC LIMIT 1) " +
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
        try(Cursor c=db.rawQuery("SELECT cloud_sequence,remitente_id,texto FROM mensajes WHERE chat_id=? ORDER BY cloud_sequence",
                new String[]{""+chat})){
            while(c.moveToNext())resultado.add(new Mensaje(c.getLong(0),c.getInt(1),c.getString(2)));
        }
        return resultado;
    }

    /** Solo avanza hasta los mensajes mostrados, sin marcar envíos posteriores como leídos. */
    public void marcarLeido(long chat,int usuario,long hasta){
        if(!new com.example.bidmarket.cloud.CloudClient(context).online())return;
        Detalle d=detalle(chat,usuario);cloud.read(d.publicacionId,chat,hasta);
    }
    private String validarTexto(String texto){
        String limpio=texto==null?"":texto.trim();
        if(limpio.isEmpty()||limpio.length()>2000)throw new IllegalArgumentException("Escribe un mensaje de 1 a 2000 caracteres");
        return limpio;
    }
    public long enviarPrimero(long publicacion,int usuario,String texto){
        return cloud.send(publicacion,-1,validarTexto(texto));
    }
    public void enviar(long chat,int usuario,String texto){
        Detalle d=detalle(chat,usuario);cloud.send(d.publicacionId,chat,validarTexto(texto));
    }

}
