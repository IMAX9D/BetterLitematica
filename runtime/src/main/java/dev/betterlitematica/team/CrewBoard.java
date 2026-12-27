package dev.betterlitematica.team;

import java.util.*;

/** Ephemeral reservations, updated only on the server thread. A single zone denotes a shared, dynamically scheduled project. */
public final class CrewBoard {
    public static final int MAX=16;
    public static final long LEASE=12_000_000_000L;
    public static final int BATCH=96;
    public static final long HOLD=1_200_000_000L;
    public enum Status { OK, TAKEN, DIFFERENT, FULL }
    // Only positions requested by this client may be returned to it.
    private record Ticket(UUID owner,long since,long until) {}
    private record Site(String dimension,String project) {}
    private final Map<Site,Map<Long,Ticket>> work=new HashMap<>();
    public record Progress(long matched,long total,long unknown,boolean scanned) {
        public Progress {
            if(total<0 || total>(1L<<44) || matched<0 || matched>total || unknown<0 || unknown>total-matched)
                throw new IllegalArgumentException("进度无效");
        }
    }
    public record Member(String player,int zone,Progress progress) {}
    public record Reply(Status status,List<Member> members,long stamp,List<Long> grants) {
        public Reply(Status status,List<Member> members){this(status,members,0,List.of());}
    }
    public record Request(UUID session,String project,int axis,int count,int zone,Progress progress,int ready,long stamp,List<Long> bids) {
        public Request(UUID session,String project,int axis,int count,int zone,Progress progress,long stamp,List<Long> bids){
            this(session,project,axis,count,zone,progress,bids.size(),stamp,bids);
        }
        public Request(UUID session,String project,int axis,int count,int zone,Progress progress){
            this(session,project,axis,count,zone,progress,0,List.of());
        }
        public Request {
            bids=List.copyOf(bids);
            if(ready<0 || ready>bids.size() || bids.size()>BATCH || count!=1&&!bids.isEmpty())throw new IllegalArgumentException("任务过多");
            Objects.requireNonNull(session);Objects.requireNonNull(progress);
            if(project.length()!=24 || !project.matches("[a-f0-9]{24}") || axis<0 || axis>2
                || count<1 || count>MAX || zone<0 || zone>=count) throw new IllegalArgumentException("分区无效");
        }
    }
    private record Lease(String name,String dimension,Request request,long updated) {}
    private final Map<UUID,Lease> leases=new HashMap<>();

    public void disconnect(UUID player){leases.remove(player);}
    public void release(UUID player,UUID session){
        var old=leases.get(player);
        if(old!=null && old.request().session().equals(session))disconnect(player);
    }
    public void clear(){leases.clear();work.clear();}
    public Reply join(UUID player,String name,String dimension,Request request,long now) {
        leases.values().removeIf(value->now-value.updated()>=LEASE);
        work.values().removeIf(map->{
            map.values().removeIf(t->now-t.until()>=0);
            return map.isEmpty();
        });
        var members=new ArrayList<Member>();
        var peers=new ArrayList<Request>();
        Status status=Status.OK;
        for(var entry:leases.entrySet()){
            if(player.equals(entry.getKey()))continue;
            var other=entry.getValue();
            var r=other.request();
            if(!r.project().equals(request.project()) || !other.dimension().equals(dimension))continue;
            if(r.count()!=request.count() || r.count()>1 && r.axis()!=request.axis())return new Reply(Status.DIFFERENT,List.of());
            if(r.count()>1 && r.zone()==request.zone())status=Status.TAKEN;
            if(!r.bids().isEmpty() && now-other.updated()<HOLD)peers.add(r);
            members.add(new Member(other.name(),r.zone(),r.progress()));
        }
        if(members.size()>=MAX)return new Reply(Status.FULL,List.of());
        var previous=leases.get(player);
        boolean firstBatch=previous==null || !previous.request().session().equals(request.session()) || previous.request().bids().isEmpty();
        if(status==Status.OK){
            leases.put(player,new Lease(name,dimension,request,now));
            members.add(new Member(name,request.zone(),request.progress()));
        }
        if(status!=Status.OK || request.bids().isEmpty())
            return new Reply(status,List.copyOf(members),request.stamp(),List.of());

        var tickets=work.computeIfAbsent(new Site(dimension,request.project()),k->new HashMap<>());
        var grants=new ArrayList<Long>();
        // Bids are partitioned into ready and supply-dependent work. There is
        // no inventory list in the protocol, only the size of the ready prefix.
        var contested=new HashSet<Long>();
        var supplied=new HashSet<Long>();
        for(var peer:peers){
            contested.addAll(peer.bids());
            supplied.addAll(peer.bids().subList(0,peer.ready()));
        }
        // Reserve part of the first burst for teammates that have joined but
        // have not submitted their first queue yet. Idle peers cost only one round.
        int others=members.size()-1;
        int burst=firstBatch?(request.bids().size()+others)/(others+1):BATCH;
        int quota=(request.bids().size()+peers.size())/(peers.size()+1);
        var seen=new HashSet<Long>();
        for(int i=0;i<request.bids().size();i++){
            long pos=request.bids().get(i);
            boolean ready=i<request.ready();
            if(!seen.add(pos) || !ready && supplied.contains(pos))continue;
            var old=tickets.get(pos);
            if(old!=null&&!old.owner().equals(player))continue;
            // Split overlap, but never throttle isolated work. Stop renewing a
            // stalled shared target so a teammate with the right stack can take it.
            boolean preferred=ready && contested.contains(pos) && !supplied.contains(pos);
            if(!preferred && contested.contains(pos)){
                if(old!=null&&now-old.since()>=HOLD || quota--<=0)continue;
            }
            if(old==null && (tickets.size()>=MAX*BATCH*2 || !preferred && grants.size()>=burst))continue;
            tickets.put(pos,new Ticket(player,old==null?now:old.since(),now+HOLD));
            grants.add(pos);
        }
        return new Reply(status,List.copyOf(members),request.stamp(),List.copyOf(grants));
    }
}
