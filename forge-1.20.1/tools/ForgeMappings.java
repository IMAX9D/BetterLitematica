import net.fabricmc.mappingio.MappingReader;
import net.fabricmc.mappingio.tree.MemoryMappingTree;
import net.fabricmc.tinyremapper.*;
import net.fabricmc.tinyremapper.extension.mixin.MixinExtension;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.jar.*;

/** Join Yarn and Forge's installation-time SRG map on the official obfuscated namespace.
 * Only names actually present in the user's installation are used. No game code or
 * mappings are redistributed. The same join supplies bytecode, Mixin and AT names. */
public final class ForgeMappings {
    private final Map<String,String> classes=new HashMap<>(),members=new HashMap<>();
    private final Map<String,String> obfToNamed=new HashMap<>();
    private final Map<String,String> namedToSrg=new HashMap<>(),srgToNamed=new HashMap<>();
    private final Map<String,String> atNames=new HashMap<>();
    private final MemoryMappingTree yarn=new MemoryMappingTree();
    private final int named;
    private static final Pattern OBJECT=Pattern.compile("L([^;]+);");

    ForgeMappings(Path tiny,Path merged)throws IOException {
        MappingReader.read(tiny,yarn);
        named=yarn.getNamespaceId("named");
        if(named<0 || !yarn.getSrcNamespace().equals("official"))throw new IOException("Expected official -> named Yarn mappings");
        try(var reader=Files.newBufferedReader(merged)){
            String owner=null;
            for(String line;(line=reader.readLine())!=null;){
                if(line.isBlank()||line.startsWith("tsrg2")||line.startsWith("\t\t"))continue;
                String[] fields=line.strip().split(" ");
                if(line.charAt(0)!='\t'){
                    owner=fields[0];classes.put(owner,fields[1]);
                }else if(fields.length>=2){
                    String key=owner+" "+fields[0]+(fields.length>2?fields[1]:"");
                    members.put(key,fields.length>2?fields[2]:fields[1]);
                }
            }
        }
        for(var c:yarn.getClasses()){
            String from=c.getName(named),to=classes.get(c.getSrcName());
            if(from!=null && to!=null){
                obfToNamed.put(c.getSrcName(),from);namedToSrg.put(from,to);srgToNamed.put(to,from);
            }
        }
        if(namedToSrg.size()<5000)throw new IOException("Incomplete Forge class mapping");
    }
    static String descriptor(String desc, Map<String,String> table){
        return OBJECT.matcher(desc).replaceAll(m->Matcher.quoteReplacement("L"+table.getOrDefault(m.group(1),m.group(1))+";"));
    }
    IMappingProvider names(boolean reverse){
        return out->{
            (reverse?srgToNamed:namedToSrg).forEach(out::acceptClass);
            // Tiny omits some already-named members (notably RenderSystem on 1.18).
            // Forge still gives those methods SRG names.
            for(var entry:members.entrySet()){
                String key=entry.getKey();
                int split=key.indexOf(' '),args=key.indexOf('(');
                if(args<=split)continue;
                String owner=key.substring(0,split),name=key.substring(split+1,args);
                if(!owner.startsWith("com/mojang/") || name.startsWith("<"))continue;
                String desc=key.substring(args);
                var cls=yarn.getClass(owner);
                if(cls!=null && cls.getMethod(name,desc)!=null)continue;
                String srg=classes.get(owner),dest=entry.getValue();
                if(srg==null || name.equals(dest))continue;
                if(reverse)out.acceptMethod(new IMappingProvider.Member(srg,dest,descriptor(desc,classes)),name);
                else out.acceptMethod(new IMappingProvider.Member(owner,name,descriptor(desc,obfToNamed)),dest);
            }
            for(var c:yarn.getClasses()){
                String src=c.getSrcName(),owner=c.getName(named),srg=classes.get(src);
                if(owner==null||srg==null)continue;
                for(var m:c.getMethods()){
                    String name=m.getName(named),desc=m.getDesc(named);
                    String dest=members.get(src+" "+m.getSrcName()+m.getSrcDesc());
                    if(name==null||name.startsWith("<")||dest==null)continue;
                    atNames.put(owner+" "+name+desc,dest);
                    if(reverse)out.acceptMethod(new IMappingProvider.Member(srg,dest,descriptor(desc,namedToSrg)),name);
                    else out.acceptMethod(new IMappingProvider.Member(owner,name,desc),dest);
                }
                for(var f:c.getFields()){
                    String name=f.getName(named),desc=f.getDesc(named);
                    String dest=members.get(src+" "+f.getSrcName());
                    if(name==null||dest==null)continue;
                    atNames.put(owner+" "+name,dest);
                    if(reverse)out.acceptField(new IMappingProvider.Member(srg,dest,descriptor(desc,namedToSrg)),name);
                    else out.acceptField(new IMappingProvider.Member(owner,name,desc),dest);
                }
            }
        };
    }
    void access(Path aw,Path destination)throws IOException{
        List<String> ats=new ArrayList<>();
        for(String line:Files.readAllLines(aw)){
            var p=line.trim().split("\\s+");
            if(line.isBlank()||p[0].startsWith("#")||p[0].equals("accessWidener"))continue;
            if(!p[0].equals("accessible"))throw new IOException(line);
            String srg=namedToSrg.get(p[2]);
            if(srg==null)throw new IOException("Missing class: "+line);
            String rule="public "+srg.replace('/','.');
            if(!p[1].equals("class")){
                // Access wideners also expose the owner of an accessible constructor.
                if(p[3].equals("<init>") && !ats.contains(rule))ats.add(rule);
                boolean method=p[1].equals("method");
                String value=p[3].equals("<init>")?p[3]:atNames.get(p[2]+" "+p[3]+(method?p[4]:""));
                if(value==null)throw new IOException("Missing member: "+line);
                rule+=" "+value+(method?descriptor(p[4],namedToSrg):"");
            }
            ats.add(rule);
        }
        Files.createDirectories(destination.getParent());
        Files.write(destination,ats);
    }
    void remap(Path input,Path output,boolean reverse,Path[] classpath)throws Exception{
        Files.createDirectories(output.getParent());
        Files.deleteIfExists(output);
        var builder=TinyRemapper.newRemapper().withMappings(names(reverse)).threads(4).skipLocalVariableMapping(true);
        if(!reverse)builder.extension(new MixinExtension());
        var remapper=builder.build();
        try(var consumer=new OutputConsumerPath.Builder(output).build()){
            if(classpath.length!=0)remapper.readClassPath(classpath);
            remapper.readInputs(input);
            remapper.apply(consumer);
        }finally{remapper.finish();}
    }
    public static void main(String[] args)throws Exception{
        var map=new ForgeMappings(Path.of(args[1]),Path.of(args[2]));
        boolean reverse=args[0].equals("api");
        Path[] cp=Arrays.stream(args).skip(7).map(Path::of).toArray(Path[]::new);
        map.remap(Path.of(args[3]),Path.of(args[4]),reverse,cp);
        if(!reverse)map.access(Path.of(args[5]),Path.of(args[6]));
    }
}
