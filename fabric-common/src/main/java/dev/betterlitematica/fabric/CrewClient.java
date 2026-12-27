package dev.betterlitematica.fabric;

import dev.betterlitematica.team.*;
import java.util.*;

/** Networking is opt-in for each plan. No packets, messages or commands on vanilla servers. */
final class CrewClient {
    private static final long TIMEOUT=6_000_000_000L;
    private final ConstructionPlan plan;
    private UUID session;
    private String project;
    private long sent,lastAck;
    private CrewBoard.Reply reply;
    private boolean lost;
    final CrewWork work=new CrewWork();
    boolean automatic(){return joined() && plan.survey()!=null && plan.survey().zones().count()==1;}

    CrewClient(ConstructionPlan plan){this.plan=plan;}
    private final CrewTransport transport=new CrewTransport(this);
    void register(){transport.register();}
    boolean available(){return transport.available();}
    void accept(UUID id,CrewBoard.Reply value){
        if(!id.equals(session))return;
        reply=value;lastAck=System.nanoTime();lost=false;work.accept(reply,lastAck);
    }
    boolean joined(){return session!=null;}
    boolean granted(){return joined() && !lost && reply!=null && reply.status()==CrewBoard.Status.OK && System.nanoTime()-lastAck<TIMEOUT;}
    String label(){
        if(!joined())return available()?"支持合作打印":"服务器未启用合作打印";
        if(lost)return "联机超时，已暂停";
        if(reply==null)return "正在加入";
        return switch(reply.status()){
            case FULL -> "合作人数已满";
            case OK -> (automatic()?"自动分工 · ":"分区协作 · ")+reply.members().size()+" 人";
            case TAKEN -> "区域已被认领";
            case DIFFERENT -> "队友分区不同，请导入分工码";
        };
    }
    String roster(){
        if(!granted())return "";
        return reply.members().stream().map(CrewBoard.Member::player).sorted()
            .collect(java.util.stream.Collectors.joining("  ·  "));
    }
    CrewBoard.Member member(int zone){
        if(reply!=null&&!lost)for(var m:reply.members())if(m.zone()==zone)return m;
        return null;
    }
    void join(){
        if(!available())throw new IllegalStateException("当前服务器未启用合作打印");
        if(plan.survey()==null)throw new IllegalStateException("请先开始预检");
        project=plan.fingerprint(plan.id());
        session=UUID.randomUUID();lastAck=System.nanoTime();reply=null;lost=false;sent=0;
        tick();
    }
    void leave(){
        UUID previous=session;
        work.clear();session=null;reply=null;lost=false;
        if(previous!=null && available())transport.release(previous);
    }
    void tick(){
        if(!joined())return;
        long now=System.nanoTime();
        if(now-lastAck>=TIMEOUT)lost=true;
        if(!available() || sent!=0 && now-sent<(automatic() && work.waiting()?150_000_000L:1_500_000_000L))return;
        var survey=plan.survey();var t=survey.totals(survey.zone());
        boolean complete=survey.current() && plan.allLayers();
        var progress=new CrewBoard.Progress(t.matched,t.total,t.count(SurveyTotals.Issue.UNKNOWN),complete);
        var bids=automatic()?work.request(now):List.<Long>of();
        var request=new CrewBoard.Request(session,project,survey.zones().axis().ordinal(),survey.zones().count(),survey.zone(),progress,automatic()?work.ready:0,now,bids);
        transport.send(request);
        sent=now;
    }
}
