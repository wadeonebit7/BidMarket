package com.example.bidmarket.repositories;
import android.content.Context;
import com.example.bidmarket.cloud.CloudRepository;
/** Autentica con Firebase y conserva únicamente el perfil confirmado en SQLite. */
public final class AuthRepository {
    private final Context context;
    private final CloudRepository cloud;
    public AuthRepository(Context context){this.context=context.getApplicationContext();cloud=new CloudRepository(context);}
    /** @return ID local del perfil vinculado al UID autenticado; requiere conexión. */
    public int iniciarSesion(String email, String password) {
        new com.example.bidmarket.cloud.CloudClient(context).requireOnline();
        com.example.bidmarket.cloud.CloudClient.await(com.google.firebase.auth.FirebaseAuth.getInstance().signInWithEmailAndPassword(email,password));
        int profile=cloud.profile();
        if(profile<=0)throw new IllegalStateException("Completa el registro con este correo y contraseña para elegir tu nombre de usuario");
        return profile;
    }
    /** Crea o completa un registro interrumpido después de autenticar su contraseña.
     * @return ID local del perfil confirmado por Firebase.
     */
    public long registrarUsuario(String nombre, String usuario, String correo, String password) {
        new com.example.bidmarket.cloud.CloudClient(context).requireOnline();
        try{
            com.example.bidmarket.cloud.CloudClient.await(com.google.firebase.auth.FirebaseAuth.getInstance().createUserWithEmailAndPassword(correo,password));
        }catch(IllegalStateException e){
            if(!(e.getCause() instanceof com.google.firebase.auth.FirebaseAuthUserCollisionException))throw e;
            // An interrupted registration can be completed only after proving ownership.
            com.example.bidmarket.cloud.CloudClient.await(com.google.firebase.auth.FirebaseAuth.getInstance().signInWithEmailAndPassword(correo,password));
            if(cloud.profile()>0)throw new IllegalStateException("La cuenta ya existe; inicia sesión");
        }
        return cloud.saveProfile(nombre,usuario,"",null);
    }
}
