package dev.betterlitematica.team;

import java.util.LinkedHashMap;

/** One connection's optional validation hints. They are never placement commands. */
public final class PlacementIntents {
    public record Intent(long target,int item,long expiry) {}
    private final LinkedHashMap<Integer,Intent> pending=new LinkedHashMap<>();
    private static final int LIMIT=512;
    private static final long LIFETIME=10_000_000_000L;

    public synchronized void offer(int sequence,long target,int item,long now){
        if(sequence<=0||item<=0||pending.containsKey(sequence))return;
        if(pending.size()>=LIMIT)pending.remove(pending.keySet().iterator().next());
        pending.put(sequence,new Intent(target,item,now+LIFETIME));
    }

    public synchronized Intent take(int sequence,long now){
        var hint=pending.remove(sequence);
        return hint!=null&&now-hint.expiry()<0?hint:null;
    }

    public static boolean matches(Intent intent,long resolved,int held){
        return intent.target()==resolved&&intent.item()==held;
    }
}
