package dev.betterlitematica.construction;

import java.util.LinkedHashMap;

/** Pending block uses are distinct from item exchanges. Only the very same world cell is busy. */
public final class PlacementReceipts {
    private record Use(int sequence,long until) {}
    private static final int LIMIT=8192;
    private static final long MAX_AGE=3_000_000_000L;
    private final LinkedHashMap<Long,Use> inFlight=new LinkedHashMap<>();

    public void sent(long pos,int sequence,long now) {
        if(sequence<=0)return;
        inFlight.remove(pos);
        if(inFlight.size()==LIMIT)inFlight.remove(inFlight.keySet().iterator().next());
        inFlight.put(pos,new Use(sequence,now+MAX_AGE));
    }
    public boolean waiting(long pos,long now) {
        if(inFlight.isEmpty())return false;
        var entry=inFlight.get(pos);
        if(entry==null)return false;
        if(now-entry.until()<0)return true;
        inFlight.remove(pos);
        return false;
    }
    // The Java server acknowledges block uses cumulatively, in send order.
    public void acknowledged(int sequence,long now) {
        var it=inFlight.values().iterator();
        while(it.hasNext()){
            var u=it.next();
            if(now-u.until()<0&&sequence<u.sequence())break;
            it.remove();
        }
    }
    public boolean empty(){return inFlight.isEmpty();}
    public void clear(){inFlight.clear();}
}
