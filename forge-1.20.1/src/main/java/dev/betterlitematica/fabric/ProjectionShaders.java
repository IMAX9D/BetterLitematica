package dev.betterlitematica.fabric;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;
final class ProjectionShaders {
 private static ShaderProgram surface,composite,overlayLines,overlayFaces;
 static ShaderProgram surface(){return surface;}
 static ShaderProgram composite(){return composite;}

 static final float NEAR_CLEAR=1f,NEAR_FULL=3f,NEAR_MIN=.18f;
 static ShaderProgram overlayLines(){return near(EntityOverlayMask.bind(overlayLines),false);}
 static ShaderProgram overlayFaces(){return near(EntityOverlayMask.bind(overlayFaces),false);}
 static ShaderProgram nearLines(){return near(EntityOverlayMask.bind(overlayLines),true);}
 static ShaderProgram nearFaces(){return near(EntityOverlayMask.bind(overlayFaces),true);}

 static ShaderProgram nearLinesDepthTested(){return near(unmasked(overlayLines),true);}
 static ShaderProgram nearFacesDepthTested(){return near(unmasked(overlayFaces),true);}
 private static ShaderProgram unmasked(ShaderProgram shader){shader.getUniformOrDefault("EntityMaskEnabled").set(0);return shader;}
 private static ShaderProgram near(ShaderProgram shader,boolean fade){var uniform=shader.getUniformOrDefault("NearFade");if(fade)uniform.set(NEAR_CLEAR,NEAR_FULL,NEAR_MIN);else uniform.set(0f,0f,1f);return shader;}
 static void register(RegisterShadersEvent event){
    try{
        var resources=event.getResourceProvider();
        event.registerShader(new ShaderProgram(resources,"betterlitematica:overlay_lines",VertexFormats.LINES),p->overlayLines=p);
        event.registerShader(new ShaderProgram(resources,"betterlitematica:overlay_faces",VertexFormats.POSITION_COLOR),p->overlayFaces=p);
        event.registerShader(new ShaderProgram(resources,"betterlitematica:projection_surface",VertexFormats.POSITION_TEXTURE_COLOR),p->surface=p);
        event.registerShader(new ShaderProgram(resources,"betterlitematica:projection_composite",VertexFormats.POSITION_TEXTURE_COLOR),p->composite=p);
    }catch(java.io.IOException e){throw new IllegalStateException("无法加载投影着色器",e);}
 }
}
