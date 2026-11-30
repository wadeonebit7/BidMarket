package com.example.bidmarket.cloud;

import android.content.Context;
import android.net.*;
import android.os.*;
import com.google.firebase.database.*;
import java.util.*;
import java.util.concurrent.*;

/** Screen-scoped listeners invalidate the SQLite read model; detached on pause. */
public final class CloudObserver implements AutoCloseable {
    private Context context;
    private Runnable changed;
    private java.util.function.Consumer<String> status;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final List<Query> queries=new ArrayList<>();
    private final List<ValueEventListener> listeners=new ArrayList<>();
    private volatile boolean closed;
    private volatile boolean refreshing;
    private volatile boolean dirty;
    private long focusPublication,focusChat;
    private final ConnectivityManager network;
    private final Runnable refresh=()->io.execute(()->{
        if(closed)return;
        refreshing=true;
        try{
            CloudClient client=new CloudClient(context);
            if(!client.online()){main.post(()->{if(!closed){status.accept("Sin conexión · mostrando publicaciones guardadas");changed.run();}});return;}
            if(focusPublication==0&&focusChat>0)focusPublication=new CloudCache(context).publicationForChat(focusChat);
            new CloudRepository(context).refresh(true,focusPublication);
            main.post(()->{if(!closed){status.accept("");changed.run();}});
        }catch(Exception e){main.post(()->{if(!closed)status.accept("No se pudo actualizar · "+e.getMessage());});}
        finally{refreshing=false;if(dirty){dirty=false;schedule();}}
    });
    private final ConnectivityManager.NetworkCallback callback=new ConnectivityManager.NetworkCallback(){
        @Override public void onAvailable(Network n){schedule();}
        @Override public void onLost(Network n){schedule();}
        @Override public void onCapabilitiesChanged(Network n,NetworkCapabilities c){schedule();}
    };
    public CloudObserver(Context context,Runnable changed,java.util.function.Consumer<String> status){
        if(context instanceof android.app.Activity){
            android.content.Intent intent=((android.app.Activity)context).getIntent();
            focusPublication=intent.getLongExtra("publicacion_id",0);
            focusChat=intent.getLongExtra("chat_id",0);
        }
        this.context=context.getApplicationContext();this.changed=changed;this.status=status;
        network=this.context.getSystemService(ConnectivityManager.class);
        network.registerDefaultNetworkCallback(callback);
        watch(CloudClient.database().getReference("bmCatalog").orderByChild("status").equalTo("Activo").limitToLast(30));
        watch(CloudClient.database().getReference("bmSignals/"+CloudClient.uid()));
        io.execute(()->{
            if(focusPublication==0&&focusChat>0)focusPublication=new CloudCache(context).publicationForChat(focusChat);
            if(focusPublication>0){
                String id=new CloudCache(context).remote("pub",focusPublication);
                main.post(()->{if(!closed)watch(CloudClient.database().getReference("bmMarkets/"+id+"/publicacion"));});
            }
            for(String id:new CloudCache(context).known()){
                if(closed)break;
                main.post(()->{if(!closed)watch(CloudClient.database().getReference("bmMarkets/"+id+"/publicacion"));});
            }
        });
        schedule();
    }
    private void watch(Query query){
        ValueEventListener listener=new ValueEventListener(){
            @Override public void onDataChange(DataSnapshot snapshot){schedule();}
            @Override public void onCancelled(DatabaseError e){main.post(()->{if(!closed)status.accept("No se pudo sincronizar: "+e.getMessage());});}
        };
        queries.add(query);listeners.add(listener);query.addValueEventListener(listener);
    }
    private void schedule(){if(refreshing){dirty=true;return;}if(!closed){main.removeCallbacks(refresh);main.postDelayed(refresh,350);}}
    @Override public void close(){closed=true;main.removeCallbacksAndMessages(null);network.unregisterNetworkCallback(callback);
        for(int i=0;i<queries.size();i++)queries.get(i).removeEventListener(listeners.get(i));io.shutdown();}
}
