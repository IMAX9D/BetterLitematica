package dev.betterlitematica.construction;

import java.util.Arrays;

/** Spend only the independent, confirmed supplies present at the start of one exchange. */
public final class ConfirmedHotbar<T> {
    private final Object[] items=new Object[9];
    private final int[] remaining=new int[9];
    private int destination=-1;

    public void begin(int destination) {
        if(destination<0||destination>=9)throw new IllegalArgumentException("Invalid hotbar slot");
        clear();
        this.destination=destination;
    }
    public void clear() {
        destination=-1;
        Arrays.fill(items,null);
        Arrays.fill(remaining,0);
    }
    public void include(int index,T item,int count) {
        if(destination>=0&&index>=0&&index<9&&index!=destination&&item!=null&&count>0){
            items[index]=item;
            remaining[index]=count;
        }
    }
    public boolean allows(int index,T item,int confirmedCount) {
        if(destination<0||index<0||index>=9||index==destination||remaining[index]<=0)return false;
        // A later snapshot may reduce this allowance. It cannot create new credit.
        if(items[index]!=item||confirmedCount<=0)remaining[index]=0;
        else remaining[index]=Math.min(remaining[index],confirmedCount);
        return remaining[index]>0;
    }
    public void spent(int index) {
        if(index>=0&&index<9&&remaining[index]>0)remaining[index]--;
    }
}
