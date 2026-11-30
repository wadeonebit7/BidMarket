package com.example.bidmarket.cloud;

import android.app.Activity;
import android.widget.Toast;
import androidx.recyclerview.widget.RecyclerView;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/** Loads bounded older pages when a list reaches its end. */
public final class CloudPaging {
    private CloudPaging() { }
    public static void attach(Activity activity,RecyclerView list,Executor io,Supplier<String> section,Runnable changed){
        list.addOnScrollListener(new RecyclerView.OnScrollListener(){
            private boolean loading;
            @Override public void onScrolled(RecyclerView view,int dx,int dy){
                CloudRepository repo=new CloudRepository(activity);String kind=section.get();
                if(dy<=0||view.canScrollVertically(1)||loading||!repo.hasMore(kind))return;
                loading=true;io.execute(()->{
                    try{repo.page(kind);activity.runOnUiThread(()->{loading=false;if(!activity.isDestroyed())changed.run();});}
                    catch(Exception e){activity.runOnUiThread(()->{loading=false;if(!activity.isDestroyed())Toast.makeText(activity,e.getMessage(),Toast.LENGTH_LONG).show();});}
                });
            }
        });
    }
}
