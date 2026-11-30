package com.example.bidmarket.activities;

import android.content.Intent;
import android.view.View;
import androidx.appcompat.app.AppCompatActivity;
import com.example.bidmarket.auth.SesionManager;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Oculta las pantallas privadas hasta comprobar su sesión al volver al primer plano. */
public abstract class SesionActivity extends AppCompatActivity {
    private final ExecutorService sesionIo=Executors.newSingleThreadExecutor();
    private int revision;
    private com.example.bidmarket.cloud.CloudObserver cloudObserver;
    private android.widget.TextView connectionBanner;
    protected void onCloudChanged() {}
    private void showConnection(String message){
        if(connectionBanner==null){
            android.widget.FrameLayout content=findViewById(android.R.id.content);
            android.view.View original=content.getChildAt(0);content.removeView(original);
            android.widget.LinearLayout wrapper=new android.widget.LinearLayout(this);wrapper.setOrientation(android.widget.LinearLayout.VERTICAL);
            connectionBanner=new android.widget.TextView(this);connectionBanner.setTextSize(12);connectionBanner.setTextColor(0xFF202936);
            connectionBanner.setBackgroundColor(0xFFE9EDF0);connectionBanner.setPadding(16,24,16,8);
            wrapper.addView(connectionBanner,new android.widget.LinearLayout.LayoutParams(-1,-2));
            wrapper.addView(original,new android.widget.LinearLayout.LayoutParams(-1,0,1));content.addView(wrapper);
        }
        connectionBanner.setText(message);connectionBanner.setVisibility(message.isEmpty()?View.GONE:View.VISIBLE);
    }
    private int usuarioPantalla;
    @Override protected void onCreate(android.os.Bundle state){
        super.onCreate(state);
        usuarioPantalla=state==null?getSharedPreferences("MisPreferencias",MODE_PRIVATE)
                .getInt("usuario_id",-1):state.getInt("sesion_usuario",-1);
    }
    @Override protected void onResume(){
        super.onResume();
        int actual=++revision;
        getWindow().getDecorView().setVisibility(View.INVISIBLE);
        sesionIo.execute(()->{
            int usuario=SesionManager.validar(getApplicationContext());
            runOnUiThread(()->{
                if(isFinishing()||isDestroyed()||actual!=revision) return;
                if(usuario>0&&usuario==usuarioPantalla) {
                    getWindow().getDecorView().setVisibility(View.VISIBLE);
                    if(cloudObserver==null)cloudObserver=new com.example.bidmarket.cloud.CloudObserver(this,()->onCloudChanged(),this::showConnection);
                }
                else{
                    Intent intent=new Intent(this,LoginActivity.class);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    finish();
                }
            });
        });
    }
    @Override protected void onPause(){ revision++; if(cloudObserver!=null){cloudObserver.close();cloudObserver=null;} super.onPause(); }
    @Override protected void onSaveInstanceState(android.os.Bundle out){
        out.putInt("sesion_usuario",usuarioPantalla);
        super.onSaveInstanceState(out);
    }
    @Override protected void onDestroy(){ sesionIo.shutdown(); super.onDestroy(); }
}
