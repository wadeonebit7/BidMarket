package com.example.bidmarket.activities;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import com.example.bidmarket.repositories.ChatRepository;
import com.example.bidmarket.R;
import com.google.android.material.appbar.MaterialToolbar;
import java.util.List;
import java.util.concurrent.*;

/** Chat privado; el borrador se guarda únicamente cuando se envía el primer mensaje. */
public class ChatActivity extends SesionActivity {
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private ChatRepository repo;
    private int usuario;
    private long chatId,publicacionId,ultimoMostrado=-1,ultimoMarcado=-1;
    private boolean activa,cargando,enviando,leerAlAbrir;
    private Button anteriores;
    private boolean preservarScroll;
    private long primero;
    private final Runnable refrescar=new Runnable(){
        @Override public void run(){if(activa){cargar();}}
    };
    @Override public void onCreate(Bundle state){
        super.onCreate(state);setContentView(R.layout.activity_chat);
        WindowCompat.setDecorFitsSystemWindows(getWindow(),false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);getWindow().setNavigationBarColor(Color.TRANSPARENT);
        WindowCompat.getInsetsController(getWindow(),getWindow().getDecorView()).setAppearanceLightStatusBars(true);
        WindowCompat.getInsetsController(getWindow(),getWindow().getDecorView()).setAppearanceLightNavigationBars(true);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.rootChat),(v,w)->{
            Insets i=w.getInsets(WindowInsetsCompat.Type.systemBars()|WindowInsetsCompat.Type.ime());
            v.setPadding(i.left,i.top,i.right,i.bottom);return w;
        });
        ((MaterialToolbar)findViewById(R.id.toolbarChat)).setNavigationOnClickListener(v->finish());
        usuario=getSharedPreferences("MisPreferencias",MODE_PRIVATE).getInt("usuario_id",-1);
        chatId=state==null?getIntent().getLongExtra("chat_id",-1):state.getLong("chat_id",-1);
        publicacionId=getIntent().getLongExtra("publicacion_id",-1);
        if(usuario<=0||(chatId<=0&&publicacionId<=0)){finish();return;}
        repo=new ChatRepository(this);
        anteriores=new Button(this);anteriores.setText("Cargar mensajes anteriores");anteriores.setTextSize(12);anteriores.setTextColor(0xFF526071);anteriores.setVisibility(View.GONE);
        ((LinearLayout)findViewById(R.id.rootChat)).addView(anteriores,2,new LinearLayout.LayoutParams(-1,-2));
        anteriores.setOnClickListener(v->{anteriores.setEnabled(false);io.execute(()->{
            try{new com.example.bidmarket.cloud.CloudClient(this).requireOnline();new com.example.bidmarket.cloud.CloudRepository(this).messages(chatId,primero);
                runOnUiThread(()->{anteriores.setEnabled(true);preservarScroll=true;ultimoMostrado=-1;cargar();});}
            catch(Exception e){runOnUiThread(()->{anteriores.setEnabled(true);Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();});}
        });});
        findViewById(R.id.btnEnviarMensaje).setOnClickListener(v->enviar());
    }
    private void enviar(){
        if(enviando||repo==null)return;
        EditText entrada=findViewById(R.id.etMensaje);
        String texto=entrada.getText().toString();
        if(texto.trim().isEmpty()){entrada.setError("Escribe un mensaje");return;}
        enviando=true;findViewById(R.id.btnEnviarMensaje).setEnabled(false);
        long id=chatId;
        io.execute(()->{
            try{
                long guardado=id;
                if(id>0)repo.enviar(id,usuario,texto);
                else guardado=repo.enviarPrimero(publicacionId,usuario,texto);
                long resultado=guardado;
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing())return;
                    chatId=resultado;enviando=false;
                    if(entrada.getText().toString().equals(texto))entrada.setText("");
                    leerAlAbrir=false;cargar();
                });
            }catch(Exception e){runOnUiThread(()->{
                enviando=false;
                if(!isDestroyed()&&!isFinishing()){
                    findViewById(R.id.btnEnviarMensaje).setEnabled(true);
                    Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();
                }
            });}
        });
    }
    private void cargar(){
        if(repo==null||cargando||enviando||!activa)return;
        cargando=true;long solicitado=chatId;
        io.execute(()->{
            try{
                ChatRepository.Detalle detalle=solicitado>0?repo.detalle(solicitado,usuario):repo.preparar(publicacionId,usuario);
                List<ChatRepository.Mensaje> mensajes=detalle.chatId>0?repo.mensajes(detalle.chatId,usuario):java.util.Collections.emptyList();
                runOnUiThread(()->{
                    cargando=false;
                    if(!activa||isDestroyed()||isFinishing()||enviando)return;
                    // Una carga anterior al primer envío no debe reemplazar su ID.
                    if(chatId>0&&detalle.chatId!=chatId){cargar();return;}
                    chatId=detalle.chatId;
                    ((TextView)findViewById(R.id.tituloChat)).setText(detalle.titulo);
                    findViewById(R.id.btnEnviarMensaje).setEnabled(detalle.puedeEnviar);
                    findViewById(R.id.etMensaje).setEnabled(detalle.puedeEnviar);
                    TextView estado=findViewById(R.id.estadoChat);
                    estado.setVisibility(detalle.puedeEnviar?View.GONE:View.VISIBLE);
                    estado.setText(new com.example.bidmarket.cloud.CloudClient(this).online()?"Publicación retirada · conversación de solo lectura":"Sin conexión · conversación de solo lectura");
                    findViewById(R.id.chatVacio).setVisibility(mensajes.isEmpty()?View.VISIBLE:View.GONE);
                    primero=mensajes.isEmpty()?0:mensajes.get(0).id;anteriores.setVisibility(primero>1?View.VISIBLE:View.GONE);
                    long ultimo=mensajes.isEmpty()?0:mensajes.get(mensajes.size()-1).id;
                    if(ultimo!=ultimoMostrado){dibujar(mensajes);ultimoMostrado=ultimo;}
                    boolean recibido=!mensajes.isEmpty()&&mensajes.get(mensajes.size()-1).autor!=usuario;
                    if(chatId>0&&ultimo>ultimoMarcado&&ultimo>0&&(leerAlAbrir||recibido)&&hasWindowFocus()){
                        ultimoMarcado=ultimo;
                        long id=chatId;leerAlAbrir=false;
                        io.execute(()->{try{repo.marcarLeido(id,usuario,ultimo);}catch(Exception ignored){}});
                    }
                });
            }catch(Exception e){runOnUiThread(()->{
                cargando=false;
                if(activa&&!isDestroyed()){
                    Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();finish();
                }
            });}
        });
    }
    private void dibujar(List<ChatRepository.Mensaje> mensajes){
        LinearLayout cont=findViewById(R.id.listaMensajes);int altoAnterior=cont.getHeight();cont.removeAllViews();
        int dp=Math.round(getResources().getDisplayMetrics().density);
        for(ChatRepository.Mensaje m:mensajes){
            boolean propio=m.autor==usuario;
            TextView t=new TextView(this);t.setText(m.texto);t.setTextSize(15);
            t.setTextColor(propio?0xFFFFFFFF:0xFF202936);t.setPadding(16*dp,12*dp,16*dp,12*dp);
            t.setMaxWidth((int)(getResources().getDisplayMetrics().widthPixels*.82f));
            GradientDrawable fondo=new GradientDrawable();fondo.setColor(propio?0xFF202936:0xFFFFFFFF);
            fondo.setCornerRadius(14*dp);t.setBackground(fondo);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);
            p.gravity=propio?Gravity.END:Gravity.START;p.setMargins(0,5*dp,0,5*dp);cont.addView(t,p);
        }
        ScrollView scroll=findViewById(R.id.scrollMensajes);if(preservarScroll){preservarScroll=false;scroll.post(()->scroll.scrollTo(0,Math.max(0,cont.getHeight()-altoAnterior)));}
        else scroll.post(()->scroll.fullScroll(ScrollView.FOCUS_DOWN));
    }
    @Override protected void onCloudChanged(){cargar();}
    @Override protected void onResume(){super.onResume();activa=true;leerAlAbrir=true;handler.post(refrescar);}
    @Override public void onWindowFocusChanged(boolean focus){
        super.onWindowFocusChanged(focus);if(focus&&activa)cargar();
    }
    @Override protected void onPause(){activa=false;handler.removeCallbacks(refrescar);super.onPause();}
    @Override protected void onSaveInstanceState(Bundle out){out.putLong("chat_id",chatId);super.onSaveInstanceState(out);}
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);io.shutdown();super.onDestroy();}
}
