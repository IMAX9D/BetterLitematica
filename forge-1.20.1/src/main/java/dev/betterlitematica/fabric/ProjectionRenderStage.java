package dev.betterlitematica.fabric;

final class ProjectionRenderStage {
    private ProjectionRenderStage(){}
    static void draw(ProjectionController controller,WorldRenderContext context){
        if(ProjectionShaderPass.shadowPass())return;
        // Vanilla draws weather with its own model-view on the GPU stack.
        // Submit after LevelRenderer restores it, including when shaders are off.
        var copy=context.snapshot();
        ProjectionShaderPass.defer(context.world(),()->{
            try{controller.render(copy);controller.capturePreview();}
            finally{EntityOverlayMask.reset();}
        });
    }
}
