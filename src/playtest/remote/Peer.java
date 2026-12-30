package probe;

import java.awt.Canvas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Session;
import net.minecraft.client.gui.screen.ConnectScreen;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.menu.InventoryMenu;
import net.minecraft.entity.mob.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

/** Each JVM has its own instance. Only game blocks and ordinary menu clicks cross the socket. */
public final class Peer {
    private static final int ORE=15, CHEST=54, BASE=41, HELD=42, DONE=57;
    private static int x,y,z,stage,ticks,age,ready;
    private static final String NAME="BoronTrial";

    private static int units(ItemStack stack) {
        return stack!=null && stack.id==ORE && stack.getMetadata()==0 ? stack.size : 0;
    }

    private static int owned(PlayerEntity p) {
        int n=units(p.inventory.getCursorItem());
        for (ItemStack stack : p.inventory.items) n+=units(stack);
        return n;
    }

    private static int stored(Inventory box) {
        int n=0;
        for (int i=0;i<box.getSize();i++) n+=units(box.getItem(i));
        return n;
    }

    private static void witness(String event,int box,PlayerEntity p) {
        System.out.println("TRANSFER "+event+" "+box+" "+owned(p)+" "+units(p.inventory.getCursorItem()));
    }

    public static void host(Object client) {
        World w=((Minecraft)client).world;
        if (w==null || stage==4) return;
        if (++ticks>5000) throw new IllegalStateException("guest did not finish");
        for (Object entity : w.players) {
            PlayerEntity p=(PlayerEntity)entity;
            if (!NAME.equals(p.name)) continue;
            if (++age==1) System.out.println("PEER joined");
            if (age<40) return;
            if (stage==0) {
                if (owned(p)!=0) throw new AssertionError("unexpected starting stack");
                x=(int)Math.floor(p.x)+2;
                y=(int)Math.floor(p.y)+1;
                z=(int)Math.floor(p.z);
                System.out.println("PEER fixture "+x+" "+y+" "+z);
                // Clear the lid and its approach on slopes and at the waterline.
                for (int dx=-1;dx<=1;dx++) for (int dz=-1;dz<=1;dz++) {
                    w.setBlock(x+dx,y-1,z+dz,1);
                    for (int dy=0;dy<=2;dy++) w.setBlock(x+dx,y+dy,z+dz,0);
                }
                w.setBlock(x,y,z,CHEST);
                Feed.prepare(w,x,y,z);
                stage=-1;
            }
            if (age<56) return;
            if (stage==-1) {
                if (!Feed.inject(w,x,y,z)) return;
                stage=1;
            }
            Inventory box=(Inventory)w.getBlockEntity(x,y,z);
            int n=stored(box);
            if (n+owned(p)+Feed.moving(w,x,y,z)!=1) throw new AssertionError("lost or duplicated stack");
            if (stage==1 && n==1) {
                w.setBlock(x,y-1,z,BASE);
                witness("stocked",n,p);
                stage=2;
            } else if (stage==2 && n==0 && units(p.inventory.getCursorItem())==0) {
                witness("taken",n,p);
                w.setBlock(x,y-1,z,HELD);
                stage=3;
            } else if (stage==3 && n==1 && owned(p)==0) {
                witness("returned",n,p);
                w.setBlock(x,y-1,z,DONE);
                stage=4;
            }
            return;
        }
    }

    private static int find(InventoryMenu menu,int start,int stop,boolean empty) {
        for (int i=start;i<stop;i++) {
            ItemStack item=menu.getSlot(i).getItem();
            if (empty ? item==null : units(item)==1) return i;
        }
        return -1;
    }

    private static void move(Minecraft mc,int source,int target) {
        int id=mc.player.menu.networkId;
        if (source<0 || target<0) throw new IllegalStateException("missing transfer slot");
        mc.interactionManager.clickSlot(id,source,0,false,mc.player);
        mc.interactionManager.clickSlot(id,target,0,false,mc.player);
    }

    static void guest(Minecraft mc) {
        if (++ticks==40) mc.openScreen(new ConnectScreen(mc,"127.0.0.1",Integer.getInteger("probe.port")));
        if (ticks>3600) throw new IllegalStateException("guest timeout at step "+stage);
        World w=mc.world;
        PlayerEntity p=mc.player;
        if (w==null || p==null) return;
        if (++age==1) System.out.println("PEER connected");
        if (stage==0) {
            x=(int)Math.floor(p.x)+2;
            z=(int)Math.floor(p.z);
            int level=(int)Math.floor(p.y);
            for (y=level-3;y<=level+3;y++) {
                if (w.getBlock(x,y,z)!=CHEST || w.getBlock(x,y-1,z)!=BASE) continue;
                if (w.getBlock(x,y+1,z)!=0 || !(w.getBlockEntity(x,y,z) instanceof Inventory)) break;
                if (++ready<10) return;
                System.out.println("PEER opening "+x+" "+y+" "+z);
                mc.interactionManager.useBlock(p,w,p.inventory.getSelectedItem(),x,y,z,4);
                stage=1;
                return;
            }
            ready=0;
            return;
        }
        InventoryMenu menu=p.menu;
        if (age%100==0) System.out.println("PEER waiting "+stage+" slots="+menu.slots.size());
        if (menu==p.playerMenu || menu.slots.size()!=63) return;
        int slot=find(menu,0,27,false);
        if (stage==1 && slot>=0) {
            witness("received",1,p);
            move(mc,slot,find(menu,27,63,true));
            stage=2;
        } else if (stage==2 && w.getBlock(x,y-1,z)==HELD && owned(p)==1 && slot<0) {
            witness("confirmed",0,p);
            move(mc,find(menu,27,63,false),0);
            stage=3;
        } else if (stage==3 && w.getBlock(x,y-1,z)==DONE && slot>=0 && owned(p)==0) {
            witness("settled",1,p);
            p.closeMenu();
            w.disconnect();
            System.out.flush();
            Runtime.getRuntime().halt(0);
        }
    }

    public static final class Client extends Minecraft {
        private Client(Canvas canvas) {
            super(null,canvas,null,854,480,false);
            session=new Session(NAME,"-");
        }
        @Override public void tick() {
            super.tick();
            guest(this);
        }
        @Override public void handleCrash(net.minecraft.util.crash.CrashReport report) {
            report.exception.printStackTrace();
            Runtime.getRuntime().halt(2);
        }
        public static void play() throws InterruptedException {
            Canvas pane=new Canvas();
            pane.setSize(854,480);
            Thread thread=new Thread(new Client(pane),"Minecraft main thread");
            thread.start();
            thread.join();
            throw new IllegalStateException("client ended early");
        }
    }
}
