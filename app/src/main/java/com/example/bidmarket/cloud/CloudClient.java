package com.example.bidmarket.cloud;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Looper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.functions.FirebaseFunctions;
import com.google.firebase.database.FirebaseDatabase;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Authenticated, online-only RPCs. Call blocking methods only on a worker executor. */
public final class CloudClient {
    private final Context context;
    public CloudClient(Context context) { this.context = context.getApplicationContext(); }
    public static String uid() {
        if (FirebaseAuth.getInstance().getCurrentUser() == null) throw new IllegalStateException("Inicia sesión");
        return FirebaseAuth.getInstance().getCurrentUser().getUid();
    }
    public boolean online() {
        ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
        NetworkCapabilities cap = cm.getNetworkCapabilities(cm.getActiveNetwork());
        return cap != null && cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }
    public void requireOnline() {
        if (!online()) throw new IllegalStateException("Sin conexión · solo puedes consultar datos guardados");
    }
    public static <T> T await(Task<T> task) {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("Operación de red fuera del hilo de trabajo");
        try { return Tasks.await(task, 45, TimeUnit.SECONDS); }
        catch (Exception e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            throw new IllegalStateException(cause.getMessage() == null ? "No se pudo confirmar la operación; vuelve a consultar" : cause.getMessage(), cause);
        }
    }
    public static Map<String,Object> data(Object... pairs) {
        Map<String,Object> result = new HashMap<>();
        for (int i=0;i<pairs.length;i+=2) result.put((String)pairs[i],pairs[i+1]);
        return result;
    }
    @SuppressWarnings("unchecked")
    public Map<String,Object> call(String action, Map<String,Object> input) {
        requireOnline(); uid();
        Map<String,Object> payload = new HashMap<>(input); payload.put("action",action);
        return (Map<String,Object>)await(FirebaseFunctions.getInstance("us-central1")
                .getHttpsCallable("mercado").call(payload)).getData();
    }
    /** Persist only an idempotency key, never a queued action or its plaintext content. */
    public Map<String,Object> mutate(String action, Map<String,Object> input) {
        requireOnline();
        String fingerprint;
        try {
            java.security.MessageDigest digest=java.security.MessageDigest.getInstance("SHA-256");
            byte[] bytes=digest.digest((uid()+action+new org.json.JSONObject(new TreeMap<>(input)))
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            fingerprint=android.util.Base64.encodeToString(bytes,android.util.Base64.NO_WRAP);
        }catch(Exception e){throw new IllegalStateException(e);}
        android.content.SharedPreferences prefs=context.getSharedPreferences("cloud_operations",0);
        String operation=prefs.getString(fingerprint,null);
        if(operation==null){operation=UUID.randomUUID().toString();prefs.edit().putString(fingerprint,operation).commit();}
        Map<String,Object> payload=new HashMap<>(input);payload.put("operation",operation);
        Map<String,Object> result=call(action,payload);
        prefs.edit().remove(fingerprint).apply(); return result;
    }
    public static FirebaseDatabase database() {
        return FirebaseDatabase.getInstance("https://bidmarket-fd950-default-rtdb.firebaseio.com");
    }
}
