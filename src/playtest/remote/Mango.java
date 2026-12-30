package probe;

import buildcraft.api.EntityPassiveItem;
import buildcraft.api.Orientations;
import buildcraft.transport.TilePipe;
import net.minecraft.block.Block;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

/** Independent routes to a chest and the top of an unpowered macerator. */
final class Feed {
    private static boolean delivered;

    private static int block(String type) {
        for (int id=0;id<Block.BY_ID.length;id++) {
            Block block=Block.BY_ID[id];
            if (block!=null && block.getClass().getName().equals(type)) return id;
        }
        throw new IllegalStateException("missing "+type);
    }

    static void prepare(World w,int x,int y,int z) {
        int pipe=block("buildcraft.transport.BlockCobblestonePipe");
        w.setBlock(x+3,y,z,0);
        w.setBlock(x+1,y,z,pipe);
        w.setBlock(x+2,y,z,pipe);
        w.setBlock(x,y-1,z+3,1);
        w.setBlockWithMetadata(x,y,z+3,block("ic2.BlockMachine"),3);
        w.setBlock(x,y+1,z+3,pipe);
        w.setBlock(x,y+2,z+3,pipe);
        w.setBlock(x,y+3,z+3,0);
    }

    private static TilePipe pipe(World w,int x,int y,int z) {
        return (TilePipe)w.getBlockEntity(x,y,z);
    }

    private static Inventory machine(World w,int x,int y,int z) {
        Object tile=w.getBlockEntity(x,y,z+3);
        if (tile==null || !tile.getClass().getName().equals("ic2.TileEntityMacerator"))
            throw new IllegalStateException("missing macerator");
        return (Inventory)tile;
    }

    private static void send(World w,int x,int y,int z,Orientations direction) {
        TilePipe source=pipe(w,x,y,z);
        if (source.getNumberOfItems()!=0) throw new AssertionError("occupied source");
        source.entityEntering(new EntityPassiveItem(w,x+.5,y+.25,z+.5,new ItemStack(15,1,0)),direction);
        if (source.getNumberOfItems()!=1) throw new AssertionError("source did not accept ore");
    }

    static boolean inject(World w,int x,int y,int z) {
        Inventory target=machine(w,x,y,z);
        for (int i=0;i<target.getSize();i++) {
            if (target.getItem(i)!=null) throw new AssertionError("occupied machine");
        }
        send(w,x+2,y,z,Orientations.XNeg);
        System.out.println("FEED pipe 1");
        send(w,x,y+2,z+3,Orientations.YNeg);
        System.out.println("MACHINE top 1");
        return true;
    }

    static int moving(World w,int x,int y,int z) {
        Inventory target=machine(w,x,y,z);
        int transit=pipe(w,x,y+1,z+3).getNumberOfItems()+pipe(w,x,y+2,z+3).getNumberOfItems();
        ItemStack input=target.getItem(0);
        for (int i=1;i<target.getSize();i++) {
            if (target.getItem(i)!=null) throw new AssertionError("ore in a different machine slot");
        }
        if (input==null) {
            if (transit!=1 || delivered) throw new AssertionError("machine route lost ore");
        } else {
            if (input.id!=15 || input.getMetadata()!=0 || input.size!=1 || transit!=0)
                throw new AssertionError("wrong macerator balance");
            if (!delivered) System.out.println("MACHINE input 1 other 0 moving 0");
            delivered=true;
        }
        return pipe(w,x+1,y,z).getNumberOfItems()+pipe(w,x+2,y,z).getNumberOfItems();
    }
}
