package dev.betterlitematica.fabric;
import net.minecraft.client.MinecraftClient;
import dev.betterlitematica.construction.ConfirmedHotbar;
import dev.betterlitematica.construction.HandAllowance;
import net.minecraft.item.*;
import net.minecraft.network.packet.c2s.play.*;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.function.Predicate;

final class InventoryTransfers {
    enum Result {READY,WAIT,MISSING}
    private final MinecraftClient client;
    private final java.util.function.Supplier<InteractionOptions> options;
    private final CreativeEchoes creativeEchoes=new CreativeEchoes();
    private final InventoryPolicy.ToolProtection toolProtection=new InventoryPolicy.ToolProtection();

    static final class CreativeEchoes {
        private final ItemStack[] latest=new ItemStack[9];
        void sent(int slot,ItemStack stack){latest[slot]=stack.copy();}
        boolean reassert(int slot,ItemStack displayed){return latest[slot]!=null&&!ItemStack.areEqual(latest[slot],displayed);}
        void clear(){java.util.Arrays.fill(latest,null);}
    }
    private Predicate<ItemStack> pending;private int slot,startedTick;private long stamp,containerStamp;private boolean echo,watched;
    private java.util.function.IntPredicate queued;
    void printerDemand(java.util.function.IntPredicate predicate){queued=predicate;}
    private final ConfirmedHotbar<Item> ready =
        new ConfirmedHotbar<>();
    private int usingSlot=-1;
    private boolean printerExchange;
    private net.minecraft.entity.player.PlayerInventory exchangeInventory;

    private void stopOverlap(){
        ready.clear();
        printerExchange=false;
        exchangeInventory=null;
    }
    private final HandAllowance<Item> allowance=
        new HandAllowance<>();

    void consumed(int index,Item item,int before,int after,int tick){
        allowance.spent(index,item,before,after,tick);
    }
    int unitsInHand(int tick){
        var inv=client.player.getInventory();
        var held=inv.getStack(inv.getSelectedSlot());
        return allowance.available(inv.getSelectedSlot(),held.getItem(),held.getCount(),tick);
    }

    // Only an empty, unprotected hotbar slot may receive a second stack speculatively.
    boolean prepareSameMaterial(Item item,int tick) {
        if(client.getServer()!=null||!playerInventoryOpen()||client.player.isCreative()||pending!=null
             ||reconciliationOwner!=null||usingSlot>=0||!(item instanceof BlockItem))return false;
        var inv=client.player.getInventory();
        if(confirmedHand(inv.getSelectedSlot(),tick)!=item||unitsInHand(tick)<=0)return false;
        int empty=-1;
        for(int i=0;i<9;i++){
            if(i==inv.getSelectedSlot())continue;
            if(inv.getStack(i).isOf(item))return false;
            if(empty<0&&(options.get().protectedHotbar&(1<<i))==0&&InventoryReceipts.confirmedEmpty(inv,i))empty=i;
        }
        if(empty<0)return false;
        for(int i=9;i<36;i++){
            var source=inv.getStack(i);
            if(!source.isOf(item)||!usableForPrinter(source)||InventoryReceipts.confirmedCount(inv,i)==0)continue;
            var packet=click(client.player.playerScreenHandler,i,empty,SlotActionType.SWAP);
            beginSwap(stack->stack.isOf(item)&&!stack.getComponentChanges().isEmpty()==false,empty,tick,true);
            rememberReady(empty,0);
            client.getNetworkHandler().sendPacket(packet);
            return true;
        }
        return false;
    }

    private void beginSwap(Predicate<ItemStack> matches,int destination,int tick,boolean needsReceipt){
        pending=matches;watched=true;startedTick=tick;slot=destination;
        stamp=InventoryReceipts.stamp(slot);containerStamp=InventoryReceipts.containerStamp();echo=needsReceipt;
        allowance.replaced(slot);
    }


