package probe;

import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

/** The mixed-version pack is a menu synchronization control. */
final class Feed {
    static void prepare(World w,int x,int y,int z) {}
    static boolean inject(World w,int x,int y,int z) {
        ((Inventory)w.getBlockEntity(x,y,z)).setItem(0,new ItemStack(15,1,0));
        System.out.println("FEED chest 1");
        return true;
    }
    static int moving(World w,int x,int y,int z) { return 0; }
}
