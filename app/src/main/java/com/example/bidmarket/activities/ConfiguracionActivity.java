package com.example.bidmarket.activities;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import com.example.bidmarket.R;
import com.example.bidmarket.repositories.PerfilRepository;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Configuración privada con secciones desplegables extensibles. */
public final class ConfiguracionActivity extends SesionActivity {
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private PerfilRepository repo;
    private int usuario;
    private TextView correo,proveedor,ayudaClave;
    private EditText actual,nueva,repetida;
    private MaterialButton cambiarClave;
    private LinearLayout cuenta,claves;
    private MaterialButton encabezadoCuenta,encabezadoClaves;
    private boolean google=true,ocupado;

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        setContentView(R.layout.activity_configuracion);
        WindowCompat.setDecorFitsSystemWindows(getWindow(),false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        WindowCompat.getInsetsController(getWindow(),getWindow().getDecorView()).setAppearanceLightStatusBars(true);
        WindowCompat.getInsetsController(getWindow(),getWindow().getDecorView()).setAppearanceLightNavigationBars(true);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.configuracionRoot),(v,insets)->{
            Insets bars=insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    |WindowInsetsCompat.Type.displayCutout()|WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left,bars.top,bars.right,bars.bottom);
            return insets;
        });
        ((MaterialToolbar)findViewById(R.id.toolbarConfiguracion)).setNavigationOnClickListener(v->finish());
        usuario=getSharedPreferences("MisPreferencias",MODE_PRIVATE).getInt("usuario_id",-1);
        if(usuario<=0){finish();return;}
        repo=new PerfilRepository(this);
        LinearLayout secciones=findViewById(R.id.seccionesConfiguracion);
        cuenta=columna();
        correo=texto(cuenta,"Cargando correo…");
        proveedor=texto(cuenta,"");
        MaterialButton vincular=boton(cuenta,"Vincular cuenta Google",false);
        vincular.setOnClickListener(v->{
            com.google.firebase.auth.FirebaseUser user=com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser();
            if(user==null)return;
            EditText password=new EditText(this);password.setSingleLine(true);password.setHint("Contraseña actual de BidMarket");
            password.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);password.setSaveEnabled(false);
            androidx.appcompat.app.AlertDialog dialog=new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("Confirmar identidad").setView(password).setNegativeButton("Cancelar",null)
                    .setPositiveButton("Continuar",null).create();
            dialog.setOnShowListener(w->dialog.getButton(-1).setOnClickListener(button->{
                String secret=password.getText().toString();button.setEnabled(false);
                io.execute(()->{try{
                    new com.example.bidmarket.cloud.CloudClient(this).requireOnline();
                    com.example.bidmarket.cloud.CloudClient.await(user.reauthenticate(com.google.firebase.auth.EmailAuthProvider.getCredential(user.getEmail(),secret)));
                    enPantalla(()->{password.setText("");dialog.dismiss();
                        new com.example.bidmarket.auth.GoogleAuthManager(this).vincular(new com.example.bidmarket.auth.GoogleAuthManager.Callback(){
                            public void onSuccess(com.google.firebase.auth.FirebaseUser u){io.execute(()->{try{new com.example.bidmarket.cloud.CloudRepository(ConfiguracionActivity.this).profile();enPantalla(()->{vincular.setEnabled(false);aviso("Google vinculado");});}catch(Exception e){enPantalla(()->aviso(e.getMessage()));}});}
                            public void onError(String message){aviso(message);}
                        });
                    });
                }catch(Exception e){enPantalla(()->{password.setText("");button.setEnabled(true);aviso(e.getMessage());});}});
            }));dialog.show();if(dialog.getWindow()!=null)dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        });
        if(com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser()!=null){
            boolean linked=com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser().getProviderData().stream().anyMatch(p->"google.com".equals(p.getProviderId()));
            vincular.setVisibility(linked?View.GONE:View.VISIBLE);
        }
        claves=columna();
        ayudaClave=texto(claves,"");
        actual=campo(claves,"Contraseña actual");
        nueva=campo(claves,"Nueva contraseña");
        repetida=campo(claves,"Repite la nueva contraseña");
        cambiarClave=boton(claves,"Cambiar contraseña",true);
        cambiarClave.setEnabled(false);
        cambiarClave.setOnClickListener(v->confirmarClave());
        encabezadoCuenta=agregarSeccion(secciones,"Cuenta y acceso",cuenta,false);
        encabezadoClaves=agregarSeccion(secciones,"Cambiar contraseña",claves,true);
        mostrarSeccion(encabezadoCuenta,cuenta,"Cuenta y acceso",
                state!=null&&state.getBoolean("cuenta_abierta"));
        mostrarSeccion(encabezadoClaves,claves,"Cambiar contraseña",
                state!=null&&state.getBoolean("claves_abierta"));
        actualizarSeguridad();
    }

    @Override protected void onResume(){
        super.onResume();
        if(repo==null)return;
        io.execute(()->{
            try{
                PerfilRepository.Perfil perfil=repo.obtener(usuario);
                enPantalla(()->{
                    google=!perfil.permiteClave;
                    ayudaClave.setText(google?"La contraseña de Google se administra desde tu cuenta Google."
                            :perfil.google?"Este cambio afecta solo a tu contraseña de BidMarket; tu acceso con Google seguirá disponible."
                            :"Confirma tu contraseña actual y escribe dos veces la nueva contraseña.");
                    correo.setText("Correo electrónico\n"+perfil.correo);
                    proveedor.setText("Inicio de sesión\n"+("GOOGLE".equals(getSharedPreferences(
                            "MisPreferencias",MODE_PRIVATE).getString("auth_provider",""))?"Google":"BidMarket"));
                    actual.setEnabled(!google);nueva.setEnabled(!google);repetida.setEnabled(!google);
                    cambiarClave.setEnabled(!google&&!ocupado);
                    cambiarClave.setText(google?"La contraseña se administra en Google":"Cambiar contraseña");
                });
            }catch(Exception e){enPantalla(()->aviso("No se pudo cargar la configuración"));}
        });
    }

    /** Cada sección administra su expansión de forma independiente. */
    private MaterialButton agregarSeccion(LinearLayout padre,String titulo,LinearLayout contenido,boolean sensible){
        MaterialButton encabezado=boton(padre,titulo+"  +",false);
        contenido.setVisibility(View.GONE);
        padre.addView(contenido);
        encabezado.setOnClickListener(v->{
            boolean abrir=contenido.getVisibility()!=View.VISIBLE;
            mostrarSeccion(encabezado,contenido,titulo,abrir);
            if(sensible){if(!abrir)limpiarClaves();actualizarSeguridad();}
        });
        return encabezado;
    }
    private void mostrarSeccion(MaterialButton encabezado,LinearLayout contenido,String titulo,boolean abrir){
        contenido.setVisibility(abrir?View.VISIBLE:View.GONE);
        encabezado.setText(titulo+(abrir?"  −":"  +"));
    }
    private void actualizarSeguridad(){
        if(claves.getVisibility()==View.VISIBLE)getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }
    private void confirmarClave(){
        if(ocupado||google)return;
        String a=actual.getText().toString(),n=nueva.getText().toString(),r=repetida.getText().toString();
        if(a.isEmpty()||n.length()<8||!n.equals(r)){
            aviso("Ingresa la contraseña actual y repite la nueva; debe tener al menos 8 caracteres");return;
        }
        new AlertDialog.Builder(this).setTitle("Confirmar cambio de contraseña")
                .setMessage("¿Quieres guardar la nueva contraseña de tu cuenta BidMarket?")
                .setNegativeButton("Cancelar",null).setPositiveButton("Cambiar",(dialog,which)->{
                    ocupado=true;cambiarClave.setEnabled(false);
                    io.execute(()->{
                        try{
                            repo.cambiarContrasena(usuario,a,n,r);
                            enPantalla(()->{ocupado=false;limpiarClaves();cambiarClave.setEnabled(true);aviso("Contraseña actualizada");});
                        }catch(Exception e){
                            enPantalla(()->{ocupado=false;cambiarClave.setEnabled(true);aviso(e.getMessage());});
                        }
                    });
                }).show();
    }
    private void limpiarClaves(){actual.setText("");nueva.setText("");repetida.setText("");}
    private void enPantalla(Runnable accion){
        runOnUiThread(()->{if(!isDestroyed()&&!isFinishing())accion.run();});
    }
    private void aviso(String mensaje){Toast.makeText(this,mensaje,Toast.LENGTH_LONG).show();}
    private LinearLayout columna(){
        LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setPadding(0,8,0,8);return l;
    }
    private TextView texto(LinearLayout padre,String valor){
        TextView v=new TextView(this);v.setText(valor);v.setTextColor(0xFF526071);v.setTextSize(14);
        v.setPadding(0,12,0,12);padre.addView(v);return v;
    }
    private EditText campo(LinearLayout padre,String etiqueta){
        texto(padre,etiqueta);
        EditText campo=new EditText(this);campo.setSingleLine(true);
        campo.setTextColor(0xFF202936);campo.setHintTextColor(0xFF718096);campo.setHint(etiqueta);
        campo.setBackgroundTintList(ColorStateList.valueOf(0xFF9AA5B1));
        campo.setFilters(new InputFilter[]{new InputFilter.LengthFilter(128)});
        campo.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        campo.setSaveEnabled(false);
        padre.addView(campo,new LinearLayout.LayoutParams(-1,-2));return campo;
    }
    private MaterialButton boton(LinearLayout padre,String titulo,boolean principal){
        MaterialButton b=new MaterialButton(this);b.setText(titulo);b.setAllCaps(false);
        b.setCornerRadius(Math.round(12*getResources().getDisplayMetrics().density));
        b.setTextColor(principal?0xFFFFFFFF:0xFF202936);
        b.setBackgroundTintList(ColorStateList.valueOf(principal?0xFF202936:0xFFEDF0F4));
        padre.addView(b,new LinearLayout.LayoutParams(-1,-2));return b;
    }
    @Override protected void onSaveInstanceState(Bundle out){
        if(cuenta!=null){
            out.putBoolean("cuenta_abierta",cuenta.getVisibility()==View.VISIBLE);
            out.putBoolean("claves_abierta",claves.getVisibility()==View.VISIBLE);
        }
        super.onSaveInstanceState(out);
    }
    @Override protected void onDestroy(){io.shutdown();super.onDestroy();}
}
