package dev.betterlitematica.fabric;

import dev.betterlitematica.core.PrinterQueue.Job;
import dev.betterlitematica.team.CrewBoard;
import java.util.*;
import java.util.function.Consumer;

/** Client thread only. A reply authorizes local jobs, never creates one. */
final class CrewWork {
    private final Map<Long,Job> pending=new LinkedHashMap<>();
    private final Map<Long,Long> until=new HashMap<>();
    private final Map<Long,List<Long>> sent=new LinkedHashMap<>();
    private final Set<Long> supplied=new HashSet<>();
    private long last;
    int ready;
    void clear(){pending.clear();supplied.clear();ready=0;until.clear();sent.clear();last=0;}
    boolean waiting(){return !pending.isEmpty();}
    boolean owns(long pos){
        Long expiry=until.get(pos);
        return expiry!=null && System.nanoTime()-expiry<0;
    }
    boolean offer(Job job,boolean hasMaterial){
        if(owns(job.position()))return true;
        if(pending.size()<CrewBoard.BATCH*4 || pending.containsKey(job.position())){
            pending.put(job.position(),job);
            if(hasMaterial)supplied.add(job.position());else supplied.remove(job.position());
        }
        return false;
    }
    List<Long> request(long stamp){
        until.values().removeIf(end->stamp-end>=0);
        sent.keySet().removeIf(start->stamp-start>=CrewBoard.HOLD);
        var batch=new ArrayList<Long>(CrewBoard.BATCH);
        for(long pos:pending.keySet()){
            if(supplied.contains(pos))batch.add(pos);
            if(batch.size()==CrewBoard.BATCH)break;
        }
        ready=batch.size();
        if(ready<CrewBoard.BATCH)for(long pos:pending.keySet()){
            if(!supplied.contains(pos))batch.add(pos);
            if(batch.size()==CrewBoard.BATCH)break;
        }
        if(!batch.isEmpty())sent.put(stamp,batch);
        return batch;
    }
    void accept(CrewBoard.Reply reply,long now){
        long stamp=reply.stamp();
        var batch=sent.remove(stamp);
        // Count latency against our lease, so late packets never extend ownership.
        if(batch==null || last!=0&&stamp-last<=0 || now-stamp>=CrewBoard.HOLD-150_000_000L)return;
        last=stamp;
        var allowed=new HashSet<>(reply.grants());
        for(long pos:batch){
            if(allowed.contains(pos))until.put(pos,stamp+CrewBoard.HOLD-150_000_000L);
            else {pending.remove(pos);supplied.remove(pos);} // rediscover on a later scan; let other jobs through
        }
    }
    void drain(Consumer<Job> enqueue){
        for(var it=pending.values().iterator();it.hasNext();){
            var job=it.next();
            if(owns(job.position())){it.remove();supplied.remove(job.position());enqueue.accept(job);}
        }
    }
}
