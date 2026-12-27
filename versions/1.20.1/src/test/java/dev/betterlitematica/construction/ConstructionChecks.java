package dev.betterlitematica.construction;

import dev.betterlitematica.core.*;
import dev.betterlitematica.team.CrewBoard;
import dev.betterlitematica.team.PlacementIntents;
import dev.betterlitematica.runtime.VerificationLedger;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Executes in a fresh JVM with no world, display, or test framework required. */
public final class ConstructionChecks {
    private static int assertions;
    private static void check(boolean pass,String what){
        if(!pass)throw new AssertionError(what);
        assertions++;
    }
    private static void reject(Runnable action) {
        try{action.run();throw new AssertionError("Expected invalid input to fail");}
        catch(IllegalArgumentException expected){assertions++;}
    }
    public static void main(String[] args)throws Exception{
        transforms();zones();tiles();queue();exchange();hotbarAndPlacements();materials();locate();crew();projection();coverage();
        System.out.println("Construction checks passed: "+assertions);
    }
    static Placement placement(PlacementTransform t){
        return new Placement(UUID.randomUUID(),"sample","sample.litematic",t,true,false);
    }
    static void transforms(){
        var random=new Random(61017);
        for(int i=-4;i<=4;i++)for(int mirror=0;mirror<4;mirror++){
            var t=new PlacementTransform(new Vec3i(-159,17,-51),i,(mirror&1)!=0,(mirror&2)!=0);
            for(int j=0;j<100;j++){
                var p=new Vec3i(random.nextInt(1000)-500,j-50,random.nextInt(1000)-500);
                check(t.inverse(t.apply(p)).equals(p),"rotation/mirror round trip");
                check(t.compose(t).apply(p).equals(t.apply(t.apply(p))),"composed transform");
            }
        }
    }
    static void zones(){
        var box=new PlacementBounds(new Vec3i(-23,-18,-30),new Vec3i(9,19,-2));
        for(var axis:LayerRange.Axis.values())for(int n=1;n<=WorkZones.MAX;n++){
            var z=new WorkZones(box,axis,n);
            int end=WorkZones.coord(box.min(),axis)-1;
            for(int i=0;i<n;i++){
                var strip=z.strip(i);
                check(strip.min()==end+1,"no gaps");
                for(int k=strip.min();k<=strip.max();k++){
                    var p=switch(axis){
                        case X -> new Vec3i(k,-5,-7);
                        case Y -> new Vec3i(-9,k,-7);
                        case Z -> new Vec3i(-9,-5,k);
                    };
                    check(z.zone(p)==i,"unique ownership");
                }
                end=strip.max();
            }
            check(end==WorkZones.coord(box.max(),axis),"last zone reaches max");
            check(z.zone(new Vec3i(10,0,0))==-1,"outside");
        }
        var t=new PlacementTransform(Vec3i.ZERO,1,true,false);
        var p=placement(t);
        var m=new BlueprintMetadata("s",1,"a".repeat(64),List.of(BlockStateSpec.AIR),
            List.of(new Region("r",Vec3i.ZERO,new Vec3i(12,1,1))),List.of());
        String hash=WorkZones.fingerprint(p,m,"overworld");
        check(hash.equals(WorkZones.fingerprint(placement(t).named("other"),m,"overworld")),"local IDs do not enter shared codes");
        var z=new WorkZones(box,LayerRange.Axis.X,4);
        check(WorkZones.parse(z.code(hash),hash,box).equals(z),"shared plan round trip");
        reject(()->WorkZones.parse(z.code(hash),WorkZones.fingerprint(p,m,"nether"),box));
        reject(()->WorkZones.parse(z.code(hash),WorkZones.fingerprint(placement(new PlacementTransform(Vec3i.ZERO,2,true,false)),m,"overworld"),box));
        reject(()->WorkZones.parse(z.code(hash)+"-9",hash,box));
        reject(()->WorkZones.parse(z.code(hash).replace("-4","-17"),hash,box));
        reject(()->new WorkZones(new PlacementBounds(Vec3i.ZERO,Vec3i.ZERO),LayerRange.Axis.X,2));
        var max=new WorkZones(new PlacementBounds(new Vec3i(Integer.MIN_VALUE,0,0),new Vec3i(Integer.MAX_VALUE,0,0)),LayerRange.Axis.X,16);
        check(max.strip(15).max()==Integer.MAX_VALUE && max.zone(Vec3i.ZERO)==8,"zone boundary overflow");
    }
    static void tiles(){
        var a=new Region("a",new Vec3i(-31,-3,-8),new Vec3i(34,4,42));
        var b=new Region("b",new Vec3i(-11,-2,-9),new Vec3i(27,9,17));
        for (var axis:LayerRange.Axis.values()) for(int i=0;i<4;i++){
            var layout=new PlacementLayout(placement(new PlacementTransform(new Vec3i(-7,1,7),i,true,false)),List.of(a,b));
            var layer=new LayerRange(axis,-9,25);
            var cursor=new WorkTiles(layout,layer);
            var cells=new HashSet<Vec3i>();
            int polls=0;
            while(!cursor.finished()){
                check(++polls<1000,"cursor termination");
                var t=cursor.poll(Vec3i.ZERO,1);if(t==null)continue;
                check(WorkTiles.key(t.min()).equals(WorkTiles.key(t.max())),"aligned tile");
                for(int x=t.min().x();x<=t.max().x();x++)for(int y=t.min().y();y<=t.max().y();y++)for(int z=t.min().z();z<=t.max().z();z++){
                    var p=new Vec3i(x,y,z);check(layer.contains(p)&&cells.add(p),"unique clipped world position");
                }
            }
            for(int r=0;r<2;r++){
                var part=layout.part(r);var bounds=part.bounds();
                for(int x=bounds.min().x();x<=bounds.max().x();x++)for(int y=bounds.min().y();y<=bounds.max().y();y++)for(int z=bounds.min().z();z<=bounds.max().z();z++){
                    var p=new Vec3i(x,y,z);check(!layer.contains(p)||cells.contains(p),"all subregions covered");
                }
            }
        }
        var distant=List.of(new Region("l",new Vec3i(-20000000,0,0),new Vec3i(1,1,1)),new Region("r",new Vec3i(20000000,0,0),new Vec3i(1,1,1)));
        var cursor=new WorkTiles(new PlacementLayout(placement(new PlacementTransform(Vec3i.ZERO,0,false,false)),distant),LayerRange.ALL);
        int tiles=0,polls=0;
        while(!cursor.finished()){check(++polls<150,"prune sparse voids");if(cursor.poll(Vec3i.ZERO,1)!=null)tiles++;}
        check(tiles==2,"sparse count");
    }
    static void hotbarAndPlacements(){
        var a=new HandAllowance<Object>();
        Object red=new Object(),blue=new Object();
        a.spent(2,red,64,63,8);
        check(a.available(2,red,64,9)==63,"old inventory update cannot resurrect a spent unit");
        check(a.available(2,red,42,9)==42,"lower displayed count is respected");
        check(a.available(2,blue,64,9)==64,"a different material has a different allowance");
        for(int i=0;i<63;i++)a.spent(2,red,64,63,9);
        check(a.available(2,red,64,9)==0,"empty stack remains exhausted");
        check(a.available(3,red,36,9)==36,"second stack is independent");
        check(a.reused(2,red)&&!a.reused(2,blue)&&!a.reused(1,red),"refilling a previous material needs a source receipt");
        check(a.available(2,red,36,33)==36&&a.reused(2,red),"source receipt outlives a short count limit");
        check(!a.reused(-1,red)&&!a.reused(9,red)&&!a.reused(2,null),"ignore invalid refill slots");
        a.replaced(2);
        check(!a.reused(2,red),"replacement clears spent material");
        check(a.available(2,red,10,9)==10,"confirmed replacement starts fresh");
        a.spent(2,red,2,1,10);
        check(a.available(2,red,3,31)==3,"reconciliation never blocks forever");
        var f=new PlacementIntents();
        f.offer(2,61,15,100);f.offer(3,62,16,101);f.offer(2,73,99,103);
        check(f.take(99,101)==null,"unrelated manual use is not intercepted");
        var hint=f.take(2,104);
        check(PlacementIntents.matches(hint,61,15),"intended placement");
        check(!PlacementIntents.matches(hint,62,15),"do not redirect into an adjacent block");
        check(!PlacementIntents.matches(hint,61,99),"wrong material is rejected");
        check(f.take(2,105)==null,"intent is consumed once");
        check(f.take(3,11_000_000_000L)==null,"an abandoned intent expires");
        for(int i=1;i<=513;i++)f.offer(i,5,7,i);
        check(f.take(1,600)==null&&f.take(513,600)!=null,"per-player memory stays bounded");
        var fast=new PrinterPacing();
        fast.begin(10,0,0,0,1,1);
        for(int i=0;i<4096;i++)fast.dispatched(i,false);
        check(fast.canRun(false)&&!fast.cooling(0),"zero settings impose no artificial ceiling");
    }


