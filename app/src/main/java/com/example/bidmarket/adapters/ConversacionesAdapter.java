package com.example.bidmarket.adapters;

import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.example.bidmarket.R;
import com.example.bidmarket.repositories.ChatRepository.Entrada;
import com.google.android.material.button.MaterialButton;
import java.text.SimpleDateFormat;
import java.util.*;

/** Lista los chats de compra o agrupa los de venta por publicación. */
public final class ConversacionesAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    public interface Abrir { void chat(long id); }
    public interface AbrirPublicacion { void publicacion(long id); }
    private final Abrir abrir;
    private final AbrirPublicacion abrirPublicacion;
    private final Set<Long> expandidas;
    private final List<Object> filas=new ArrayList<>();
    private List<Entrada> datos=new ArrayList<>();
    private boolean vendedor;
    private static final class Grupo {
        final long id;final String titulo;final List<Entrada> chats=new ArrayList<>();
        Grupo(Entrada e){id=e.publicacionId;titulo=e.titulo;}
    }
    public ConversacionesAdapter(Set<Long> expandidas,Abrir abrir,AbrirPublicacion abrirPublicacion){
        this.expandidas=expandidas;this.abrir=abrir;this.abrirPublicacion=abrirPublicacion;setHasStableIds(true);
    }
    public void mostrar(List<Entrada> datos,boolean vendedor){
        this.datos=datos;this.vendedor=vendedor;filas.clear();
        if(vendedor){
            Map<Long,Grupo> grupos=new LinkedHashMap<>();
            for(Entrada e:datos)if(e.comoVendedor)
                grupos.computeIfAbsent(e.publicacionId,id->new Grupo(e)).chats.add(e);
            for(Grupo g:grupos.values()){
                filas.add(g);if(expandidas.contains(g.id))filas.addAll(g.chats);
            }
        }else for(Entrada e:datos)if(!e.comoVendedor)filas.add(e);
        notifyDataSetChanged();
    }
    @Override public long getItemId(int posicion){
        Object fila=filas.get(posicion);return fila instanceof Grupo?-((Grupo)fila).id-1:((Entrada)fila).id;
    }
    @Override public int getItemViewType(int posicion){return filas.get(posicion) instanceof Grupo?1:0;}
    @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent,int tipo){
        View vista=LayoutInflater.from(parent.getContext()).inflate(
                tipo==1?R.layout.item_grupo_conversacion:R.layout.item_conversacion,parent,false);
        return new RecyclerView.ViewHolder(vista){};
    }
    @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder,int posicion){
        Object fila=filas.get(posicion);
        if(fila instanceof Grupo){
            Grupo g=(Grupo)fila;int nuevos=0;for(Entrada e:g.chats)if(e.noLeido)nuevos++;
            boolean abierto=expandidas.contains(g.id);
            MaterialButton b=holder.itemView.findViewById(R.id.btnGrupoConversacion);
            b.setText(g.titulo+"  "+(abierto?"−":"+")+"\n"+g.chats.size()+
                    " conversaciones"+(nuevos>0?" · "+nuevos+" sin leer":""));
            b.setContentDescription(g.titulo+", "+g.chats.size()+" conversaciones, "+nuevos+
                    " sin leer. "+(abierto?"Ocultar":"Mostrar")+" conversaciones");
            b.setOnClickListener(v->{if(abierto)expandidas.remove(g.id);else expandidas.add(g.id);mostrar(datos,vendedor);});
            MaterialButton verPublicacion=holder.itemView.findViewById(R.id.btnVerPublicacionGrupo);
            verPublicacion.setContentDescription(holder.itemView.getContext().getString(R.string.ver_publicacion_titulo,g.titulo));
            verPublicacion.setOnClickListener(v->abrirPublicacion.publicacion(g.id));
        }else{
            Entrada e=(Entrada)fila;View v=holder.itemView;
            TextView nombre=v.findViewById(R.id.tvChatNombre);
            nombre.setText(e.interlocutor);nombre.setTypeface(null,e.noLeido?Typeface.BOLD:Typeface.NORMAL);
            ((TextView)v.findViewById(R.id.tvChatFecha)).setText(new SimpleDateFormat("dd/MM · HH:mm",Locale.getDefault()).format(new Date(e.fecha)));
            TextView producto=v.findViewById(R.id.tvChatPublicacion);
            producto.setText(e.titulo);producto.setVisibility(vendedor?View.GONE:View.VISIBLE);
            ((TextView)v.findViewById(R.id.tvChatUltimo)).setText(e.ultimo);
            v.findViewById(R.id.tvChatNoLeido).setVisibility(e.noLeido?View.VISIBLE:View.GONE);
            v.setOnClickListener(view->abrir.chat(e.id));
        }
    }
    @Override public int getItemCount(){return filas.size();}
}
