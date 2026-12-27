import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.jar.*;
import org.objectweb.asm.*;

/**
 * Check references in the final SRG bytecode against the installed Forge client.
 * Patched classes precede vanilla classes. No game or mod code is executed.
 */
public final class ForgeChecks {
    private record Api(Set<String> members, List<String> parents) {}
    private final Map<String,Api> types=new HashMap<>();
    private final Set<String> missing=new TreeSet<>(), checked=new HashSet<>();
    private int classes;

    private static boolean game(String owner) {
        return owner.startsWith("net/minecraft/") || owner.startsWith("net/minecraftforge/") ||
               owner.startsWith("com/mojang/blaze3d/");
    }

    private void index(ClassReader reader) {
        var parents=new ArrayList<>(List.of(reader.getInterfaces()));
        if(reader.getSuperName()!=null)parents.add(reader.getSuperName());
        var symbols=new Api(new HashSet<>(),parents);
        types.put(reader.getClassName(),symbols);
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override public FieldVisitor visitField(int flags,String name,String desc,String sig,Object value) {
                symbols.members.add(name+desc);
                return null;
            }
            @Override public MethodVisitor visitMethod(int flags,String name,String desc,String sig,String[] exceptions) {
                symbols.members.add(name+desc);
                return null;
            }
        },ClassReader.SKIP_CODE|ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
    }

    private boolean has(String owner,String key) {
        if(owner.startsWith("java/") && !types.containsKey(owner)) {
            try(var in=ClassLoader.getPlatformClassLoader().getResourceAsStream(owner+".class")) {
                if(in!=null)index(new ClassReader(in));
            } catch(IOException e) { throw new UncheckedIOException(e); }
        }
        var type=types.get(owner);
        if(type==null)return false;
        if(type.members.contains(key))return true;
        if(key.startsWith("<init>"))return false;
        for(String parent:type.parents)if(has(parent,key))return true;
        return false;
    }

    private void inspect(byte[] bytes) {
        var reader=new ClassReader(bytes);
        var source=reader.getClassName();
        var constants=new String(bytes,StandardCharsets.ISO_8859_1);
        if(reader.readUnsignedShort(6)>Opcodes.V17 || !source.startsWith("dev/betterlitematica/") ||
            constants.contains("net/fabricmc/") || constants.contains("net.fabricmc."))
            throw new IllegalStateException("Unexpected class, Java level or Fabric dependency: "+source);
        classes++;
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override public MethodVisitor visitMethod(int flags,String name,String desc,String sig,String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9) {
                    private void verify(String owner,String member,String signature) {
                        if(!game(owner))return;
                        String key=owner+"."+member+signature;
                        if(checked.add(key) && !has(owner,member+signature))missing.add(key+" from "+source+"."+name);
                    }
                    @Override public void visitFieldInsn(int op,String owner,String member,String sig) {
                        verify(owner,member,sig);
                    }
                    @Override public void visitMethodInsn(int op,String owner,String member,String sig,boolean itf) {
                        verify(owner,member,sig);
                    }
                    @Override public void visitInvokeDynamicInsn(String name,String desc,Handle bootstrap,Object... args) {
                        for(Object arg:args)if(arg instanceof Handle h)verify(h.getOwner(),h.getName(),h.getDesc());
                    }
                };
            }
        },ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
    }

    private void read(String path,boolean mod)throws IOException {
        try(JarFile jar=new JarFile(path)) {
            if(mod) {
                for(String entry:List.of("META-INF/mods.toml","META-INF/accesstransformer.cfg",
                        "META-INF/jarjar/metadata.json","META-INF/jarjar/mixinextras-forge-0.5.0.jar",
                        "betterlitematica.mixins.json","pack.mcmeta","dev/betterlitematica/fabric/ForgeEntry.class",
                        "dev/betterlitematica/fabric/NavigationDisplay.class","dev/betterlitematica/team/CrewServer.class",
                        "assets/betterlitematica/shaders/core/projection_composite.json")) {
                    if(jar.getJarEntry(entry)==null)throw new IOException("Missing Forge package entry: "+entry);
                }
                if(jar.getJarEntry("fabric.mod.json")!=null || jar.getJarEntry("betterlitematica.accesswidener")!=null ||
                        !"betterlitematica.mixins.json,betterlitematica.placement.mixins.json".equals(jar.getManifest().getMainAttributes().getValue("MixinConfigs")))
                    throw new IOException("Wrong loader metadata");
            }
            var entries=jar.entries();
            while(entries.hasMoreElements()) {
                var entry=entries.nextElement();
                var name=entry.getName();
                if(!name.endsWith(".class") || !mod && (!game(name)||types.containsKey(name.substring(0,name.length()-6))))continue;
                try(var in=jar.getInputStream(entry)) {
                    if(mod)inspect(in.readAllBytes());
                    else index(new ClassReader(in));
                }
            }
        }
    }

    public static void main(String[] args)throws IOException {
        var audit=new ForgeChecks();
        for(int i=1;i<args.length;i++)audit.read(args[i],false);
        audit.read(args[0],true);
        if(!audit.missing.isEmpty())throw new IOException("Missing game symbols:\n"+String.join("\n",audit.missing));
        System.out.printf("Forge checks passed: %d classes, %d distinct game references%n",audit.classes,audit.checked.size());
    }
}
