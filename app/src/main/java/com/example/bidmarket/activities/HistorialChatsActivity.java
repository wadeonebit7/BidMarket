package com.example.bidmarket.activities;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.bidmarket.R;
import com.example.bidmarket.adapters.ConversacionesAdapter;
import com.example.bidmarket.repositories.ChatRepository;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import java.util.*;
import java.util.concurrent.*;

/** Conversaciones por rol; los chats del vendedor se agrupan por publicación. */
public class HistorialChatsActivity extends SesionActivity {
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Set<Long> expandidas=new HashSet<>();
    private ChatRepository repo;
    private ConversacionesAdapter adapter;
    private MaterialButton comprador,vendedor;
    private int usuario;
    private boolean comoVendedor,activa,cargando;
    private String firma="";
    private List<ChatRepository.Entrada> datos=new ArrayList<>();
    private final Runnable refrescar=new Runnable(){
        @Override public void run(){if(activa){cargar();}}
    };
    @Override public void onCreate(Bundle state){
        super.onCreate(state);setContentView(R.layout.activity_historial_chats);
        WindowCompat.setDecorFitsSystemWindows(getWindow(),false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);getWindow().setNavigationBarColor(Color.TRANSPARENT);
        WindowCompat.getInsetsController(getWindow(),getWindow().getDecorView()).setAppearanceLightStatusBars(true);
        WindowCompat.getInsetsController(getWindow(),getWindow().getDecorView()).setAppearanceLightNavigationBars(true);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.rootHistorial),(v,insets)->{
            Insets i=insets.getInsets(WindowInsetsCompat.Type.systemBars()|WindowInsetsCompat.Type.displayCutout());
            v.setPadding(i.left,i.top,i.right,i.bottom);return insets;
        });
        usuario=getSharedPreferences("MisPreferencias",MODE_PRIVATE).getInt("usuario_id",-1);
        if(usuario<=0){finish();return;}
        repo=new ChatRepository(this);
        if(state!=null){
            comoVendedor=state.getBoolean("como_vendedor");
            long[] abiertas=state.getLongArray("grupos_abiertos");
            if(abiertas!=null)for(long id:abiertas)expandidas.add(id);
        }
        ((MaterialToolbar)findViewById(R.id.toolbarConversaciones)).setNavigationOnClickListener(v->finish());
        comprador=findViewById(R.id.btnChatsComprador);vendedor=findViewById(R.id.btnChatsVendedor);
        comprador.setOnClickListener(v->seleccionar(false));vendedor.setOnClickListener(v->seleccionar(true));
        RecyclerView lista=findViewById(R.id.listaChats);
        lista.setLayoutManager(new LinearLayoutManager(this));
        adapter=new ConversacionesAdapter(expandidas,id->{
            Intent intent=new Intent(this,ChatActivity.class);intent.putExtra("chat_id",id);startActivity(intent);
        },publicacionId->{
            Intent intent=new Intent(this,DetallePublicacionActivity.class);
            intent.putExtra("publicacion_id",publicacionId);
            startActivity(intent);
        });
        lista.setAdapter(adapter);dibujar();
        com.example.bidmarket.cloud.CloudPaging.attach(this,lista,io,()->"chats",this::cargar);
    }
    private void seleccionar(boolean venta){comoVendedor=venta;dibujar();}
    private void dibujar(){
        comprador.setBackgroundTintList(ColorStateList.valueOf(comoVendedor?0xFFE9EDF2:0xFF202936));
        comprador.setTextColor(comoVendedor?0xFF202936:0xFFFFFFFF);
        vendedor.setBackgroundTintList(ColorStateList.valueOf(comoVendedor?0xFF202936:0xFFE9EDF2));
        vendedor.setTextColor(comoVendedor?0xFFFFFFFF:0xFF202936);
        int total=0,nuevosCompra=0,nuevosVenta=0;
        for(ChatRepository.Entrada e:datos){
            if(e.comoVendedor==comoVendedor)total++;
            if(e.noLeido){if(e.comoVendedor)nuevosVenta++;else nuevosCompra++;}
        }
        comprador.setText("Como comprador"+(nuevosCompra>0?" ("+nuevosCompra+")":""));
        vendedor.setText("Como vendedor"+(nuevosVenta>0?" ("+nuevosVenta+")":""));
        ((TextView)findViewById(R.id.tvResumenConversaciones)).setText(comoVendedor
                ?"Los interesados se agrupan por publicación":"Tus consultas a otros vendedores");
        TextView vacio=findViewById(R.id.txtChatsVacios);
        vacio.setText(comoVendedor?"Aún no recibes mensajes sobre tus publicaciones.":"Aún no has enviado mensajes a otros vendedores.");
        vacio.setVisibility(total==0?View.VISIBLE:View.GONE);
        adapter.mostrar(datos,comoVendedor);
    }
    private void cargar(){
        if(repo==null||cargando)return;cargando=true;
        io.execute(()->{
            try{
                List<ChatRepository.Entrada> entradas=repo.historial(usuario);
                StringBuilder resumen=new StringBuilder();
                for(ChatRepository.Entrada e:entradas)resumen.append(e.id).append(':').append(e.ultimoId)
                        .append(':').append(e.noLeido).append(':').append(e.titulo).append(':').append(e.interlocutor).append(';');
                runOnUiThread(()->{
                    cargando=false;if(!activa||isDestroyed()||isFinishing())return;
                    if(!firma.equals(resumen.toString())){datos=entradas;firma=resumen.toString();dibujar();}
                });
            }catch(Exception e){runOnUiThread(()->{
                cargando=false;if(activa){Toast.makeText(this,"No se pudieron cargar las conversaciones",Toast.LENGTH_LONG).show();}
            });}
        });
    }
    @Override protected void onCloudChanged(){cargar();}
    @Override protected void onResume(){super.onResume();activa=true;firma="";handler.post(refrescar);}
    @Override protected void onPause(){activa=false;handler.removeCallbacks(refrescar);super.onPause();}
    @Override protected void onSaveInstanceState(Bundle out){
        out.putBoolean("como_vendedor",comoVendedor);
        long[] ids=new long[expandidas.size()];int n=0;for(long id:expandidas)ids[n++]=id;
        out.putLongArray("grupos_abiertos",ids);super.onSaveInstanceState(out);
    }
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);io.shutdown();super.onDestroy();}
}