    static void exchange(){
        var first=new Object();var other=new Object();
        var slots=new ConfirmedHotbar<Object>();
        slots.begin(3);
        slots.include(3,first,64);
        slots.include(1,first,2);
        slots.include(5,other,40);
        check(!slots.allows(3,first,64),"pending destination stays locked even with the same item");
        check(!slots.allows(2,first,64),"unconfirmed inventory is not supply");
        check(slots.allows(1,first,2),"other ready material is available");
        slots.spent(1);
        check(slots.allows(1,first,64),"one unit remains");
        slots.spent(1);
        check(!slots.allows(1,first,64),"late count cannot mint stock");
        check(!slots.allows(5,first,40)&&!slots.allows(5,other,40),"changed stack is no longer trusted");
        slots.begin(0);
        slots.include(8,other,10);
        check(slots.allows(8,other,1),"lower received amount is authoritative");
        slots.spent(8);
        check(!slots.allows(8,other,10),"cannot spend an old larger amount");
        slots.include(7,first,4);
        slots.clear();
        check(!slots.allows(7,first,4),"cancel discards permission");
        reject(()->slots.begin(9));
        var q=new WorkOrder(8);
        var basic=WorkOrder.Phase.FOUNDATION;var attached=WorkOrder.Phase.ATTACHED;
        var a=new PrinterQueue.Job(1,3,13,0,PrinterQueue.Kind.PLACE);
        var b=new PrinterQueue.Job(1,4,13,0,PrinterQueue.Kind.PLACE);
        var c=new PrinterQueue.Job(1,5,15,0,PrinterQueue.Kind.PLACE);
        var d=new PrinterQueue.Job(1,6,10,0,PrinterQueue.Kind.PLACE);
        q.offer(a,13,basic);q.offer(b,13,basic);q.offer(c,15,basic);q.offer(d,10,attached);
        check(q.pollBatch(13,m->true)==a,"begin a material batch");
        check(q.pollExact(basic,481,k->true)==null&&q.size()==3,"missing material never falls through");
        check(q.pollExact(attached,10,k->true)==null&&q.size()==3,"do not cross the active phase");
        check(q.pollExact(basic,15,k->false)==null&&q.size()==3,"ineligible jobs stay queued");
        check(q.pollExact(basic,15,k->true)==c&&q.size()==2,"switch to the exact ready slot");
        check(q.pollBatch(15,k->true)==b&&q.pollBatch(15,k->true)==d,"interrupted jobs remain");
        check(q.size()==0&&q.remaining()==8,"queue accounting intact");
        var f=new PlacementReceipts();
        f.sent(14,721,2);f.sent(18,722,3);f.sent(14,723,4);
        f.acknowledged(721,5);
        check(f.waiting(14,5)&&f.waiting(18,5)&&!f.waiting(16,5),"a stale ack does not unlock a new use");
        f.acknowledged(722,6);
        check(!f.waiting(18,7)&&f.waiting(14,7),"cumulative server ack clears only its prefix");
        f.acknowledged(723,8);check(f.empty(),"new use acknowledged");
        f.sent(14,724,11);check(!f.waiting(14,3_000_000_011L)&&f.empty(),"lost response has a bounded lifetime");
        f.sent(99,725,12);f.clear();check(f.empty(),"world changes discard old positions");
    }


