package dev.betterlitematica.fabric;

import dev.betterlitematica.core.Vec3i;
import dev.betterlitematica.construction.SupplyList;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.Item;
import java.util.*;

class SurveyTotals {
    enum Issue {
        READY("可施工"), SUPPORT("缺少支撑"), OCCUPIED("方块受阻"), HEIGHT("超出高度"), BORDER("超出边界"),
        UNSUPPORTED("无法放置"), FILTERED("已过滤"), UNKNOWN("等待区块"), LINKED("联动方块"), UNRESOLVED("方块未识别"), CROSS("跨区联动"), EXTRA("多余方块");
        final String label;
        Issue(String label){this.label=label;}
    }
    record Target(Vec3i pos, Issue issue, BlockState wanted, List<BuildMaterials.Requirement> needs,
                  int rank, double distance) {
        Item missing(MaterialStock stock){
            if(issue==Issue.READY)for(int i=0;i<needs.size();i++){
                var n=needs.get(i);
                if(stock.available(n.item())<n.count())return n.item();
            }
            return null;
        }
        int rank(MaterialStock stock){
            if(issue!=Issue.READY)return rank;
            if(missing(stock)!=null)return 20;
            return rank==20?ConstructionRules.phase(wanted).ordinal():rank;
        }
    }
    final long[] counters=new long[Issue.values().length];
    final SupplyList<Item> supplies=new SupplyList<>();
    long total,matched;
    long count(Issue issue){return counters[issue.ordinal()];}
    Map<Item,Long> materials(){return supplies.counts();}
    void add(Item item,long n){supplies.add(item,n);}
    void merge(SurveyTotals other,int sign) {
        total+=other.total*sign;
        matched+=other.matched*sign;
        for(int i=0;i<counters.length;i++) counters[i]+=other.counters[i]*sign;
        supplies.merge(other.supplies,sign);
    }

    static final class Tile extends SurveyTotals {
        private final Target[] targets=new Target[Issue.values().length];
        void note(Vec3i pos,Issue issue,BlockState wanted,List<BuildMaterials.Requirement> needs,int rank,double distance){
            int i=issue.ordinal();
            counters[i]++;
            Target old=targets[i];
            if(old==null || rank<old.rank() || rank==old.rank() && distance<old.distance())
                targets[i]=new Target(pos,issue,wanted,needs,rank,distance);
        }
        Target candidate(Issue issue){return targets[issue.ordinal()];}
        Target best() {
            Target best=null;
            for(Target it:targets) if(it!=null && (best==null || it.rank()<best.rank()
                || it.rank()==best.rank() && it.distance()<best.distance())) best=it;
            return best;
        }
    }
}
