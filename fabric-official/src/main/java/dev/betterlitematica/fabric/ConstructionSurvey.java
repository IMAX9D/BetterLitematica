package dev.betterlitematica.fabric;
import net.minecraft.world.level.block.state.BlockState;

import dev.betterlitematica.construction.*;
import dev.betterlitematica.core.*;
import net.minecraft.world.level.block.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.item.Item;
import net.minecraft.core.BlockPos;
import java.util.*;
import static dev.betterlitematica.fabric.SurveyTotals.*;

/**
 * Main-thread only. One clipped world section at a time; changes replace the
 * contribution of a tile instead of inflating progress or the shopping list.
 */
final class ConstructionSurvey {
    private static final int MAX_TILES=131072, MAX_MATERIAL_ROWS=524288, MAX_DIRTY=4096;
    private final ProjectionRenderer1201 renderer;
    private final ClientLevel world;
    private final PlacementLayout layout;
    private final PlacementLayout.Source source;
    private WorkTiles cursor;
    private final ArrayDeque<PlacementBounds> staged=new ArrayDeque<>(24);
    private final LayerRange layer;
    private boolean finishing;
    boolean finishing(){return finishing;}
    void finishIfReady(){
        if(finishing || focus!=null || !current() || totals[zone].total==0 || totals[zone].matched!=totals[zone].total)return;
        // The clean-above pass inspects explicit air only in this player's strip.
        finishing=true;
        cursor=new WorkTiles(layout,layer);
    }
    private final WorkZones zones;
    private final PrinterSettings settings;
    private final MaterialStock stock;
    private final SurveyTotals[] totals;
    private final List<Entry> entries=new ArrayList<>();
    private final Map<Vec3i,Entry> index=new HashMap<>();
    private final Map<Long,List<Entry>> columns=new HashMap<>();
    private final LinkedHashSet<Entry> dirty=new LinkedHashSet<>();
    private final Map<BlockState,Boolean> unsupported=new HashMap<>(), filtered=new HashMap<>();
    private final Map<BlockState,List<BuildMaterials.Requirement>> fromAir=new HashMap<>();
    private Scan scan;
    private long stockRevision;
    private int materialRows, ticks, sweep=-1, sweepEnd, chooseIndex, zone;
    private boolean dirtyTurn;
    private String error="";
    private Issue focus;
    private Entry selected,best;
    private double bestScore;
    private Vec3i eye;
    private int skipUntil;
    private Entry skipped;

