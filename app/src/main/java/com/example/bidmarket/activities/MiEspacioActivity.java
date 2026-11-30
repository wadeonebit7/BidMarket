package com.example.bidmarket.activities;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.bidmarket.R;
import com.example.bidmarket.adapters.PublicacionAdapter;
import com.example.bidmarket.models.Publicacion;
import com.example.bidmarket.repositories.FavoritoRepository;
import com.example.bidmarket.repositories.PublicacionRepository;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Muestra las publicaciones propias y las publicaciones guardadas del usuario. */
public final class MiEspacioActivity extends SesionActivity {
    private static final int PROPIAS = 0;
    private static final int FAVORITOS = 1;

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private PublicacionRepository publicaciones;
    private FavoritoRepository favoritos;
    private PublicacionAdapter adapter;
    private int usuarioId;
    private int seccion = PROPIAS;
    private TextView vacio;
    private MaterialButton btnPropias;
    private MaterialButton btnFavoritos;
    private PerfilController perfil;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_mi_espacio);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightStatusBars(true);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightNavigationBars(true);

        View root = findViewById(R.id.miEspacioRoot);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        usuarioId = getSharedPreferences("MisPreferencias", MODE_PRIVATE)
                .getInt("usuario_id", -1);
        if (usuarioId <= 0) { finish(); return; }

        publicaciones = new PublicacionRepository(this);
        favoritos = new FavoritoRepository(this);
        vacio = findViewById(R.id.tvMiEspacioVacio);
        btnPropias = findViewById(R.id.btnSeccionPropias);
        btnFavoritos = findViewById(R.id.btnSeccionFavoritos);

        MaterialToolbar toolbar = findViewById(R.id.toolbarMiEspacio);
        toolbar.setNavigationOnClickListener(v -> finish());
        perfil=new PerfilController(this,io,usuarioId,state);

        RecyclerView lista = findViewById(R.id.rvMiEspacio);
        lista.setLayoutManager(new GridLayoutManager(this, 2));
        adapter = new PublicacionAdapter(new ArrayList<>(),
                publicacion -> {
                    Intent intent = new Intent(this, DetallePublicacionActivity.class);
                    intent.putExtra("publicacion_id", (long) publicacion.getId());
                    intent.putExtra("modo_gestion_propietario", seccion == PROPIAS);
                    startActivity(intent);
                });
        lista.setAdapter(adapter);
        com.example.bidmarket.cloud.CloudPaging.attach(this,lista,io,()->seccion==PROPIAS?"own":"saved",this::cargar);

        btnPropias.setOnClickListener(v -> seleccionar(PROPIAS));
        btnFavoritos.setOnClickListener(v -> seleccionar(FAVORITOS));
        if (state != null) seccion = state.getInt("seccion", PROPIAS);
        actualizarSelector();
    }

    private void seleccionar(int nuevaSeccion) {
        if (seccion == nuevaSeccion) return;
        seccion = nuevaSeccion;
        actualizarSelector();
        cargar();
    }

    private void actualizarSelector() {
        configurarBoton(btnPropias, seccion == PROPIAS);
        configurarBoton(btnFavoritos, seccion == FAVORITOS);
    }

    private void configurarBoton(MaterialButton boton, boolean activo) {
        boton.setBackgroundTintList(ColorStateList.valueOf(
                Color.parseColor(activo ? "#202936" : "#E9EDF2")));
        boton.setTextColor(Color.parseColor(activo ? "#FFFFFF" : "#202936"));
    }

    @Override protected void onCloudChanged(){cargar();if(perfil!=null)perfil.cargar();}
    @Override protected void onResume() {
        super.onResume();
        if(perfil!=null)perfil.cargar();
        cargar();
    }

    private void cargar() {
        final int solicitada = seccion;
        io.execute(() -> {
            try {
                List<Publicacion> datos = solicitada == PROPIAS
                        ? publicaciones.listarPropias(usuarioId)
                        : favoritos.listar(usuarioId);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || seccion != solicitada) return;
                    adapter.reemplazar(datos);
                    vacio.setText(solicitada == PROPIAS
                            ? "Aún no has creado publicaciones."
                            : "Todavía no tienes publicaciones guardadas.");
                    vacio.setVisibility(datos.isEmpty() ? View.VISIBLE : View.GONE);
                });
            } catch (Exception ex) {
                runOnUiThread(() -> Toast.makeText(this,
                        "No se pudo cargar esta sección", Toast.LENGTH_LONG).show());
            }
        });
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putInt("seccion", seccion);
        if(perfil!=null)perfil.guardarEstado(out);
        super.onSaveInstanceState(out);
    }

    @Override protected void onDestroy() {
        if(perfil!=null)perfil.destruir();
        super.onDestroy();
        io.shutdown();
    }
}
