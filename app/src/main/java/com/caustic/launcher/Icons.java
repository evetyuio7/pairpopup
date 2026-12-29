package com.caustic.launcher;

import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.util.LruCache;
import android.widget.ImageView;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;

/** A replacement package has new App objects and therefore distinct artwork keys. */
final class Icons {
    private final ExecutorService worker=HomeStore.worker("Caustic icons");
    private static final int COLOR=0, CLEAR=1, EXPERIMENT=2;
    private record Key(Home.App app,int kind) {}
    record Image(Bitmap bitmap,boolean monochrome) {}
    private final Map<Key,List<Consumer<Image>>> waiting=new HashMap<>();
    private final LruCache<Key,Image> cache=new LruCache<>((int)Math.min(24*1024*1024L,Runtime.getRuntime().maxMemory()/12)) {
        @Override protected int sizeOf(Key k,Image image) { return image.bitmap.getAllocationByteCount(); }
    };

    void bind(Home h,Home.App app,boolean clear,ImageView view) {
        int kind=!clear||h.p.getBoolean("original:"+app.id,false) ? COLOR :
                h.p.getBoolean("experimental:"+app.id,false)?EXPERIMENT:CLEAR;
        int tint=h.mode().equals("Tinted")?h.p.getInt("tint",0xffd8e1ff):0xfff4f5ff;
        WeakReference<ImageView> ref=new WeakReference<>(view);
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setOutlineProvider(new android.view.ViewOutlineProvider(){
            @Override public void getOutline(android.view.View v,Outline o) {
                o.setRoundRect(0,0,v.getWidth(),v.getHeight(),v.getWidth()*.25f);
            }
        });
        Key key=new Key(app,kind);
        if(cache.get(key)==null) view.setImageResource(android.R.drawable.sym_def_app_icon);
        request(h,key,img->{
            ImageView target=ref.get();
            if(target==null || img==null) return;
            if(img.monochrome) target.setColorFilter(tint,PorterDuff.Mode.SRC_IN);
            target.setClipToOutline(!img.monochrome);
            target.setImageBitmap(img.bitmap);
        });
    }

    void preview(Home h,Home.App app,Consumer<Bitmap> callback) {
        request(h,new Key(app,EXPERIMENT),image->callback.accept(image!=null && image.monochrome ? image.bitmap:null));
    }

    private void request(Home home,Key key,Consumer<Image> callback) {
        Image cached=cache.get(key);
        if(cached!=null) { callback.accept(cached); return; }
        List<Consumer<Image>> pending=waiting.get(key);
        if(pending!=null) { pending.add(callback); return; }
        waiting.put(key,new ArrayList<>(List.of(callback)));
        android.content.Context context=home.getApplicationContext();
        worker.execute(()->{
            Image image=decode(context.getPackageManager(),key);
            HomeStore.MAIN.post(()->{
                if(image!=null) cache.put(key,image);
                for(Consumer<Image> apply:waiting.remove(key)) apply.accept(image);
            });
        });
    }

    private static Image decode(PackageManager pm,Key key) {
        try {
            Drawable icon=key.app.info.loadIcon(pm);
            if(icon==null) icon=pm.getDefaultActivityIcon();
            Bitmap bitmap=null;
            if(key.kind==CLEAR) bitmap=Artwork.render(icon,true);
            if(key.kind==EXPERIMENT) bitmap=Artwork.experimental(icon);
            boolean mono=bitmap!=null;
            if(bitmap==null) bitmap=Artwork.render(icon,false);
            if(bitmap!=null) {
                bitmap.prepareToDraw();
                return new Image(bitmap,mono);
            }
        } catch(RuntimeException ignored) { /* An app can disappear while the request is queued. */ }
        return null;
    }
    void trim() { cache.trimToSize(cache.maxSize()/3); }
}