    private int sourceSlot=-1;
    private record Reserve(int slot,Item item,long stamp){}
    private Reserve reserve;
    private record Refill(int source,long stamp){}
    private Refill refill;

    private boolean arrived(int tick,net.minecraft.entity.player.PlayerInventory inv){
        if(!confirmed(tick,startedTick,echo,stamp,InventoryReceipts.stamp(slot),pending.test(inv.getStack(slot))))return false;
        // A late count from an exhausted stack can name the right item in the right slot.
        // On same-slot refills require the server to have moved the spare stack out as well.
        if(refill!=null&&(InventoryReceipts.stamp(refill.source())<=refill.stamp()
                ||pending.test(inv.getStack(refill.source()))
                ||InventoryReceipts.confirmedCount(inv,slot)<=0))return false;
        if(reserve==null)return true;
        int second=reserve.slot();
        return InventoryReceipts.stamp(second)>reserve.stamp()&&inv.getStack(second).isOf(reserve.item())
            &&InventoryReceipts.confirmedCount(inv,second)>0&&InventoryReceipts.confirmedCount(inv,slot)>0;
    }

    // Permit one more exchange only for four distinct, confirmed slots. Both destinations stay
    // locked until BOTH item updates have arrived. A predicted local swap cannot open either one.
    boolean prepareIndependent(int tick,java.util.function.IntPredicate wanted){
        if(!canOverlap(tick)||reserve!=null||sourceSlot<9||client.player.isCreative()||usingSlot>=0)return false;
        var inv=client.player.getInventory();
        if(sourceSlot>=36||InventoryReceipts.confirmedCount(inv,sourceSlot)<=0
            ||inv.getStack(sourceSlot).getItem().getClass()!=BlockItem.class||!pending.test(inv.getStack(sourceSlot)))return false;
        if(!InventoryReceipts.confirmedEmpty(inv,slot)&&InventoryReceipts.confirmedCount(inv,slot)<=0)return false;
        int other=spareSlot(1<<slot);
        if(other<0||other==slot)return false;
        if(inv.getStack(other).isEmpty()&&!InventoryReceipts.confirmedEmpty(inv,other))return false;
        for(int i=9;i<36;i++){
            if(i==sourceSlot)continue;
            var stack=inv.getStack(i);
            if(stack.isEmpty()||stack.getComponentChanges().isEmpty()==false||stack.getItem().getClass()!=BlockItem.class
                ||pending.test(stack)||!usableForPrinter(stack)||InventoryReceipts.confirmedCount(inv,i)==0)continue;
            var item=stack.getItem();
            if(find(inv,s->s.isOf(item))!=i||!wanted.test(PrinterActions.heldMaterial(stack)))continue;
            var packet=click(client.player.playerScreenHandler,i,other,SlotActionType.SWAP);
            reserve=new Reserve(other,item,InventoryReceipts.stamp(other));
            allowance.replaced(other);
            client.getNetworkHandler().sendPacket(packet);
            return true;
        }
        return false;
    }


