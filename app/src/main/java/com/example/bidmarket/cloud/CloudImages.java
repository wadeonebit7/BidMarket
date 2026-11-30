package com.example.bidmarket.cloud;

import android.content.Context;
import android.net.Uri;
import android.widget.ImageView;
import com.bumptech.glide.Glide;
import com.google.firebase.storage.FirebaseStorage;
import java.io.*;
import java.util.*;

/** Storage uploads are explicit; Glide maintains a bounded disk cache for offline viewing. */
public final class CloudImages {
    private CloudImages() { }
    public static void show(ImageView view, String path) {
        if(path==null||path.isEmpty()){Glide.with(view).clear(view);view.setImageResource(android.R.drawable.ic_menu_gallery);return;}
        Glide.with(view).load(path.startsWith("https://")?path:new File(path))
                .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.ALL)
                .error(android.R.drawable.ic_menu_gallery).into(view);
    }
    public static Map<String,Object> upload(Context context,String path) {
        new CloudClient(context).requireOnline();
        if(path.startsWith("https://")) {
            Uri uri=Uri.parse(path);String raw=uri.getPath();
            if(raw==null||!raw.contains("/o/"))throw new IllegalArgumentException("Foto inválida");
            return CloudClient.data("path",raw.substring(raw.indexOf("/o/")+3),"url",path);
        }
        File file=new File(path);
        if(!file.isFile())throw new IllegalArgumentException("No se encontró la foto");
        android.graphics.Bitmap bitmap=android.graphics.BitmapFactory.decodeFile(path);
        if(bitmap==null)throw new IllegalArgumentException("Formato de foto inválido");
        int max=Math.max(bitmap.getWidth(),bitmap.getHeight());
        if(max>1920){android.graphics.Bitmap resized=android.graphics.Bitmap.createScaledBitmap(bitmap,
                Math.max(1,bitmap.getWidth()*1920/max),Math.max(1,bitmap.getHeight()*1920/max),true);bitmap.recycle();bitmap=resized;}
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG,85,bytes);bitmap.recycle();
        if(bytes.size()>2*1024*1024)throw new IllegalArgumentException("La foto supera 2 MiB; selecciona una imagen menor");
        android.content.SharedPreferences uploads=context.getSharedPreferences("cloud_uploads",0);
        String fingerprint;
        try{fingerprint=CloudClient.uid()+android.util.Base64.encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()),android.util.Base64.NO_WRAP);}
        catch(Exception e){throw new IllegalStateException(e);}
        String existing=uploads.getString(fingerprint,null);
        if(existing!=null){try{CloudClient.await(FirebaseStorage.getInstance().getReference(existing).getMetadata());
            String url=CloudClient.await(FirebaseStorage.getInstance().getReference(existing).getDownloadUrl()).toString();return CloudClient.data("path",existing,"url",url);}
            catch(Exception e){uploads.edit().remove(fingerprint).apply();}}
        String remote="media/"+CloudClient.uid()+"/"+UUID.randomUUID()+".jpg";
        com.google.firebase.storage.StorageReference ref=FirebaseStorage.getInstance().getReference(remote);
        CloudClient.await(ref.putBytes(bytes.toByteArray(),new com.google.firebase.storage.StorageMetadata.Builder().setContentType("image/jpeg").build()));
        String url=CloudClient.await(ref.getDownloadUrl()).toString();
        uploads.edit().putString(fingerprint,remote).commit();
        // Prime the cache with the actual URL before returning to the UI.
        Glide.with(context).downloadOnly().load(url).submit();
        return CloudClient.data("path",remote,"url",url);
    }
}
