package probe;

import java.util.LinkedList;
import net.minecraft.block.Block;
import net.minecraft.entity.mob.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

/** Only the source gets preloaded. Two requests share a provider and diverge at a basic router. */
final class Feed {
    private static final String ROOT="buildcraft.krapht.";
    private static final String[] TYPES={"Request","Basic","Basic","Provider","Basic","Request"};
    private static final int[] DX={1,2,3,4,3,3}, DZ={0,0,0,0,1,2};
    private static final Object[] line=new Object[TYPES.length];
    private static int tick,stage,quiet,path;

    // Resolve the installed bridge API at runtime. Its Minecraft descriptors come from 1.2.5.
    private static Object get(Object owner,String name) throws ReflectiveOperationException {
        return owner.getClass().getField(name).get(owner);
    }

    private static Object call(Object owner,String name) throws ReflectiveOperationException {
        return owner.getClass().getMethod(name).invoke(owner);
    }

    private static int count(World world,int x,int y,int z,boolean machine) {
        Inventory box=(Inventory)world.getBlockEntity(x,y,z);
        if(machine && !box.getClass().getName().equals("ic2.TileEntityMacerator"))
            throw new AssertionError("wrong machine");
        int n=0;
        for(int i=0;i<box.getSize();i++) {
            ItemStack stack=box.getItem(i);
            if(stack==null) continue;
            if(machine && i!=0) throw new AssertionError("wrong machine slot");
            if(stack.id!=15 || stack.getMetadata()!=0 || stack.size<1) throw new AssertionError("wrong cargo");
            n+=stack.size;
        }
        return n;
    }

    private static int machineId() {
        for(Block block:Block.BY_ID)
            if(block!=null && block.getClass().getName().equals("ic2.BlockMachine")) return block.id;
        throw new AssertionError("no industrial machine");
    }

    static void prepare(World world,int x,int y,int z) {
        try {
            PlayerEntity guest=null;
            for(Object object:world.players) {
                PlayerEntity player=(PlayerEntity)object;
                if("BoronTrial".equals(player.name)) guest=player;
            }
            if(guest==null) throw new AssertionError("no guest");
            for(int dx=1;dx<=6;dx++) for(int dz=0;dz<=3;dz++) {
                world.setBlock(x+dx,y-1,z+dz,1);
                world.setBlock(x+dx,y,z+dz,0);
                world.setBlock(x+dx,y+1,z+dz,0);
            }
            world.setBlock(x+5,y,z,54);
            Class<?> api=Class.forName("core_LogisticsPipes");
            for(int i=0;i<line.length;i++) {
                int px=x+DX[i],pz=z+DZ[i];
                Item item=(Item)api.getField("Logistics"+TYPES[i]+"Pipe").get(null);
                if(!new ItemStack(item.id,1,0).useOn(guest,world,px,y-1,pz,1))
                    throw new AssertionError("cannot place "+TYPES[i]);
                line[i]=get(world.getBlockEntity(px,y,pz),"pipe");
                if(!line[i].getClass().getName().equals(ROOT+"pipes.PipeItems"+TYPES[i]+"Logistics"))
                    throw new AssertionError("wrong pipe "+i);
            }
            world.setBlockWithMetadata(x+3,y-1,z+2,machineId(),3);
            if(count(world,x,y,z,false)+count(world,x+5,y,z,false)+count(world,x+3,y-1,z+2,true)!=0)
                throw new AssertionError("occupied destination");
            ((Inventory)world.getBlockEntity(x+5,y,z)).setItem(0,new ItemStack(15,3,0));
            System.out.println("LOGISTICS provider 1 basic 3 request 2");
        } catch(ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static int transit() throws ReflectiveOperationException {
        int items=0;
        for(int i=0;i<line.length;i++) {
            int n=(Integer)call(get(line[i],"transport"),"getNumberOfItems");
            if(n>0) path|=1<<i;
            items+=n;
        }
        return items;
    }

    private static boolean request(int destination,int id) throws ReflectiveOperationException {
        Object receiver=call(line[destination],"getRouter"),supplier=call(line[3],"getRouter");
        if(!Boolean.TRUE.equals(receiver.getClass().getMethod("hasRoute",java.util.UUID.class)
                .invoke(receiver,call(supplier,"getId")))) throw new AssertionError("no route");
        Class<?> item=Class.forName("krapht.ItemIdentifier");
        Object ore=item.getMethod("get",int.class,int.class).invoke(null,id,0);
        Class<?> request=Class.forName(ROOT+"LogisticsRequest");
        Object order=request.getConstructor(item,int.class,Class.forName(ROOT+"IRequestItems"))
                .newInstance(ore,1,line[destination]);
        Object accepted=Class.forName(ROOT+"LogisticsManager")
                .getMethod("Request",request,java.util.List.class,LinkedList.class)
                .invoke(null,order,call(receiver,"getRoutersByCost"),new LinkedList<>());
        return Boolean.TRUE.equals(accepted);
    }

    static boolean inject(World world,int x,int y,int z) {
        try {
            int stock=count(world,x+5,y,z,false),box=count(world,x,y,z,false);
            int input=count(world,x+3,y-1,z+2,true),moving=transit();
            if(++tick>1400) throw new AssertionError("delivery timeout "+stage+" "+stock+" "+moving+" "+box+" "+input+" "+path);
            if(stage==0) {
                if(stock!=3 || moving!=0 || input!=0 || box!=0) throw new AssertionError("unsolicited delivery");
                if(tick==80) {
                    if(request(0,14)) throw new AssertionError("absent gold accepted");
                    System.out.println("LOGISTICS unavailable 14 rejected");
                }
                if(tick==120) {
                    System.out.println("LOGISTICS quiet 40 stock "+stock+" input "+input+" chest "+box+" moving "+moving);
                    if(!request(5,15)) throw new AssertionError("machine order declined");
                    System.out.println("LOGISTICS order 15 machine");
                    stage=1;
                }
                return false;
            }
            boolean machine=stage==1;
            int target=machine ? 2 : 1;
            int arrived=machine ? input : box;
            if(stock<target || stock>target+1 || input>1 || box>1 || moving>1 ||
                    (machine ? box!=0 : input!=1)) throw new AssertionError("bad delivery balance");
            if(stock==target && moving==0 && arrived==1) {
                if(++quiet<40) return false;
                int expected=machine ? 60 : 15;
                if(path!=expected) throw new AssertionError("unexpected routed path "+path+" wanted "+expected);
                System.out.println("LOGISTICS delivered path "+path+" stock "+stock+" input "+input+" chest "+box+" moving "+moving);
                if(machine) {
                    path=0;
                    quiet=0;
                    if(!request(0,15)) throw new AssertionError("chest order declined");
                    System.out.println("LOGISTICS order 15 chest");
                    stage=2;
                    return false;
                }
                System.out.println("FEED logistics 1");
                return true;
            }
            if(quiet>0) throw new AssertionError("late change");
            return false;
        } catch(ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static int moving(World world,int x,int y,int z) {
        try {
            if(count(world,x+5,y,z,false)!=1 || count(world,x+3,y-1,z+2,true)!=1 || transit()!=0)
                throw new AssertionError("route changed");
            return 0;
        } catch(ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