    private static final class Entry {
        final PlacementBounds box;
        final Vec3i key;
        Tile[] parts;
        boolean loaded;
        BitSet buildable;
        Entry(PlacementBounds box){this.box=box;this.key=WorkTiles.key(box.min());}
    }
    private static long column(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
    ConstructionSurvey(ProjectionRenderer1201 renderer,ClientLevel world,WorkZones zones,int zone,
                       LayerRange layer,PrinterSettings settings,MaterialStock stock) {
        this.renderer=renderer;
        this.world=world;
        this.layout=renderer.layout();this.layer=layer;
        this.zones=zones;
        this.zone=zone;
        this.settings=settings;
        this.stock=stock;stockRevision=stock.revision();
        cursor=new WorkTiles(layout,layer);
        totals=new SurveyTotals[zones.count()];
        Arrays.setAll(totals,i->new SurveyTotals());
        var palette=renderer.metadata().palette();
        source=new PlacementLayout.Source() {
            public int state(PlacementLayout.Part part,Vec3i local){return renderer.sampleRaw(part.section(local),part.cell(local));}
            public BlockStateSpec spec(int region,int state){return palette.get(state);}
        };
    }
    int tiles(){return entries.size();}
    boolean initialComplete(){return cursor.finished() && staged.isEmpty() && scan==null && error.isEmpty();}
    boolean current(){return initialComplete() && dirty.isEmpty() && sweep<0;}
    String error(){return error;}
    SurveyTotals totals(int i){return totals[i];}
    int zone(){return zone;}
    WorkZones zones(){return zones;}
    Issue focus(){return focus;}
    void focus(Issue issue){focus=issue;selected=best=skipped=null;chooseIndex=0;}
    void skip(){
        skipped=selected;skipUntil=ticks+200;
        selected=best=null;chooseIndex=0;
    }
    Tile nearest(){return selected==null?null:selected.parts[zone];}
    PlacementBounds nearestBounds(){return selected==null?null:selected.box;}
    Target target(){return candidate(selected);}
    private Target candidate(Entry entry) {
        if(entry==null || entry.parts==null) return null;
        var tile=entry.parts[zone];
        return tile==null?null:focus==null?tile.best():tile.candidate(focus);
    }
    void fillCoverage(Vec3i anchor,StandCoverage coverage) {
        int r=coverage.radius();
        for(int x=(anchor.x()-r)>>4;x<=(anchor.x()+r)>>4;x++)
            for(int y=(anchor.y()-r)>>4;y<=(anchor.y()+r)>>4;y++)
                for(int z=(anchor.z()-r)>>4;z<=(anchor.z()+r)>>4;z++){
                    Entry e=index.get(new Vec3i(x,y,z));
                    if(e==null || e.buildable==null || !WorldChunks.loaded(world,x,z))continue;
                    for(int i=e.buildable.nextSetBit(0);i>=0;i=e.buildable.nextSetBit(i+1))
                        coverage.add((x<<4)+(i&15),(y<<4)+(i>>8),(z<<4)+((i>>4)&15));
                }
        coverage.seal();
    }
    private void mark(Entry e) {
        if(e==null)return;
        if(dirty.size()<MAX_DIRTY)dirty.add(e);
        else if(sweep<0){sweep=0;sweepEnd=entries.size();}
    }
    void changed(BlockPos p) {
        if(entries.isEmpty()&&scan==null)return;
        int x=p.getX(),y=p.getY(),z=p.getZ();
        markAt(x,y,z);
        if((x&15)==0)markAt(x-1,y,z);if((x&15)==15)markAt(x+1,y,z);
        if((y&15)==0)markAt(x,y-1,z);if((y&15)==15)markAt(x,y+1,z);
        if((z&15)==0)markAt(x,y,z-1);if((z&15)==15)markAt(x,y,z+1);
    }
    private void markAt(int x,int y,int z){
        var key=new Vec3i(x>>4,y>>4,z>>4);
        if(scan!=null && scan.entry.key.equals(key)) scan.changed=true;
        mark(index.get(key));
    }
    void chunkChanged(int x,int z){
        var list=columns.get(column(x,z));
        if(list!=null) for(var e:list) mark(e);
        if(scan!=null && scan.entry.key.x()==x && scan.entry.key.z()==z)scan.changed=true;
    }
    private Entry pollDirty(){
        var it=dirty.iterator();
        if(it.hasNext()){var e=it.next();it.remove();return e;}
        return null;
    }
    // Warm the ordinary renderer cache, setValue no independent copy of decoded
    // sections. A single outstanding decode per tick is too slow for sparse files.
    private void stage(long deadline){
        int requests=0;
        while(staged.size()<24 && !cursor.finished() && requests<12 && System.nanoTime()<deadline){
            var box=cursor.poll(eye,64);
            if(box==null)return;
            staged.addLast(box);
            for(var part:layout.overlapping(box)){
                var a=part.local(high(box.min(),part.bounds().min()));
                var b=part.local(low(box.max(),part.bounds().max()));
                var lo=part.section(low(a,b));
                var hi=part.section(high(a,b));
                for(int x=lo.x();x<=hi.x();x++)for(int y=lo.y();y<=hi.y();y++)for(int z=lo.z();z<=hi.z();z++){
                    if(renderer.sampleRaw(new SectionKey(part.index(),x,y,z),0)<0 && ++requests>=12)return;
                }
            }
        }
    }
    private Entry next() {
        if((dirtyTurn=!dirtyTurn) && !dirty.isEmpty())return pollDirty();
        var box=staged.pollFirst();
        if(box==null)box=cursor.poll(eye,96);
        if(box==null)return pollDirty();
        if(finishing){
            var e=index.get(WorkTiles.key(box.min()));
            if(e!=null)return e;
        }
        return new Entry(box);
    }
    private void commit(Scan work) {
        Entry e=work.entry;
        if(e.parts==null) {
            if(work.empty && !finishing)return;
            if(entries.size()>=MAX_TILES)throw new Capacity();
            entries.add(e);index.put(e.key,e);
            columns.computeIfAbsent(column(e.key.x(),e.key.z()),k->new ArrayList<>()).add(e);
        }
        for(int i=0;i<totals.length;i++) {
            Tile old=e.parts==null?null:e.parts[i],now=work.parts[i];
            if(old!=null){totals[i].merge(old,-1);materialRows-=old.materials().size();}
            if(now!=null){totals[i].merge(now,1);materialRows+=now.materials().size();}
        }
        if(materialRows>MAX_MATERIAL_ROWS)throw new Capacity();
        e.parts=work.parts;e.loaded=work.loaded;e.buildable=work.buildable;
        if(work.changed || work.loaded!=WorldChunks.loaded(world,e.key.x(),e.key.z()))mark(e);
        if(e==selected && candidate(e)==null)selected=null;
        consider(e);
        if(selected==null && best!=null)selected=best;
    }
    private static final class Capacity extends RuntimeException {}
    private double score(Entry e) {
        var t=candidate(e);
        if(t==null)return Double.POSITIVE_INFINITY;
        double distance=WorkTiles.distance2(t.pos(),eye);
        // Keep nearby targets stable, but allow a reachable job to displace a stalled one.
        int rank=t.rank(stock);
        double penalty=rank>=20 ? 1e16*rank : rank*4;
        return distance+penalty-(e==selected?8:0);
    }
    private void consider(Entry e){
        if(e==skipped && ticks<skipUntil)return;
        double score=score(e);
        if(Double.isFinite(score) && (best==null || score<bestScore)){best=e;bestScore=score;}
    }
    private void choose(){
        int remaining=512;
        while(chooseIndex<entries.size() && remaining-->0)consider(entries.get(chooseIndex++));
        if(chooseIndex>=entries.size()){
            if(best!=null && candidate(best)!=null)selected=best;
            else if(selected==null && skipped!=null && candidate(skipped)!=null)selected=skipped;
            chooseIndex=0;best=null;
        }
    }
    void tick(Vec3i player) {
        if(!error.isEmpty())return;
        eye=player;ticks++;
        long until=System.nanoTime()+1_500_000L;
        try {
            if(sweep>=0){
                for(int n=0;n<32&&sweep<sweepEnd&&dirty.size()<MAX_DIRTY;n++)dirty.add(entries.get(sweep++));
                if(sweep>=sweepEnd)sweep=-1;
            }
            if(stockRevision!=stock.revision()){
                stockRevision=stock.revision();
                if(selected!=null)mark(selected);
                // Refresh the local work envelope, not the entire projection.
                var key=selected==null?WorkTiles.key(eye):selected.key;
                for(int dx=-1;dx<=1;dx++)for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++)
                    mark(index.get(new Vec3i(key.x()+dx,key.y()+dy,key.z()+dz)));
            }
            if(selected!=null && ticks%30==0)mark(selected);
            stage(until-1_100_000L);
            int budget=8192;
            while(budget>0 && System.nanoTime()<until){
                if(scan==null){
                    Entry e=next();if(e==null)break;
                    scan=new Scan(e);
                }
                int pass=scan.advance(Math.min(budget,64));
                budget-=pass;
                if(scan.done()){commit(scan);scan=null;}
                else if(pass==0)break;
            }
            choose();
        } catch(Capacity limit) {
            error="计划过大，请缩小分层范围后重试";
        } catch(RuntimeException failure) {
            error="预检失败，请重新加载投影";
            BetterLitematicaClient.LOGGER.error("Construction survey stopped",failure);
        }
    }
    private static Vec3i low(Vec3i a,Vec3i b){return new Vec3i(Math.min(a.x(),b.x()),Math.min(a.y(),b.y()),Math.min(a.z(),b.z()));}
    private static Vec3i high(Vec3i a,Vec3i b){return new Vec3i(Math.max(a.x(),b.x()),Math.max(a.y(),b.y()),Math.max(a.z(),b.z()));}

