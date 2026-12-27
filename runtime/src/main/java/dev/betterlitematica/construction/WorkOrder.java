package dev.betterlitematica.construction;

import dev.betterlitematica.core.*;
import java.util.*;
import java.util.function.IntPredicate;
import java.util.function.Predicate;

/** Priority between stages, original material batching within a stage. */
public final class WorkOrder {
    public enum Phase { FOUNDATION, ORIENTED, ATTACHED, FINISH }
    private final List<PrinterQueue> stages;
    private final int limit;
    private int size;
    private int preferred=-1,remainingInGroup;

    public WorkOrder(int limit) {
        this.limit=limit;
        stages=Arrays.stream(Phase.values()).map(p->new PrinterQueue(limit)).toList();
    }
    public boolean offer(PrinterQueue.Job job, int material, Phase phase) {
        if(size>=limit || !stages.get(phase.ordinal()).offer(job,material)) return false;
        size++;
        return true;
    }
    public PrinterQueue.Job pollBatch(int held, IntPredicate available) {
        for(var stage:stages) if(stage.size()>0) {
            if(remainingInGroup>0&&held==preferred&&available.test(held)&&!stage.snapshot(held,1).isEmpty()){
                remainingInGroup--;size--;
                return stage.pollBatch(held,k->k==held);
            }
            remainingInGroup=0;size--;
            return stage.pollBatch(held,available);
        }
        return null;
    }
    public void finishGroup(int material,Phase phase){
        preferred=material;
        remainingInGroup=stages.get(phase.ordinal()).snapshot(material,64).size();
    }
    public boolean needs(int material){
        for(var stage:stages)if(!stage.snapshot(material,1).isEmpty())return true;
        return false;
    }
    /** Peek in the active phase only. Never fall through to a later stage or a different material. */
    public PrinterQueue.Job head(Phase phase, int material) {
        for (int i=0;i<phase.ordinal();i++) if (stages.get(i).size()!=0) return null;
        var items=stages.get(phase.ordinal()).snapshot(material,1);
        return items.isEmpty()?null:items.get(0);
    }

    public PrinterQueue.Job pollExact(Phase phase,int material,Predicate<PrinterQueue.Job> eligible) {
        var first=head(phase,material);
        if (first==null || !eligible.test(first)) return null;
        // PrinterQueue.pollBatch normally falls back to an unavailable item when nothing matches.
        // The peek above is what makes the strict predicate safe, including mid-batch.
        var next=stages.get(phase.ordinal()).pollBatch(material,k->k==material);
        size--;
        return next;
    }

    public List<PrinterQueue.Job> snapshot(int material,int limit) {
        var result = new ArrayList<PrinterQueue.Job>();
        for (var q:stages) {
            if(result.size()==limit)break;
            result.addAll(q.snapshot(material,limit-result.size()));
        }
        return result;
    }
    public int size() {return size;}
    public int remaining() {return limit-size;}
    public void clear() {for(var q:stages) q.clear(); size=remainingInGroup=0;}
}
