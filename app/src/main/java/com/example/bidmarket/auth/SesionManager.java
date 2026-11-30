package com.example.bidmarket.auth;

import android.content.Context;
import android.content.SharedPreferences;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

/** Comprobación en segundo plano; descarta preferencias huérfanas o cuentas inactivas. */
public final class SesionManager {
    private SesionManager(){}
    public static int validar(Context context) {
        // Opening SQLite applies the explicitly authorized v10 reset before validating preferences.
        com.example.bidmarket.cloud.CloudCache cache=new com.example.bidmarket.cloud.CloudCache(context);
        new com.example.bidmarket.database.BidMarketDbHelper(context).getReadableDatabase();
        SharedPreferences prefs=context.getSharedPreferences("MisPreferencias",Context.MODE_PRIVATE);
        com.google.firebase.auth.FirebaseUser user=FirebaseAuth.getInstance().getCurrentUser();
        int id=prefs.getInt("usuario_id",-1);
        if(user!=null&&id>0&&cache.local("user",user.getUid())==id){
            if(new com.example.bidmarket.cloud.CloudClient(context).online()){
                try {com.example.bidmarket.cloud.CloudClient.await(user.reload());
                    return new com.example.bidmarket.cloud.CloudRepository(context).profile();}
                catch(Exception e){
                    Throwable cause=e;while(cause.getCause()!=null)cause=cause.getCause();
                    if(cause instanceof com.google.firebase.FirebaseNetworkException
                        || cause instanceof java.io.IOException
                        || cause instanceof java.util.concurrent.TimeoutException) return id;
                    if(cause instanceof com.google.firebase.functions.FirebaseFunctionsException){
                        com.google.firebase.functions.FirebaseFunctionsException.Code code=((com.google.firebase.functions.FirebaseFunctionsException)cause).getCode();
                        if(code==com.google.firebase.functions.FirebaseFunctionsException.Code.UNAVAILABLE
                                ||code==com.google.firebase.functions.FirebaseFunctionsException.Code.DEADLINE_EXCEEDED) return id;
                    }
                }
            }else return id;
        }
        prefs.edit().remove("usuario_id").remove("auth_provider").apply();
        FirebaseAuth.getInstance().signOut();return -1;
    }
}