    static void queue(){
        var q=new WorkOrder(4);
        for(int i=3;i>=0;i--){
            var job=new PrinterQueue.Job(1,i,12,0,PrinterQueue.Kind.PLACE);
            check(q.offer(job,i,WorkOrder.Phase.values()[i]),"accepted");
            check(!q.offer(job,i,WorkOrder.Phase.values()[i]),"deduplicate");
        }
        check(q.remaining()==0 && q.snapshot(3,1).size()==1,"bounded snapshot");
        for(int i=0;i<4;i++)check(q.pollBatch(3,k->true).position()==i,"foundation first");
        check(q.pollBatch(0,k->false)==null,"exhausted");
        q.offer(new PrinterQueue.Job(2,34,7,0,PrinterQueue.Kind.PLACE),9,WorkOrder.Phase.FINISH);
        q.clear();check(q.size()==0&&q.remaining()==4,"epoch reset");
        var p=new PrinterPacing();p.begin(10,2,1,3,1,1);p.dispatched(7,false);
        check(!p.canRun(false)&&p.cooling(7),"pacing active");
        p.begin(12,2,1,3,1,1);check(p.canRun(false)&&p.cooling(7),"batch cooldown independent");
        p.begin(13,2,1,3,1,1);check(!p.cooling(7),"retry");
    }
    static void materials(){
        var first=new SupplyList<String>();var second=new SupplyList<String>();var all=new SupplyList<String>();
        first.add("stone",140);second.add("stone",19);second.add("bucket",3);
        all.merge(first,1);all.merge(second,1);
        var missing=all.rows(k->k.equals("stone")?26:1,k->k.equals("stone")?64:1,true);
        check(missing.get(0).missing()==133 && missing.get(0).slots()==3,"subtract inventory once across tiles");
        check(missing.get(1).slots()==2,"nonstackable items");
        check(all.rows(k->Long.MAX_VALUE,k->64,true).isEmpty(),"creative supply");
        all.merge(second,-1);
        check(all.counts().equals(Map.of("stone",140L)),"drop stale tile contribution");
        reject(()->first.add("stone",-141));
        var hist=StateHistogram.from(new long[]{0,9,0,1L<<35,2});
        var counts=new long[5];hist.addTo(counts);
        check(hist.total()==(1L<<35)+11 && counts[3]==1L<<35,"64-bit material totals");
    }
    static void projection(){
        var center=GuideProjection.place(0,0,4,400,222,-370,-194,370,154,1);
        check(!center.edge() && center.x()==0 && center.y()==0,"front center");
        var right=GuideProjection.place(2,0,1,400,222,-370,-194,370,154,-1);
        check(right.edge() && Math.abs(right.x()-370)<1e-6 && right.angle()==0,"right edge");
        var behind=GuideProjection.place(-.4,0,-1,400,222,-370,-194,370,154,1);
        check(behind.edge() && behind.x()<0,"no mirrored rear direction");
        var opposite=GuideProjection.place(0,0,-1,400,222,-370,-194,370,154,-1);
        check(opposite.edge() && opposite.x()<0,"stable turn at antipode");
        var up=GuideProjection.place(0,3,0,400,222,-370,-194,370,154,1);
        var down=GuideProjection.place(0,-3,0,400,222,-370,-194,370,154,1);
        check(up.edge() && Math.abs(up.y()+194)<1e-6 && Math.abs(down.y()-154)<1e-6,"overhead and below");
        check(GuideProjection.place(Double.NaN,0,1,400,222,-370,-194,370,154,1)==null,"invalid projection");
        var turn=GuideProjection.camera(-.001,.3,-1,360,200,-335,-170,335,155,1,Math.PI-.01,-.25,.95,1);
        check(turn.edge()&&turn.x()>330&&Math.abs(turn.y())<50,"directly behind prompts a horizontal turn");
        var overhead=GuideProjection.camera(0,.02,-1,360,200,-335,-170,335,155,1,0,-Math.PI,0,1);
        check(overhead.edge()&&overhead.y()<-169,"straight above through rear hemisphere");
        for(int n=0;n<360;n++)for(int sign=-1;sign<=1;sign++){
            double angle=n*Math.PI/180;
            var pin=GuideProjection.place(Math.cos(angle)*2,Math.sin(angle)*2,sign,500,220,-460,-196,460,125,1);
            check(pin!=null && pin.edge()&&Math.abs(pin.x())<460.001&&pin.y()>=-196.001&&pin.y()<=125.001,"pin stays on screen");
        }
    }
    static void coverage(){
        var anchor=new Vec3i(-124,77,17);
        var random=new Random(31415);
        var targets=new LinkedHashSet<Vec3i>();
        targets.add(anchor);
        for(int i=0;i<200;i++)targets.add(anchor.add(new Vec3i(random.nextInt(17)-8,random.nextInt(17)-8,random.nextInt(17)-8)));
        for(var shape:PrinterRange.Shape.values())for(double reach:new double[]{1.5,4.5,5}){
            double height=1.62;
            var score=new StandCoverage(anchor,reach,height,shape);
            targets.forEach(p->score.add(p.x(),p.y(),p.z()));
            score.seal();
            check(score.size()>0,"at least one reachable stance");
            for(int i=0;i<score.size();i++){
                var feet=score.feet(i);
                int expected=0;
                var rounded=feet.add(new Vec3i(1,2,1));
                for(var p:targets){
                    double x=feet.x()+.5,y=feet.y()+height,z=feet.z()+.5;
                    double dx=Math.max(0,Math.max(p.x()-x,x-(p.x()+1)));
                    double dy=Math.max(0,Math.max(p.y()-y,y-(p.y()+1)));
                    double dz=Math.max(0,Math.max(p.z()-z,z-(p.z()+1)));
                    if(dx*dx+dy*dy+dz*dz<=reach*reach && (shape==PrinterRange.Shape.SPHERE ||
                        PrinterRange.contains(p,rounded,reach,shape))) expected++;
                }
                check(expected>0 && expected==score.count(i),"coverage agrees with direct world distance and shape");
            }
        }
    }
    static void crew(){
        var board=new CrewBoard();
        var a=UUID.randomUUID();var b=UUID.randomUUID();
        var p=new CrewBoard.Progress(1,42,3,true);
        String key="f".repeat(24);
        var first=new CrewBoard.Request(UUID.randomUUID(),key,0,2,0,p);
        var second=new CrewBoard.Request(UUID.randomUUID(),key,0,2,1,p);
        var conflict=new CrewBoard.Request(UUID.randomUUID(),key,1,2,1,p);
        check(board.join(a,"A","overworld",first,0).status()==CrewBoard.Status.OK,"first claim");
        check(board.join(b,"B","overworld",first,1).status()==CrewBoard.Status.TAKEN,"same zone denied");
        check(board.join(b,"B","overworld",conflict,2).status()==CrewBoard.Status.DIFFERENT,"mismatched axis");
        check(board.join(b,"B","overworld",second,3).members().size()==2,"live roster");
        board.release(a,second.session());
        check(board.join(b,"B","overworld",first,4).status()==CrewBoard.Status.TAKEN,"old release cannot free new session");
        board.release(a,first.session());
        check(board.join(b,"B","overworld",first,5).status()==CrewBoard.Status.OK,"released zone");
        check(board.join(a,"A","nether",first,6).members().size()==1,"separate dimensions");
        check(board.join(a,"A","overworld",first,CrewBoard.LEASE+6).status()==CrewBoard.Status.OK,"expired lease");
        board.disconnect(a);
        check(board.join(b,"B","overworld",first,CrewBoard.LEASE+7).status()==CrewBoard.Status.OK,"disconnect frees zone");
        board.clear();
        var bids=java.util.stream.LongStream.range(0,CrewBoard.BATCH).boxed().toList();
        var autoA=new CrewBoard.Request(UUID.randomUUID(),key,0,1,0,p,7,bids);
        var autoB=new CrewBoard.Request(UUID.randomUUID(),key,2,1,0,p,8,bids);
        check(board.join(a,"A","world",autoA,0).grants().equals(bids),"solo can build entire plan");
        var overlap=board.join(b,"B","world",autoB,1);
        check(overlap.status()==CrewBoard.Status.OK && overlap.grants().isEmpty() && overlap.members().size()==2,"shared plan excludes duplicate work");
        check(board.join(b,"B","other",autoB,2).grants().equals(bids),"dimension scoped");
        board.join(b,"B","world",autoB,3);
        var partial=board.join(a,"A","world",autoA,4);
        check(partial.grants().size()==CrewBoard.BATCH/2,"balance shared batch");
        var takeover=board.join(b,"B","world",autoB,CrewBoard.HOLD+1);
        check(takeover.grants().size()==CrewBoard.BATCH/2 && java.util.Collections.disjoint(takeover.grants(),partial.grants()),"take over expired work only");
        check(board.join(b,"B","world",autoB,3*CrewBoard.HOLD).grants().equals(bids),"paused player no longer blocks work");
        reject(()->new CrewBoard.Request(UUID.randomUUID(),key,0,1,0,p,1,java.util.Collections.nCopies(97,1L)));
        board.clear();
        var shortOnSupplies=new CrewBoard.Request(UUID.randomUUID(),key,1,1,0,p,0,42,bids);
        board.join(a,"A","world",autoA,0);
        check(board.join(b,"B","world",shortOnSupplies,1).grants().isEmpty(),"yield to stocked teammate");
        board.join(b,"B","world",shortOnSupplies,CrewBoard.HOLD-1);
        check(board.join(a,"A","world",autoA,CrewBoard.HOLD+1).grants().size()==bids.size(),"stocked player can take every shared target");
        reject(()->new CrewBoard.Request(UUID.randomUUID(),key,1,1,0,p,2,55,List.of(1L)));
        reject(()->new CrewBoard.Progress(43,42,0,true));
        reject(()->new CrewBoard.Progress(-1,0,0,true));
        reject(()->new CrewBoard.Request(UUID.randomUUID(),key,0,2,2,p));
    }
    static void locate()throws Exception{
        var key=new VerificationReport.Key(Comparison.WRONG_BLOCK,"stone","water");
        var builder=new VerificationSection.Builder();
        for(int i=0;i<4095;i++)builder.add(new Vec3i(i,1,2),Comparison.MISSING,"glass","air");
        var p=new Vec3i(-9,5,3);builder.add(p,key.type(),key.expected(),key.actual());
        var ledger=new VerificationLedger();
        try {
            var id=new SectionKey(0,0,0,0);
            ledger.replace(id,builder.build()).get(5,TimeUnit.SECONDS);
            var other=new VerificationSection.Builder();
            other.add(Vec3i.ZERO,key.type(),key.expected(),key.actual());
            ledger.replace(new SectionKey(0,1,0,0),other.build()).get(5,TimeUnit.SECONDS);
            check(ledger.nearest(key,Vec3i.ZERO,Set.of()).get(5,TimeUnit.SECONDS).orElseThrow().equals(Vec3i.ZERO),"nearest error");
            check(ledger.nearest(key,Vec3i.ZERO,Set.of(Vec3i.ZERO)).get(5,TimeUnit.SECONDS).orElseThrow().equals(p),"skip previous, full positions");
            ledger.replace(id,VerificationSection.EMPTY).get(5,TimeUnit.SECONDS);
            check(ledger.nearest(key,Vec3i.ZERO,Set.of(Vec3i.ZERO)).get(5,TimeUnit.SECONDS).isEmpty(),"resolved errors disappear");
        }finally{ledger.close();ledger.closedFuture().get(5,TimeUnit.SECONDS);}
    }
}