    private boolean playerInventoryOpen() {
        var p=client.player;
        return p!=null&&client.currentScreen==null&&p.currentScreenHandler==p.playerScreenHandler
            &&p.playerScreenHandler.getCursorStack().isEmpty()&&!p.isUsingItem()&&!p.isSpectator();
    }
    private void rememberReady(int destination,int reservedSlots){
        var inv=client.player.getInventory();
        ready.begin(destination);
        int protectedMask=options.get().protectedHotbar|reservedSlots;
        for(int i=0;i<9;i++) {
            if(i==destination||(protectedMask&(1<<i))!=0)continue;
            var stack=inv.getStack(i);
            if(stack.isEmpty()||stack.getComponentChanges().isEmpty()==false||!(stack.getItem() instanceof BlockItem)||!usableForPrinter(stack))continue;
            ready.include(i,stack.getItem(),InventoryReceipts.confirmedCount(inv,i));
        }
        exchangeInventory=inv;
        printerExchange=true;
    }
    boolean canOverlap(int tick){
        return printerExchange&&pending!=null&&watched&&tick-startedTick<=100&&reconciliationOwner==null
            &&playerInventoryOpen()&&client.player.getInventory()==exchangeInventory
            &&InventoryReceipts.containerStamp()<=containerStamp;
    }
    Item readyItem(int index,int tick) {
        if(!canOverlap(tick)||index<0||index>=9||index==slot||(reserve!=null&&index==reserve.slot()))return null;
        var inv=client.player.getInventory();
        var stack=inv.getStack(index);
        if((options.get().protectedHotbar&(1<<index))!=0||!usableForPrinter(stack)||stack.getComponentChanges().isEmpty()==false)return null;
        return ready.allows(index,stack.getItem(),allowance.available(index,stack.getItem(),InventoryReceipts.confirmedCount(inv,index),tick))?stack.getItem():null;
    }

    // Keep unprinted supplies in place when a different destination is free.
    int spareSlot(int reserved){
        if(queued==null||!playerInventoryOpen()||client.getServer()!=null)return -1;
        var inv=client.player.getInventory();
        int protectedMask=options.get().protectedHotbar|reserved;
        int spare=-1;
        for(int i=0;i<9;i++){
            if((protectedMask&(1<<i))!=0)continue;
            var stack=inv.getStack(i);
            if(stack.isEmpty())return i;
            if(!usableForPrinter(stack)||stack.getComponentChanges().isEmpty()==false||InventoryReceipts.confirmedCount(inv,i)==0)continue;
            if(spare<0&&!queued.test(PrinterActions.heldMaterial(stack)))spare=i;
        }
        return spare;
    }
    Item confirmedHand(int index,int tick){
        if(pending!=null||reconciliationOwner!=null||!playerInventoryOpen())return null;
        var inv=client.player.getInventory();
        if(index!=inv.getSelectedSlot()||(options.get().protectedHotbar&(1<<index))!=0)return null;
        var stack=inv.getStack(index);
        if(stack.getComponentChanges().isEmpty()==false||!usableForPrinter(stack)||allowance.available(index,stack.getItem(),InventoryReceipts.confirmedCount(inv,index),tick)==0)return null;
        return stack.getItem();
    }
    // Scoped placement may select only the confirmed stack, never another item or tool.
    void beginReadyUse(int index){
        if(usingSlot>=0||index<0||index>=9||(pending!=null&&(index==slot||!printerExchange||(reserve!=null&&index==reserve.slot()))))throw new IllegalStateException("快捷栏状态已变化");
        usingSlot=index;
    }
    void endReadyUse(boolean sent){
        if(sent)ready.spent(usingSlot);
        usingSlot=-1;
    }
    private Result onlyReady(Item item,int tick){
        if(item==null)return Result.WAIT;
        if(pending==null)return confirmedHand(usingSlot,tick)==item?Result.READY:Result.WAIT;
        if(readyItem(usingSlot,tick)!=item)return Result.WAIT;
        var inv=client.player.getInventory();
        if(inv.getSelectedSlot()!=usingSlot){
            inv.setSelectedSlot(usingSlot);
            client.interactionManager.syncSelectedSlot();
        }
        return Result.READY;
    }


