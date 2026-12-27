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
    private int maximum=Opcodes.V17;
    private boolean matrix;

    // Index the runtime names without creating or redistributing a game JAR.
    private void vanilla(String jarFile,String mapping)throws IOException{
        var names=new HashMap<String,String>();
        var members=new HashMap<String,String>();
        if(!"-".equals(mapping))try(var lines=java.nio.file.Files.newBufferedReader(java.nio.file.Path.of(mapping))){
            String owner=null;
            for(String line;(line=lines.readLine())!=null;){
                if(line.isBlank())continue;
                String[] fields=line.strip().split(" ");
                if(!line.startsWith("\t")){
                    owner=fields[0];names.put(owner,fields[1]);
                }else members.put(owner+" "+fields[0]+(fields.length==3?fields[1]:""),fields[fields.length-1]);
            }
        }
        var remap=new org.objectweb.asm.commons.Remapper(){
            @Override public String map(String type){return names.getOrDefault(type,type);}
            @Override public String mapFieldName(String owner,String name,String desc){return members.getOrDefault(owner+" "+name,name);}
            @Override public String mapMethodName(String owner,String name,String desc){return members.getOrDefault(owner+" "+name+desc,name);}
        };
        try(var jar=new JarFile(jarFile)){
            var entries=jar.entries();
            while(entries.hasMoreElements()){
                var e=entries.nextElement();
                if(!e.getName().endsWith(".class"))continue;
                try(var input=jar.getInputStream(e)){
                    var r=new ClassReader(input);
                    var owner=r.getClassName();
                    String runtime=remap.map(owner);
                    if(!game(runtime)||types.containsKey(runtime))continue;
                    var parents=new ArrayList<String>();
                    if(r.getSuperName()!=null)parents.add(remap.map(r.getSuperName()));
                    for(String it:r.getInterfaces())parents.add(remap.map(it));
                    var indexed=new Api(new HashSet<>(),parents);
                    types.put(runtime,indexed);
                    r.accept(new ClassVisitor(Opcodes.ASM9){
                        @Override public FieldVisitor visitField(int a,String n,String d,String s,Object value){
                            indexed.members.add(remap.mapFieldName(owner,n,d)+remap.mapDesc(d));return null;
                        }
                        @Override public MethodVisitor visitMethod(int a,String n,String d,String s,String[] exceptions){
                            indexed.members.add(remap.mapMethodName(owner,n,d)+remap.mapMethodDesc(d));return null;
                        }
                    },ClassReader.SKIP_CODE|ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
                }
            }
        }
    }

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
        if(reader.readUnsignedShort(6)>maximum || !source.startsWith("dev/betterlitematica/") ||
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
            if(mod&&!matrix) {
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
                    if(mod){if(name.startsWith("dev/betterlitematica/"))inspect(in.readAllBytes());}
                    else index(new ClassReader(in));
                }
            }
        }
    }

    public static void main(String[] args)throws IOException {
        var audit=new ForgeChecks();
        audit.matrix=args.length>1&&args[1].equals("--matrix");
        if(audit.matrix){
            audit.maximum=44+Integer.parseInt(args[2]);
            for(int i=5;i<args.length;i++)audit.read(args[i],false);
            audit.vanilla(args[3],args[4]);
        }else for(int i=1;i<args.length;i++)audit.read(args[i],false);
        audit.read(args[0],true);
        if(!audit.missing.isEmpty())throw new IOException("Missing game symbols:\n"+String.join("\n",audit.missing));
        System.out.printf("Forge checks passed: %d classes, %d distinct game references%n",audit.classes,audit.checked.size());
    }
}
