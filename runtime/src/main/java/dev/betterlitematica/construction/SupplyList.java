package dev.betterlitematica.construction;

import java.util.*;
import java.util.function.*;

/** World-independent accounting for regional supplies. A rescan replaces, never accumulates, stale demand. */
public final class SupplyList<T> {
    public record Row<T>(T item,long required,long available,long missing,int stackSize) {
        public long slots(){return missing==0?0:1+(missing-1)/stackSize;}
    }
    private final Map<T,Long> counts=new LinkedHashMap<>();
    public Map<T,Long> counts(){return Collections.unmodifiableMap(counts);}
    public void add(T item,long units){
        Objects.requireNonNull(item);
        if(units==0)return;
        long result=Math.addExact(counts.getOrDefault(item,0L),units);
        if(result<0)throw new IllegalArgumentException("材料计数不可为负");
        if(result==0)counts.remove(item);
        else counts.put(item,result);
    }
    public void merge(SupplyList<T> other,int sign){
        if(sign!=1 && sign!=-1)throw new IllegalArgumentException("无效合并方式");
        other.counts.forEach((item,n)->add(item,n*sign));
    }
    public List<Row<T>> rows(ToLongFunction<T> stock,ToIntFunction<T> stackSize,boolean missingOnly){
        var rows=new ArrayList<Row<T>>();
        counts.forEach((item,n)->{
            long available=Math.max(0,stock.applyAsLong(item));
            long missing=Math.max(0,n-available);
            if(missing>0 || !missingOnly)rows.add(new Row<>(item,n,available,missing,Math.max(1,stackSize.applyAsInt(item))));
        });
        return rows;
    }
}
