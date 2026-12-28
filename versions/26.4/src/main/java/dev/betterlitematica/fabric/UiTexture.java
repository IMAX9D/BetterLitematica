package dev.betterlitematica.fabric;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

final class UiTexture implements AutoCloseable {
    private static long sequence;
    private static final ArrayDeque<Identifier> retired=new ArrayDeque<>();
    private static final Map<Identifier,UiTexture> live=new HashMap<>();
    private NativeImage pixels;
    private TextureResources resources;
    private FilterMode filter=FilterMode.NEAREST;
    private boolean mipmaps;

    UiTexture(NativeImage image){pixels=image;}
    NativeImage getPixels(){return pixels;}
    void setFilter(boolean linear,boolean mipmaps){
        this.filter=linear?FilterMode.LINEAR:FilterMode.NEAREST;
        this.mipmaps=mipmaps;
    }
    static Identifier register(String name,UiTexture texture){
        var id=Identifier.fromNamespaceAndPath("betterlitematica",name+"/"+(sequence++));
        var sampler=RenderSystem.getSamplerCache().getClampToEdge(texture.filter,texture.mipmaps);
        texture.resources=TextureResources.from2dImage(()->"BetterLitematica UI",texture.pixels,sampler);
        Minecraft.getInstance().getTextureManager().registerProvider(id,new ExternalTextureProvider(texture.resources));
        live.put(id,texture);
        return id;
    }
    static void retire(Identifier id){if(id!=null)retired.addLast(id);}
    static void collect(){
        while(!retired.isEmpty()){
            var id=retired.removeFirst();
            var texture=live.remove(id);
            if(texture==null)continue;
            RenderSystem.queueFencedTask(()->{
                try{Minecraft.getInstance().getTextureManager().release(id);}
                finally{texture.close();}
            });
        }
    }
    void uploadRegion(int x,int y,int width,int height){
        if(pixels==null||resources==null)return;
        try(var region=new NativeImage(width,height,false)){
            pixels.copyRect(region,x,y,0,0,width,height,false,false);
            region.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(),resources.texture(),0,0,x,y);
        }
    }
    @Override public void close(){
        if(resources!=null){resources.close();resources=null;}
        if(pixels!=null){pixels.close();pixels=null;}
    }
}