    private Object reconciliationOwner;
    void beginReconciliation(Object owner){if(owner==null||reconciliationOwner!=null&&reconciliationOwner!=owner)throw new IllegalStateException("库存同步已被占用");stopOverlap();reconciliationOwner=owner;}
    void endReconciliation(Object owner,boolean authoritative){if(reconciliationOwner!=owner)return;if(authoritative)clearPending();else watched=false;reconciliationOwner=null;}
    InventoryTransfers(MinecraftClient client,java.util.function.Supplier<InteractionOptions> options){this.client=client;this.options=options;}
    void reset(){watched=false;stopOverlap();allowance.clear();}
    boolean inFlight(){return pending!=null;}
    private void clearPending(){pending=null;watched=false;reserve=null;refill=null;sourceSlot=-1;stopOverlap();}
    void clear(){reconciliationOwner=null;clearPending();allowance.clear();creativeEchoes.clear();}
    String settle(int tick){
        if(pending==null)return null;
        var p=client.player;
        if(p==null){clear();return null;}
        if(reconciliationOwner!=null)return null;
        if(InventoryReceipts.containerStamp()>containerStamp||arrived(tick,p.getInventory())){clearPending();return null;}
        if(tick-startedTick>100){
            boolean report=watched&&client.currentScreen==null;watched=false;
            return report?"换手未确认，请打开容器后重试":null;
        }
        return null;
    }
    static boolean confirmed(int tick,int started,boolean echo,long before,long after,boolean expected){return tick>started&&expected&&(!echo||after>before);}
    static int playerSlot(int inventorySlot){if(inventorySlot<0||inventorySlot>=36)throw new IllegalArgumentException("无效背包格");return inventorySlot<9?inventorySlot+36:inventorySlot;}
    static ClickSlotC2SPacket click(ScreenHandler handler,int slot,int button,SlotActionType type){
        if(slot<0||slot>=handler.slots.size()||!handler.getCursorStack().isEmpty())throw new IllegalStateException("请先放下光标上的物品");
        var displayed=new Int2ObjectOpenHashMap<ItemStack>();
        if(type==SlotActionType.SWAP&&button>=0&&button<9){

            displayed.put(slot,handler.getSlot(slot).getStack().copy());
            for(int i=0;i<handler.slots.size();i++){
                var candidate=handler.getSlot(i);
                if(candidate.inventory instanceof net.minecraft.entity.player.PlayerInventory&&candidate.getIndex()==button){
                    displayed.put(i,candidate.getStack().copy());break;
                }
            }
        }
        return ClickPackets.create(handler.syncId,handler.getRevision(),slot,button,type,ItemStack.EMPTY,displayed);
    }
    Result equip(Item item,int tick){
        return equip(stack->stack.isOf(item),item,tick,false);
    }
    Result equip(Predicate<ItemStack> matches,int tick){return equip(matches,null,tick,false);}
    Result equipForPrinter(Item item,int tick){return equip(stack->stack.isOf(item),item,tick,true);}
    Result equipForPrinter(Predicate<ItemStack> matches,int tick){return equip(matches,null,tick,true);}
    Result equipForPrinter(ItemStack wanted,int tick){
        var exact=wanted.copy();return equip(stack->matchesStack(stack,exact),null,tick,true,exact);
    }
    Result equipContainerForPrinter(ItemStack wanted,int tick){
        var exact=wanted.copy();return equip(stack->matchesStack(stack,exact),null,tick,true,exact,true);
    }
    Result equipForPrinter(Item item,int tick,int reservedSlots){return equip(stack->stack.isOf(item),item,tick,true,null,false,reservedSlots);}
    boolean usableForPrinter(ItemStack stack){var s=options.get();return !toolProtection.get(s.tool,s.toolItem).test(stack);}
    static boolean matchesStack(ItemStack actual,ItemStack wanted){return wanted.isEmpty()?actual.isEmpty():!actual.isEmpty()&&ItemStack.areItemsAndComponentsEqual(actual,wanted);}
    static boolean canCreate(boolean creative,boolean localCreative,Item item,ItemStack exact){
        return exact!=null?creative&&localCreative&&!exact.isEmpty():creative&&item!=null&&item!=Items.AIR;
    }
    static boolean canCreateMaterial(boolean creative,boolean localCreative,Item item,ItemStack exact,Predicate<ItemStack> protection){
        return canCreate(creative,localCreative,item,exact)&&!protection.test(exact!=null?exact:new ItemStack(item));
    }
    static int find(net.minecraft.entity.player.PlayerInventory inventory,Predicate<ItemStack> matches){
        if(matches.test(inventory.getSelectedStack()))return inventory.getSelectedSlot();
        for(int i=0;i<36;i++)if(matches.test(inventory.getStack(i)))return i;
        return -1;
    }
    private int stockedSlot(net.minecraft.entity.player.PlayerInventory inv,Predicate<ItemStack> material,int tick){
        for(int i=0;i<36;i++){
            var stack=inv.getStack(i);
            if(material.test(stack)&&allowance.available(i,stack.getItem(),stack.getCount(),tick)>0)return i;
        }
        return -1;
    }
    static Predicate<ItemStack> materialMatch(Predicate<ItemStack> matches,Predicate<ItemStack> protection){return stack->!protection.test(stack)&&matches.test(stack);}
    static void creativePick(net.minecraft.entity.player.PlayerInventory inventory,Item item,int destination,java.util.function.Consumer<ItemStack> send,Runnable select){
        if(item==Items.AIR)throw new IllegalArgumentException("Invalid creative pick");
        creativePick(inventory,new ItemStack(item),destination,send,select);
    }
    static void creativePick(net.minecraft.entity.player.PlayerInventory inventory,ItemStack source,int destination,java.util.function.Consumer<ItemStack> send,Runnable select){
        if(destination<0||destination>=9)throw new IllegalArgumentException("Invalid creative pick");
        ItemStack previous=inventory.getStack(destination),picked=source.copy();inventory.setStack(destination,picked);
        try{send.accept(picked);}catch(RuntimeException e){inventory.setStack(destination,previous);throw e;}
        inventory.setSelectedSlot(destination);select.run();
    }
    private void sendCreative(ItemStack stack,int destination){client.interactionManager.clickCreativeStack(stack,36+destination);creativeEchoes.sent(destination,stack);}
    private boolean reconcileCreative(net.minecraft.entity.player.PlayerInventory inventory,int source,boolean localCreative){
        if(!localCreative||!creativeEchoes.reassert(source,inventory.getStack(source)))return true;
        var expected=inventory.getStack(source);if(!client.getNetworkHandler().hasFeature(expected.getItem().getRequiredFeatures()))return false;

        sendCreative(expected,source);return true;
    }
    private Result equip(Predicate<ItemStack> matches,Item creativeItem,int tick,boolean retainMaterials){
        return equip(matches,creativeItem,tick,retainMaterials,null);
    }
    private Result equip(Predicate<ItemStack> matches,Item creativeItem,int tick,boolean retainMaterials,ItemStack exact){
        return equip(matches,creativeItem,tick,retainMaterials,exact,false);
    }
    private Result equip(Predicate<ItemStack> matches,Item creativeItem,int tick,boolean retainMaterials,ItemStack exact,boolean container){return equip(matches,creativeItem,tick,retainMaterials,exact,container,0);}
    private Result equip(Predicate<ItemStack> matches,Item creativeItem,int tick,boolean retainMaterials,ItemStack exact,boolean container,int reservedSlots){
        if(usingSlot>=0)return retainMaterials&&!container&&exact==null?onlyReady(creativeItem,tick):Result.WAIT;
        if(reconciliationOwner!=null)return Result.WAIT;
        var player=client.player;var inv=player.getInventory();
        if(pending!=null){
            if(InventoryReceipts.containerStamp()<=containerStamp&&!arrived(tick,inv)){if(tick-startedTick>100&&!(retainMaterials&&client.currentScreen instanceof net.minecraft.client.gui.screen.ingame.HandledScreen<?>))throw new IllegalStateException("换手未确认，请打开容器后重试");return Result.WAIT;}
            clearPending();
        }
        var handler=player.currentScreenHandler;
        if(!retainMaterials&&handler!=player.playerScreenHandler||!handler.getCursorStack().isEmpty())return Result.WAIT;
        var settings=options.get();var protection=toolProtection.get(settings.tool,settings.toolItem);var material=materialMatch(matches,protection);
        boolean localCreative=client.getServer()!=null&&player.isCreative()&&client.interactionManager.getCurrentGameMode().isCreative();
        boolean creativePick=localCreative||container&&player.isCreative()&&client.interactionManager.getCurrentGameMode().isCreative();
        boolean bound=retainMaterials&&!player.isCreative()&&client.getServer()==null&&creativeItem instanceof BlockItem;
        if(material.test(inv.getSelectedStack())&&(!bound||unitsInHand(tick)>0))
            return reconcileCreative(inv,inv.getSelectedSlot(),creativePick)?Result.READY:Result.MISSING;
        int source=bound?stockedSlot(inv,material,tick):find(inv,material);
        if(source<0&&bound&&find(inv,material)>=0)return Result.WAIT;
        if(source<0&&!canCreateMaterial(player.isCreative(),creativePick,creativeItem,exact,protection))return Result.MISSING;
        if(source>=0&&source<9){if(!reconcileCreative(inv,source,creativePick))return Result.MISSING;inv.setSelectedSlot(source);client.interactionManager.syncSelectedSlot();return Result.READY;}
        int destination=retainMaterials?InventoryPolicy.printerDestinationWithProtection(inv,settings.protectedHotbar|reservedSlots,protection):InventoryPolicy.destinationWithProtection(inv,settings.protectedHotbar|reservedSlots,protection);
        if(retainMaterials&&source>=9&&!container&&exact==null&&creativeItem instanceof BlockItem&&!creativePick){
            int spare=spareSlot(reservedSlots);
            if(spare>=0)destination=spare;
        }
        // Creative slot updates need not be echoed by a remote server. Apply
        // the same local prediction as a vanilla creative pick for plain items.
        // Exact stacks, survival swaps and protected slots keep their old checks.
        boolean plainPick=source<0 && exact==null && !container && player.isCreative()
            && client.interactionManager.getCurrentGameMode().isCreative();
        if(retainMaterials&&(creativePick||plainPick)){
            var picked=source>=9?inv.getStack(source):exact!=null?exact:new ItemStack(creativeItem);
            if(!client.getNetworkHandler().hasFeature(picked.getItem().getRequiredFeatures()))return Result.MISSING;

            int pickSlot=destination;
            creativePick(inv,picked,pickSlot,stack->sendCreative(stack,pickSlot),()->client.interactionManager.syncSelectedSlot());
            return Result.READY;
        }

        int menuSlot=source;
        if(source>=9&&handler!=player.playerScreenHandler){
            menuSlot=-1;for(int i=0;i<handler.slots.size();i++){var candidate=handler.getSlot(i);if(candidate.inventory==inv&&candidate.getIndex()==source){menuSlot=i;break;}}
            if(menuSlot<0)return Result.WAIT;
        }
        var swap=source>=9?click(handler,menuSlot,destination,SlotActionType.SWAP):null;
        if(bound&&source>=9&&handler==player.playerScreenHandler&&allowance.reused(destination,creativeItem)){
            refill=new Refill(source,InventoryReceipts.stamp(source));
        }
        beginSwap(matches,destination,tick,source<0||source>=9);
        sourceSlot=source;
        if(swap!=null&&retainMaterials&&client.getServer()==null&&!container&&exact==null
            &&creativeItem instanceof BlockItem&&playerInventoryOpen())rememberReady(slot,reservedSlots);
        if(!printerExchange&&inv.getSelectedSlot()!=slot){inv.setSelectedSlot(slot);client.interactionManager.syncSelectedSlot();}
        if(swap!=null)client.getNetworkHandler().sendPacket(swap);
        else if(source<0)sendCreative(new ItemStack(creativeItem),slot);
        return Result.WAIT;
    }
}
