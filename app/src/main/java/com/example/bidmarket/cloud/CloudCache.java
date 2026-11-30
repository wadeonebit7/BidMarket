package com.example.bidmarket.cloud;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import com.example.bidmarket.database.BidMarketDbHelper;
import java.util.*;

/** Projects confirmed cloud records into the relational read model; local IDs never leave the device. */
public final class CloudCache {
    private final BidMarketDbHelper helper;
    public CloudCache(Context context){helper=new BidMarketDbHelper(context.getApplicationContext());}
    public static String s(Map<String,Object> m,String key){Object v=m.get(key);return v==null?"":String.valueOf(v);}
    public static long n(Map<String,Object> m,String key){Object v=m.get(key);return v instanceof Number?((Number)v).longValue():0;}
    @SuppressWarnings("unchecked") public static Map<String,Object> map(Object value){return value instanceof Map?(Map<String,Object>)value:new HashMap<>();}
    public long local(String kind,String remote){
        try(Cursor c=helper.getReadableDatabase().rawQuery("SELECT local_id FROM cloud_ids WHERE kind=? AND remote_id=?",new String[]{kind,remote})){
            return c.moveToFirst()?c.getLong(0):0;
        }
    }
    public String remote(String kind,long id){
        try(Cursor c=helper.getReadableDatabase().rawQuery("SELECT remote_id FROM cloud_ids WHERE kind=? AND local_id=?",new String[]{kind,""+id})){
            if(!c.moveToFirst())throw new IllegalStateException("Registro sin vínculo con Firebase");return c.getString(0);
        }
    }
    public String buyer(long chat){
        try(Cursor c=helper.getReadableDatabase().rawQuery("SELECT comprador_id FROM chats WHERE id=?",new String[]{""+chat})){
            if(!c.moveToFirst())throw new IllegalStateException("Chat inexistente");return remote("user",c.getLong(0));
        }
    }
    public long publicationForChat(long chat){
        try(Cursor c=helper.getReadableDatabase().rawQuery("SELECT publicacion_id FROM chats WHERE id=?",new String[]{""+chat})){
            return c.moveToFirst()?c.getLong(0):0;
        }
    }
    private void bind(SQLiteDatabase db,String kind,String remote,long local){
        ContentValues v=new ContentValues();v.put("kind",kind);v.put("remote_id",remote);v.put("local_id",local);
        db.insertWithOnConflict("cloud_ids",null,v,SQLiteDatabase.CONFLICT_IGNORE);
    }
    public synchronized int user(String uid,Map<String,Object> p,String email,boolean password,boolean google){
        SQLiteDatabase db=helper.getWritableDatabase();
        db.beginTransaction();
        try{
            long id=local("user",uid),account=0;
            if(id>0)try(Cursor c=db.rawQuery("SELECT cuentas_id FROM usuarios WHERE id=?",new String[]{""+id})){if(c.moveToFirst())account=c.getLong(0);}
            ContentValues a=new ContentValues();a.put("name",s(p,"name"));
            // Only the current user's real email is cached; public users have opaque placeholders.
            a.put("email",email==null?uid+"@cache.invalid":email);a.put("user_name",uid);
            a.put("password_hash","FIREBASE_MANAGED");a.put("local_password_enabled",password?1:0);
            a.put("status",Boolean.FALSE.equals(p.get("active"))?"SUSPENDED":"ACTIVE");
            if(account==0)account=db.insertOrThrow("cuentas",null,a);else db.update("cuentas",a,"id=?",new String[]{""+account});
            ContentValues u=new ContentValues();u.put("cuentas_id",account);u.put("name",s(p,"name"));u.put("user_name",s(p,"username").isEmpty()?uid:s(p,"username"));
            u.put("description",s(p,"description"));u.put("profile_picture_url",s(map(p.get("photo")),"url"));
            if(id==0){id=db.insertOrThrow("usuarios",null,u);bind(db,"user",uid,id);}else db.update("usuarios",u,"id=?",new String[]{""+id});
            if(google){ContentValues identity=new ContentValues();identity.put("usuario_id",id);identity.put("provider","GOOGLE");identity.put("provider_uid",uid);
                db.insertWithOnConflict("auth_identities",null,identity,SQLiteDatabase.CONFLICT_IGNORE);}
            db.setTransactionSuccessful();return (int)id;
        }finally{db.endTransaction();}
    }
    private int person(String uid,Map<String,Object> people){
        long found=local("user",uid);
        // Do not replace private account metadata with a public placeholder.
        if(found>0){
            Map<String,Object> p=map(people.get(uid));
            if(!p.isEmpty()){ContentValues values=new ContentValues();values.put("name",s(p,"name"));values.put("user_name",s(p,"username"));values.put("description",s(p,"description"));values.put("profile_picture_url",s(map(p.get("photo")),"url"));helper.getWritableDatabase().update("usuarios",values,"id=?",new String[]{""+found});}
            return (int)found;
        }
        return user(uid,map(people.get(uid)),null,false,false);
    }
    public synchronized long publication(Map<String,Object> p){
        SQLiteDatabase db=helper.getWritableDatabase();db.beginTransaction();
        try{
            String remote=s(p,"id");long id=local("pub",remote);
            if(id>0)try(Cursor c=db.rawQuery("SELECT cloud_version FROM publicaciones WHERE id=?",new String[]{""+id})){
                if(c.moveToFirst()&&c.getLong(0)>n(p,"version")){db.setTransactionSuccessful();return id;}
            }
            Map<String,Object> people=map(p.get("people"));int seller=person(s(p,"seller"),people);
            ContentValues v=new ContentValues();v.put("vendedor_id",seller);v.put("categoria_id",n(p,"category"));v.put("title",s(p,"title"));
            v.put("description",s(p,"description"));v.put("price_clp",n(p,"price"));v.put("currency","CLP");v.put("condition",s(p,"condition"));
            v.put("status",s(p,"status"));v.put("location_name",s(p,"location"));v.put("modalidad",s(p,"mode"));v.put("cloud_version",n(p,"version"));
            v.put("create_at_ms",n(p,"createdAt"));v.put("update_at_ms",n(p,"updatedAt"));
            if(p.get("lat") instanceof Number){v.put("latitude",((Number)p.get("lat")).doubleValue());v.put("longitude",((Number)p.get("lon")).doubleValue());}
            else{v.putNull("latitude");v.putNull("longitude");}
            if(id==0){id=db.insertOrThrow("publicaciones",null,v);bind(db,"pub",remote,id);}else db.update("publicaciones",v,"id=?",new String[]{""+id});
            db.delete("imagenes","publicacion_id=?",new String[]{""+id});
            Object photos=p.get("photos");int order=com.example.bidmarket.database.BidMarketContract.Imagenes.ORDEN_PORTADA;
            if(photos instanceof List)for(Object photo:(List<?>)photos){ContentValues image=new ContentValues();image.put("publicacion_id",id);
                image.put("image_url",s(map(photo),"url"));image.put("display_order",order++);db.insertOrThrow("imagenes",null,image);}
            if("SUBASTA".equals(s(p,"mode"))){
                long auction=0;try(Cursor c=db.rawQuery("SELECT id FROM subastas WHERE publicacion_id=?",new String[]{""+id})){if(c.moveToFirst())auction=c.getLong(0);}
                ContentValues a=new ContentValues();a.put("publicacion_id",id);a.put("inicio_ms",n(p,"start"));a.put("fin_ms",n(p,"end"));a.put("precio_inicial_clp",n(p,"price"));a.put("status",s(p,"auctionStatus"));
                if(auction==0)auction=db.insertOrThrow("subastas",null,a);else db.update("subastas",a,"id=?",new String[]{""+auction});
                db.delete("pujas","subasta_id=?",new String[]{""+auction});
                if(!s(p,"leader").isEmpty()){
                    ContentValues b=new ContentValues();b.put("subasta_id",auction);b.put("postor_id",person(s(p,"leader"),people));b.put("monto_clp",n(p,"amount"));b.put("fecha_ms",n(p,"updatedAt"));db.insertOrThrow("pujas",null,b);
                }
                if(!s(p,"winner").isEmpty()){
                    db.delete("compras","publicacion_id=?",new String[]{""+id});
                    ContentValues sale=new ContentValues();sale.put("publicacion_id",id);sale.put("comprador_id",person(s(p,"winner"),people));sale.put("vendedor_id",seller);
                    sale.put("precio_acordado_clp",n(p,"amount"));sale.put("fecha_ms",n(p,"closedAt"));sale.put("status","CONFIRMADA");db.insertOrThrow("compras",null,sale);
                }
            }else db.delete("subastas","publicacion_id=?",new String[]{""+id});
            db.setTransactionSuccessful();return id;
        }finally{db.endTransaction();}
    }
    public long version(long id){try(Cursor c=helper.getReadableDatabase().rawQuery("SELECT cloud_version FROM publicaciones WHERE id=?",new String[]{""+id})){return c.moveToFirst()?c.getLong(0):0;}}
    public List<String> known(){List<String> ids=new ArrayList<>();try(Cursor c=helper.getReadableDatabase().rawQuery("SELECT remote_id FROM cloud_ids WHERE kind='pub' ORDER BY local_id DESC LIMIT 100",null)){while(c.moveToNext())ids.add(c.getString(0));}return ids;}
    public synchronized long chat(String remote,Map<String,Object> c,Map<String,Object> people){
        SQLiteDatabase db=helper.getWritableDatabase();long id=local("chat",remote),pub=local("pub",s(c,"publication"));
        if(pub==0)return 0;
        int buyer=person(s(c,"buyer"),people),seller=person(s(c,"seller"),people);
        ContentValues v=new ContentValues();v.put("publicacion_id",pub);v.put("comprador_id",buyer);v.put("vendedor_id",seller);v.put("creado_ms",n(c,"createdAt"));
        v.put("lectura_comprador",n(c,"buyerRead"));v.put("lectura_vendedor",n(c,"sellerRead"));
        if(id==0){id=db.insertOrThrow("chats",null,v);bind(db,"chat",remote,id);}else db.update("chats",v,"id=?",new String[]{""+id});return id;
    }
    public long lastSequence(long chat){try(Cursor c=helper.getReadableDatabase().rawQuery("SELECT COALESCE(MAX(cloud_sequence),0) FROM mensajes WHERE chat_id=?",new String[]{""+chat})){return c.moveToFirst()?c.getLong(0):0;}}
    public synchronized void messages(long chat,Map<String,Object> messages){
        SQLiteDatabase db=helper.getWritableDatabase();
        for(Map.Entry<String,Object> entry:messages.entrySet()){
            Map<String,Object> m=map(entry.getValue());long seq=n(m,"sequence");
            ContentValues v=new ContentValues();v.put("chat_id",chat);v.put("cloud_sequence",seq);v.put("remitente_id",local("user",s(m,"author")));
            v.put("texto",s(m,"text"));v.put("enviado_ms",n(m,"sentAt"));
            db.insertWithOnConflict("mensajes",null,v,SQLiteDatabase.CONFLICT_IGNORE);
        }
    }
    public void saved(int user,Map<String,Object> saved){SQLiteDatabase db=helper.getWritableDatabase();db.beginTransaction();try{
        db.delete("favoritos","usuario_id=?",new String[]{""+user});for(String remote:saved.keySet()){long pub=local("pub",remote);if(pub==0)continue;
            ContentValues v=new ContentValues();v.put("usuario_id",user);v.put("publicacion_id",pub);v.put("save_at_ms",((Number)saved.get(remote)).longValue());db.insertOrThrow("favoritos",null,v);}
        db.setTransactionSuccessful();}finally{db.endTransaction();}}
}
