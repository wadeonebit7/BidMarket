package com.example.bidmarket.repositories;
import android.content.Context;
import com.example.bidmarket.cloud.CloudClient;
import com.example.bidmarket.cloud.CloudRepository;
/** Recupera perfiles de Google por el UID autenticado, nunca por coincidencia de correo. */
public final class GoogleAccountRepository {
    private final CloudRepository cloud;
    public GoogleAccountRepository(Context context){cloud=new CloudRepository(context);}
    /** @return ID local confirmado, o null si falta completar el perfil. */
    public Integer buscarPerfil(String firebaseUid){
        if(!CloudClient.uid().equals(firebaseUid))throw new IllegalArgumentException("La sesión cambió");
        int id=cloud.profile();return id>0?id:null;
    }
    public int crearPerfil(String firebaseUid,String correoVerificado,String nombre,String nombreUsuario,boolean aceptoTerminos){
        if(!CloudClient.uid().equals(firebaseUid)||!aceptoTerminos)throw new IllegalArgumentException("Confirma tu cuenta y los términos");
        return cloud.saveProfile(nombre,nombreUsuario,"",null);
    }
}
