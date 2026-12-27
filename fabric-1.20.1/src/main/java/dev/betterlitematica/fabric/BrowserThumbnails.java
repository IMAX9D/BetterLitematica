package dev.betterlitematica.fabric;

import dev.betterlitematica.runtime.SessionIo;
import dev.betterlitematica.runtime.UiGlyphArt;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** At most one background read, 24 small textures, no scans of offscreen files. */
final class BrowserThumbnails implements AutoCloseable {
    private final ProjectionController controller;
    private final LinkedHashMap<String,OverlayPreview> cache=new LinkedHashMap<>(32,.75f,true);
    private final Set<String> failed=new LinkedHashSet<>();
    private final List<String> visible=new ArrayList<>();
    private CompletableFuture<int[]> pending;
    private CompletableFuture<?> source;
    private String path;
    private int first=-1,last=-1;
    private List<SessionIo.FileEntry> files;
    private long readyAt;

    BrowserThumbnails(ProjectionController controller){this.controller=controller;}

    void visible(List<SessionIo.FileEntry> entries,int from,int to){
        if(files==entries && first==from && last==to)return;
        files=entries;first=from;last=to;visible.clear();
        for(int i=from;i<to;i++)if(!entries.get(i).directory())visible.add(entries.get(i).path());
        if(path!=null && !visible.contains(path))interrupt();
        readyAt=System.nanoTime()+120_000_000L;
    }
    void tick(){
        if(pending!=null){
            if(!pending.isDone())return;
            var image=new OverlayPreview(0,96);
            try {
                image.pixels(pending.join());
                cache.put(path,image);
                if(cache.size()>24){
                    var it=cache.values().iterator();
                    it.next().close();it.remove();
                }
            }catch(RuntimeException e){image.close();failed.add(path);}
            pending=null;source=null;path=null;
        }
        if(System.nanoTime()<readyAt)return;
        for(String next:visible){
            if(cache.containsKey(next)||failed.contains(next))continue;
            try {
                path=next;
                var job=controller.previewFile(next);source=job;
                pending=job.thenApply(images->{
                    int side=images.side(),size=Math.min(128,side);
                    int[] src=images.views().get(0);
                    if(size==side)return src;
                    var out=new int[size*size];
                    for(int y=0;y<size;y++)for(int x=0;x<size;x++)out[y*size+x]=src[(y*side/size)*side+x*side/size];
                    return out;
                });
            }catch(RuntimeException e){failed.add(next);path=null;}
            break;
        }
    }
    void draw(SessionIo.FileEntry file,double x,double y,int size){
        OverlayPreview image=cache.get(file.path());
        var ui=IndependentUi.INSTANCE;
        if(image!=null)image.drawRegion(0,0,image.sourceSize(),x,y,size,size);
        else if(failed.contains(file.path()))ui.centered("暂无预览",x,y,size,size,UiTheme.MUTED);
        else ui.glyph(file.directory()?UiGlyphArt.Kind.FOLDER:UiGlyphArt.Kind.FILE,x+23,y+23,24,file.directory()?UiTheme.ACCENT:UiTheme.MUTED);
    }
    void interrupt(){
        if(pending!=null)pending.cancel(false);
        if(source!=null)source.cancel(true);
        pending=null;source=null;path=null;
    }
    @Override public void close(){
        interrupt();
        cache.values().forEach(OverlayPreview::close);
        cache.clear();failed.clear();visible.clear();files=null;
    }
}
