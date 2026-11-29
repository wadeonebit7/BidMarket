package com.example.bidmarket.activities;

import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import com.example.bidmarket.R;
import com.example.bidmarket.repositories.PerfilRepository;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.imageview.ShapeableImageView;
import com.google.android.material.shape.RelativeCornerSize;
import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.ExecutorService;

/** Presenta el perfil y su editor en la propia pantalla Mi espacio. */
final class PerfilController {
    private final MiEspacioActivity activity;
    private final ExecutorService io;
    private final int usuario;
    private final PerfilRepository repo;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final LinearLayout editor;
    private final ShapeableImageView foto;
    private final EditText nombre,alias,descripcion;
    private final TextView disponibilidad;
    private final MaterialButton guardar,cambiarFoto,cancelar;
    private final ActivityResultLauncher<String> selectorFoto;
    private PerfilRepository.Perfil perfil;
    private File borradorFoto;
    private boolean editando,disponible,ocupado,fotoOcupada;
    private int revision;
    private final Bundle restaurado;

    PerfilController(MiEspacioActivity activity,ExecutorService io,int usuario,Bundle state){
        this.activity=activity;this.io=io;this.usuario=usuario;repo=new PerfilRepository(activity);
        restaurado=state;
        editor=activity.findViewById(R.id.editorPerfil);
        foto=activity.findViewById(R.id.fotoPerfil);
        foto.setShapeAppearanceModel(foto.getShapeAppearanceModel().toBuilder()
                .setAllCornerSizes(new RelativeCornerSize(.5f)).build());
        nombre=campo(editor,"Nombre",80,false);
        alias=campo(editor,"Nombre de usuario (sin @)",31,false);
        disponibilidad=texto(editor,"",13);
        descripcion=campo(editor,"Descripción",500,false);
        descripcion.setSingleLine(false);descripcion.setMinLines(2);
        descripcion.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        cambiarFoto=boton(editor,"Cambiar foto de perfil",false);
        guardar=boton(editor,"Guardar cambios",true);
        cancelar=boton(editor,"Cancelar edición",false);
        selectorFoto=activity.registerForActivityResult(new ActivityResultContracts.GetContent(),
                uri->{if(uri!=null) copiarFoto(uri);});
        cambiarFoto.setOnClickListener(v->{if(!ocupado&&!fotoOcupada)selectorFoto.launch("image/*");});
        guardar.setOnClickListener(v->guardarPerfil());
        cancelar.setOnClickListener(v->cerrarEditor());
        activity.findViewById(R.id.btnEditarPerfil).setEnabled(false);
        activity.findViewById(R.id.btnEditarPerfil).setOnClickListener(v->abrirEditor());
        alias.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){revisarUsuario();}
            public void afterTextChanged(Editable e){}
        });

        MaterialToolbar toolbar=activity.findViewById(R.id.toolbarMiEspacio);
        toolbar.setOverflowIcon(androidx.appcompat.content.res.AppCompatResources
                .getDrawable(activity,R.drawable.ic_more_minimal));
        toolbar.getMenu().add(0,1001,0,"Configuración").setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_NEVER);
        toolbar.setOnMenuItemClickListener(item->{
            if(item.getItemId()!=1001)return false;
            activity.startActivity(new android.content.Intent(activity,ConfiguracionActivity.class));
            return true;
        });
        if(state!=null){
            String ruta=state.getString("perfil_borrador");
            if(ruta!=null&&new File(ruta).isFile()) borradorFoto=new File(ruta);
        }
    }

    void cargar(){
        io.execute(()->{
            try{
                PerfilRepository.Perfil datos=repo.obtener(usuario);
                enPantalla(()->{
                    perfil=datos;
                    ((TextView)activity.findViewById(R.id.tvPerfilNombre)).setText(datos.nombre);
                    ((TextView)activity.findViewById(R.id.tvPerfilUsuario)).setText("@"+datos.usuario);
                    ((TextView)activity.findViewById(R.id.tvPerfilDescripcion)).setText(
                            datos.descripcion.isEmpty()?"Añade una descripción a tu perfil":datos.descripcion);
                    activity.findViewById(R.id.btnEditarPerfil).setEnabled(true);
                    if(!editando) mostrarFoto(datos.foto);
                    if(restaurado!=null&&restaurado.getBoolean("perfil_editando")&&!editando){
                        restaurado.putBoolean("perfil_editando",false);
                        abrirEditor();
                        nombre.setText(restaurado.getString("perfil_nombre",datos.nombre));
                        alias.setText(restaurado.getString("perfil_usuario",datos.usuario));
                        descripcion.setText(restaurado.getString("perfil_descripcion",datos.descripcion));
                        if(borradorFoto!=null) mostrarFoto(borradorFoto.getAbsolutePath());
                    }
                });
            }catch(Exception e){enPantalla(()->aviso("No se pudo cargar el perfil"));}
        });
    }

    private void abrirEditor(){
        if(perfil==null||ocupado)return;
        editando=true;editor.setVisibility(View.VISIBLE);
        nombre.setText(perfil.nombre);alias.setText(perfil.usuario);descripcion.setText(perfil.descripcion);
        revisarUsuario();
    }
    private void cerrarEditor(){
        if(ocupado||fotoOcupada)return;
        editando=false;revision++;editor.setVisibility(View.GONE);
        if(borradorFoto!=null){borradorFoto.delete();borradorFoto=null;}
        if(perfil!=null)mostrarFoto(perfil.foto);
    }
    private void revisarUsuario(){
        int solicitud=++revision;
        disponible=false;actualizarBotones();
        String valor=PerfilRepository.normalizarUsuario(alias.getText().toString());
        if(perfil==null||(!valor.equals(perfil.usuario)&&!valor.matches("[A-Za-z0-9_]{3,30}"))){
            disponibilidad.setText("Usa 3 a 30 letras, números o guiones bajos");return;
        }
        disponibilidad.setText("Comprobando disponibilidad…");
        handler.postDelayed(()->{
            if(solicitud!=revision||!editando||activity.isDestroyed())return;
            io.execute(()->{
                try{
                    boolean libre=repo.disponible(usuario,valor);
                    enPantalla(()->{
                        if(solicitud!=revision)return;
                        disponible=libre;
                        disponibilidad.setText(libre?"Nombre de usuario disponible":"Ese nombre de usuario ya está en uso");
                        disponibilidad.setTextColor(libre?0xFF526071:0xFF9C3445);
                        actualizarBotones();
                    });
                }catch(Exception e){enPantalla(()->{
                    if(solicitud==revision)disponibilidad.setText("No se pudo comprobar. Inténtalo de nuevo.");
                });}
            });
        },350);
    }
    private void actualizarBotones(){
        guardar.setEnabled(disponible&&!ocupado&&!fotoOcupada);
        nombre.setEnabled(!ocupado);alias.setEnabled(!ocupado);descripcion.setEnabled(!ocupado);
        cancelar.setEnabled(!ocupado&&!fotoOcupada);
        cambiarFoto.setEnabled(!ocupado&&!fotoOcupada);
    }
    private void copiarFoto(Uri uri){
        fotoOcupada=true;actualizarBotones();
        io.execute(()->{
            File temporal=null;
            try{
                Bitmap bitmap=ImageDecoder.decodeBitmap(ImageDecoder.createSource(activity.getContentResolver(),uri),
                        (decoder,info,source)->{
                            int mayor=Math.max(info.getSize().getWidth(),info.getSize().getHeight());
                            if(mayor>512)decoder.setTargetSampleSize((mayor+511)/512);
                            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        });
                temporal=File.createTempFile("avatar_",".jpg",activity.getCacheDir());
                try(FileOutputStream out=new FileOutputStream(temporal)){
                    if(!bitmap.compress(Bitmap.CompressFormat.JPEG,88,out))throw new IllegalStateException();
                }finally{bitmap.recycle();}
                File resultado=temporal;
                activity.runOnUiThread(()->{
                    if(activity.isDestroyed()||activity.isFinishing()){resultado.delete();return;}
                    if(borradorFoto!=null)borradorFoto.delete();
                    borradorFoto=resultado;fotoOcupada=false;
                    mostrarFoto(resultado.getAbsolutePath());actualizarBotones();
                });
            }catch(Exception e){
                if(temporal!=null)temporal.delete();
                enPantalla(()->{fotoOcupada=false;actualizarBotones();aviso("No se pudo cargar la foto");});
            }
        });
    }
    private void guardarPerfil(){
        if(!disponible||ocupado||fotoOcupada)return;
        String n=nombre.getText().toString(),u=alias.getText().toString(),d=descripcion.getText().toString();
        File borrador=borradorFoto;
        String anterior=perfil.foto;
        ocupado=true;actualizarBotones();
        io.execute(()->{
            File definitiva=null;
            try{
                String ruta=anterior;
                if(borrador!=null){
                    definitiva=File.createTempFile("perfil_",".jpg",activity.getFilesDir());
                    java.nio.file.Files.copy(borrador.toPath(),definitiva.toPath(),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    ruta=definitiva.getAbsolutePath();
                }
                repo.guardar(usuario,n,u,d,ruta);
                if(borrador!=null)borrador.delete();
                if(definitiva!=null&&anterior!=null){
                    File vieja=new File(anterior);
                    if(activity.getFilesDir().equals(vieja.getParentFile())&&vieja.getName().startsWith("perfil_"))vieja.delete();
                }
                enPantalla(()->{
                    ocupado=false;editando=false;borradorFoto=null;revision++;
                    actualizarBotones();
                    editor.setVisibility(View.GONE);aviso("Perfil actualizado");cargar();
                });
            }catch(Exception e){
                if(definitiva!=null)definitiva.delete();
                enPantalla(()->{ocupado=false;actualizarBotones();aviso(e.getMessage());});
            }
        });
    }
    private void mostrarFoto(String ruta){
        foto.setImageDrawable(null);
        if(ruta!=null&&new File(ruta).isFile())foto.setImageURI(Uri.fromFile(new File(ruta)));
        else foto.setImageResource(R.drawable.ic_my_space_minimal);
    }
    void guardarEstado(Bundle out){
        out.putBoolean("perfil_editando",editando);
        out.putString("perfil_nombre",nombre.getText().toString());
        out.putString("perfil_usuario",alias.getText().toString());
        out.putString("perfil_descripcion",descripcion.getText().toString());
        if(borradorFoto!=null)out.putString("perfil_borrador",borradorFoto.getAbsolutePath());
    }
    void destruir(){
        revision++;handler.removeCallbacksAndMessages(null);
        if(!activity.isChangingConfigurations()&&!ocupado&&borradorFoto!=null)borradorFoto.delete();
    }
    private void enPantalla(Runnable accion){
        activity.runOnUiThread(()->{if(!activity.isDestroyed()&&!activity.isFinishing())accion.run();});
    }
    private void aviso(String texto){Toast.makeText(activity,texto,Toast.LENGTH_LONG).show();}
    private TextView texto(LinearLayout padre,String valor,int tam){
        TextView v=new TextView(activity);v.setText(valor);v.setTextColor(0xFF526071);v.setTextSize(tam);
        v.setPadding(0,12,0,12);padre.addView(v);return v;
    }
    private EditText campo(LinearLayout padre,String etiqueta,int max,boolean clave){
        texto(padre,etiqueta,13);
        EditText campo=new EditText(activity);campo.setSingleLine(true);campo.setTextColor(0xFF202936);
        campo.setHintTextColor(0xFF718096);campo.setHint(etiqueta);
        campo.setBackgroundTintList(ColorStateList.valueOf(0xFF9AA5B1));
        campo.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});
        campo.setInputType(clave?InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD:InputType.TYPE_CLASS_TEXT);
        campo.setSaveEnabled(false);
        padre.addView(campo,new LinearLayout.LayoutParams(-1,-2));return campo;
    }
    private MaterialButton boton(LinearLayout padre,String texto,boolean principal){
        MaterialButton b=new MaterialButton(activity);b.setText(texto);b.setAllCaps(false);
        b.setCornerRadius(Math.round(12*activity.getResources().getDisplayMetrics().density));
        b.setTextColor(principal?0xFFFFFFFF:0xFF202936);
        b.setBackgroundTintList(ColorStateList.valueOf(principal?0xFF202936:0xFFEDF0F4));
        padre.addView(b,new LinearLayout.LayoutParams(-1,-2));return b;
    }
}
