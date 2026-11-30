package com.example.bidmarket.cloud;

import android.content.Context;
import com.google.firebase.auth.*;
import java.util.*;

/** Coordinates online commands and SQLite snapshots. All methods run on worker executors. */
public final class CloudRepository {
    private final Context context;
    private final CloudClient client;
    private final CloudCache cache;
    private static final Object SYNC_LOCK=new Object();
    private static volatile long lastSync;
    private static String pagingUser="";
    private static final Map<String,Map<String,Object>> cursors=new HashMap<>();
    private static final Set<String> exhausted=new HashSet<>();
    public CloudRepository(Context context){this.context=context.getApplicationContext();client=new CloudClient(context);cache=new CloudCache(context);}
    public int profile(){
        Map<String,Object> result=client.call("profileGet",CloudClient.data());
        Map<String,Object> p=CloudCache.map(result.get("profile"));if(p.isEmpty())return -1;
        return cache.user(CloudClient.uid(),p,CloudCache.s(result,"email"),Boolean.TRUE.equals(result.get("password")),Boolean.TRUE.equals(result.get("google")));
    }
    public int saveProfile(String name,String username,String description,String photo){
        Map<String,Object> input=CloudClient.data("name",name,"username",username,"description",description);
        if(photo!=null&&!photo.isEmpty())input.put("photo",CloudImages.upload(context,photo));
        client.call("profileSave",input);cleanup();return profile();
    }
    public boolean username(String username){return Boolean.TRUE.equals(client.call("username",CloudClient.data("username",username)).get("available"));}
    public void refresh(boolean force){
        refresh(force,0);
    }
    public void refresh(boolean force,long publication){
        if(!client.online())return;
        synchronized(SYNC_LOCK){
            if(!force&&System.currentTimeMillis()-lastSync<2000)return;
            Set<String> ids=new LinkedHashSet<>();
            if(publication>0)ids.add(cache.remote("pub",publication));
            ids.addAll(cache.known());
            sync(CloudClient.data("ids",new ArrayList<>(ids)));lastSync=System.currentTimeMillis();
        }
    }
    public boolean hasMore(String kind){synchronized(SYNC_LOCK){return cursors.containsKey(kind)&&!exhausted.contains(kind);}}
    public void page(String kind){client.requireOnline();synchronized(SYNC_LOCK){
        Map<String,Object> input=CloudClient.data("ids",cache.known(),"pageKind",kind);
        if(cursors.containsKey(kind))input.putAll(cursors.get(kind));sync(input);
    }}
    private void cursor(String kind,Map<String,Object> values,boolean hasMore,String requested){
        if(!cursors.containsKey(kind)||kind.equals(requested)){cursors.put(kind,values);if(hasMore)exhausted.remove(kind);else exhausted.add(kind);}
    }
    private void sync(Map<String,Object> input){
        String uid=CloudClient.uid();
        if(!uid.equals(pagingUser)){cursors.clear();exhausted.clear();pagingUser=uid;}
        Map<String,Object> r=client.call("sync",input);
        if(!uid.equals(CloudClient.uid()))throw new IllegalStateException("La sesión cambió");
        cache.user(uid,CloudCache.map(r.get("profile")),CloudCache.s(r,"email"),Boolean.TRUE.equals(r.get("password")),Boolean.TRUE.equals(r.get("google")));
        for(Object p:(List<?>)r.get("publications"))cache.publication(CloudCache.map(p));
        for(Object value:(List<?>)r.get("chats")){
            Map<String,Object> c=CloudCache.map(value);String remote=CloudCache.s(c,"id");
            long local=cache.chat(remote,c,CloudCache.map(c.get("people")));
            if(local>0&&cache.lastSequence(local)<CloudCache.n(c,"sequence"))messages(local,0);
        }
        cache.saved((int)cache.local("user",CloudClient.uid()),CloudCache.map(r.get("saved")));
        String requested=CloudCache.s(input,"pageKind");
        cursor("catalog",CloudClient.data("before",CloudCache.s(r,"next")),Boolean.TRUE.equals(r.get("more")),requested);
        cursor("own",CloudClient.data("ownBefore",CloudCache.s(r,"nextOwn")),Boolean.TRUE.equals(r.get("moreOwn")),requested);
        cursor("saved",CloudClient.data("savedBefore",CloudCache.s(r,"nextSaved")),Boolean.TRUE.equals(r.get("moreSaved")),requested);
        cursor("chats",CloudClient.data("chatBefore",CloudCache.n(r,"nextChatDate"),"chatKey",CloudCache.s(r,"nextChat")),Boolean.TRUE.equals(r.get("moreChat")),requested);
    }
    public long save(long id,long category,String title,String description,long price,String condition,String location,
                     boolean auction,long start,long end,Double lat,Double lon,List<String> paths,long expectedVersion){
        client.requireOnline();if(paths==null||paths.isEmpty()||paths.size()>10)throw new IllegalArgumentException("Agrega de 1 a 10 fotos");
        String remote=id>0?cache.remote("pub",id):CloudClient.database().getReference("bmMarkets").push().getKey();
        // Reuse the publication key until this explicit create attempt is confirmed.
        android.content.SharedPreferences prefs=context.getSharedPreferences("cloud_operations",0);
        if(id==0){String pending=prefs.getString("new_publication_"+CloudClient.uid(),null);if(pending!=null)remote=pending;else prefs.edit().putString("new_publication_"+CloudClient.uid(),remote).commit();}
        String startKey="start_"+CloudClient.uid()+"_"+remote;
        if(id==0){long stableStart=prefs.getLong(startKey,start);prefs.edit().putLong(startKey,stableStart).commit();start=stableStart;}
        List<Map<String,Object>> photos=new ArrayList<>();for(String path:paths)photos.add(CloudImages.upload(context,path));
        Map<String,Object> input=CloudClient.data("id",remote,"version",id>0?expectedVersion:0,"category",category,
                "title",title,"description",description==null?"":description,"price",price,"condition",condition,"location",location,
                "mode",auction?"SUBASTA":"VENTA","start",auction?start:0,"end",auction?end:0,"photos",photos);
        if(lat!=null&&lon!=null){input.put("lat",lat);input.put("lon",lon);}
        long local=cache.publication(CloudCache.map(client.mutate("save",input).get("publication")));
        if(id==0)prefs.edit().remove("new_publication_"+CloudClient.uid()).remove(startKey).apply();cleanup();return local;
    }
    public void state(long id,String status){cache.publication(CloudCache.map(client.mutate("state",CloudClient.data("id",cache.remote("pub",id),"version",cache.version(id),"status",status)).get("publication")));}
    public void bid(long id,long amount){cache.publication(CloudCache.map(client.mutate("bid",CloudClient.data("id",cache.remote("pub",id),"amount",amount)).get("publication")));}
    public boolean saved(int user,long id,boolean value){client.call("saved",CloudClient.data("id",cache.remote("pub",id),"saved",value));refresh(true);return value;}
    public void messages(long chat,long before){
        if(!client.online())return;
        Map<String,Object> input=CloudClient.data("chat",cache.remote("chat",chat));if(before>0)input.put("before",before);
        Map<String,Object> result=client.call("messages",input);cache.messages(chat,CloudCache.map(result.get("messages")));
        cache.chat(cache.remote("chat",chat),CloudCache.map(result.get("meta")),CloudClient.data());
    }
    public long send(long pub,long chat,String message){
        Map<String,Object> input=CloudClient.data("publication",cache.remote("pub",pub),"text",message);
        if(chat>0)input.put("buyer",cache.buyer(chat));
        String remote=CloudCache.s(client.mutate("send",input),"chat");refresh(true);
        return cache.local("chat",remote);
    }
    public void read(long pub,long chat,long until){
        client.mutate("read",CloudClient.data("publication",cache.remote("pub",pub),"buyer",cache.buyer(chat),"until",until));
    }
    private void cleanup(){try{client.call("cleanup",CloudClient.data());}catch(Exception e){android.util.Log.w("BidMarketCloud","Limpieza pendiente",e);}}
    public void password(String current,String next,String repeat){
        client.requireOnline();if(next==null||next.length()<8||next.length()>128||!next.equals(repeat)||next.equals(current))throw new IllegalArgumentException("Confirma una contraseña nueva de 8 a 128 caracteres");
        FirebaseUser u=FirebaseAuth.getInstance().getCurrentUser();if(u==null||u.getEmail()==null)throw new IllegalArgumentException("Inicia sesión");
        CloudClient.await(u.reauthenticate(EmailAuthProvider.getCredential(u.getEmail(),current)));
        CloudClient.await(u.updatePassword(next));
    }
}