    private final class Scan {
        final Entry entry;
        final Tile[] parts=new Tile[zones.count()];
        final List<PlacementLayout.Part> overlaps;
        final boolean loaded;
        final Vec3i min;
        final int width,depth,volume;
        boolean changed,empty=true;
        BitSet buildable;
        PackedSection packed;
        Vec3i localMin,localMax,lowCorner,base;
        int localIndex,last;
        StateResolver1201 resolver;
        int relative;
        Scan(Entry e) {
            entry=e;
            overlaps=layout.overlapping(e.box);
            loaded=WorldChunks.loaded(world,e.key.x(),e.key.z());
            min=e.box.min();var max=e.box.max();
            if(!finishing && overlaps.size()==1){
                // Intersect in local space once. A world tile spans at most eight source sections.
                var part=overlaps.get(0);
                var a=part.local(high(min,part.bounds().min()));
                var b=part.local(low(max,part.bounds().max()));
                lowCorner=localMin=low(a,b);localMax=high(a,b);
                resolver=renderer.resolver(part.index());
            }
            width=max.x()-min.x()+1;depth=max.z()-min.z()+1;volume=width*depth*(max.y()-min.y()+1);
        }
        boolean done(){return relative==volume;}
        // Sparse sections skip empty bitset words. Dense, unaligned sections only
        // visit the intersecting rows. A pending decode resumes at the same cell.
        private int single(int budget) {
            var part=overlaps.get(0);
            int visited=0;
            while(visited<budget && !done()){
                if(packed==null){
                    var key=part.section(localMin);
                    packed=renderer.analysisSection(key);
                    if(packed==null)break;
                    base=part.region().sectionOrigin(key);
                    localIndex=part.cell(localMin);
                    var end=low(localMax,base.add(new Vec3i(15,15,15)));
                    last=part.cell(end);
                    visited++;
                }
                int i=packed.nextNonZero(localIndex);
                if(i>last){
                    packed=null;
                    int x=base.x()+16,y=base.y(),z=base.z();
                    if(x>localMax.x()){
                        x=lowCorner.x();z+=16;
                        if(z>localMax.z()){z=lowCorner.z();y+=16;}
                    }
                    if(y>localMax.y()){relative=volume;break;}
                    localMin=high(lowCorner,new Vec3i(x,y,z));
                    continue;
                }
                int x=base.x()+(i&15),z=base.z()+((i>>4)&15),y=base.y()+(i>>8);
                visited++;
                if(z<localMin.z()){
                    localIndex=(i&~255)+((localMin.z()-base.z())<<4);continue;
                }
                if(z>localMax.z()){localIndex=(i&~255)+256;continue;}
                if(x<localMin.x()){localIndex=(i&~15)+(localMin.x()-base.x());continue;}
                if(x>localMax.x()){localIndex=(i&~15)+16;continue;}
                localIndex=i+1;
                int state=packed.globalId(i);
                if(renderer.metadata().palette().get(state).name().equals("minecraft:structure_void"))continue;
                accept(part.transform().apply(new Vec3i(x,y,z)),resolver,state);
            }
            return visited;
        }
        private void accept(Vec3i at,StateResolver1201 resolver,int state){
            BlockState wanted=resolver.resolve(state);
            boolean unresolved=resolver.unresolved(state);
            if(!unresolved && wanted.isAir())return;
            int zone=zones.zone(at);
            empty=false;
            if(parts[zone]==null)parts[zone]=new Tile();
            inspect(parts[zone],at,wanted,unresolved,loaded);
        }
        int advance(int budget) {
            if(!finishing && overlaps.size()==1)return single(budget);
            int start=relative,end=Math.min(volume,start+budget);
            for(;relative<end;relative++){
                var at=new Vec3i(min.x()+relative%width,min.y()+relative/(width*depth),min.z()+relative/width%depth);
                var cell=layout.sample(overlaps,at,source);
                if(cell==null)continue;
                if(cell.unknown())break; // decode requested, never count pending data as air
                if(cell.state()==0){
                    if(finishing && loaded && zones.zone(at)==zone){
                        var pos=new BlockPos(at.x(),at.y(),at.z());
                        if(!world.isOutsideBuildHeight(pos) && world.getWorldBorder().isWithinBounds(pos)){
                            var actual=world.getBlockState(pos);
                            if(!actual.isAir()){
                                if(parts[zone]==null)parts[zone]=new Tile();
                                parts[zone].note(at,Issue.EXTRA,actual,List.of(),32,WorkTiles.distance2(eye,at));
                            }
                        }
                    }
                    continue;
                }
                accept(at,renderer.resolver(cell.part().index()),cell.state());
            }
            return relative-start;
        }
    }
    private void inspect(Tile tile, Vec3i at, BlockState wanted, boolean unresolved, boolean loaded) {
        var pos=new BlockPos(at.x(),at.y(),at.z());
        tile.total++;
        double d=WorkTiles.distance2(eye,at);
        Issue issue;
        Item missing=null;
        List<BuildMaterials.Requirement> needs=List.of();
        int rank=40;
        if(world.isOutsideBuildHeight(pos)) issue=Issue.HEIGHT;
        else if(!world.getWorldBorder().isWithinBounds(pos)) issue=Issue.BORDER;
        else if(unresolved) issue=Issue.UNRESOLVED;
        else if(!loaded){issue=Issue.UNKNOWN;rank=24;}
        else {
            BlockState current=world.getBlockState(pos);
            if(settings.waterToIce && !settings.autoBreakIce && !ConstructionRules.filtered(wanted,settings))
                wanted=PrinterIcePolicy.target(wanted,current,true);
            if(PrinterRules.constructionMatches(current,wanted)){tile.matched++;return;}
            if(filtered.computeIfAbsent(wanted,s->ConstructionRules.filtered(s,settings))) issue=Issue.FILTERED;
            else if(ConstructionRules.crosses(zones,at,wanted)){issue=Issue.CROSS;rank=35;}
            else if(ConstructionRules.secondary(wanted)){issue=Issue.LINKED;rank=34;}
            else if(unsupported.computeIfAbsent(wanted,ConstructionRules::unsupported))issue=Issue.UNSUPPORTED;
            else {
                boolean blocked=ConstructionRules.blocked(current,wanted,settings);
                needs=current.isAir()?fromAir.computeIfAbsent(wanted,s->ConstructionRules.needs(s,Blocks.AIR.defaultBlockState(),settings))
                    :ConstructionRules.needs(wanted,current,settings);
                for(var need:needs) {
                    tile.add(need.item(),need.count());
                    if(missing==null && stock.available(need.item())<need.count())missing=need.item();
                }
                if(blocked){issue=Issue.OCCUPIED;rank=26;}
                else if(!PrinterRules.adjustable(current,wanted,settings) && !ConstructionRules.supported(world,pos,wanted,settings)){
                    issue=Issue.SUPPORT;rank=28;
                } else {
                    issue=Issue.READY;
                    rank=missing!=null?20:ConstructionRules.phase(wanted).ordinal();
                }
            }
        }
        if(issue==Issue.READY && missing==null && zones.zone(at)==zone) {
            if(scan.buildable==null)scan.buildable=new BitSet();
            scan.buildable.set(PackedSection.index(at.x()&15,at.y()&15,at.z()&15));
        }
        tile.note(at,issue,wanted,needs,rank,d);
    }
}
