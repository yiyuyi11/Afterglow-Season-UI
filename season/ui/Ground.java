package dev.afterglow.ui;

import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.levelgen.Heightmap;

/** Samples the loaded surface onto MapPaint's lattice for the HUD minimap and the radar page. The lattice is fixed to the
 *  world and slides under the dial, so contours hold still while the player moves. Block columns live in a direct-mapped
 *  cache; every sample refreshes a quarter of them, so block changes still show. */
final class Ground {
    private static final int SLOTS=256;
    private final long[] key=new long[SLOTS*SLOTS];
    private final int[] height=new int[SLOTS*SLOTS], colour=new int[SLOTS*SLOTS], stamp=new int[SLOTS*SLOTS];
    private final BlockPos.MutableBlockPos probe=new BlockPos.MutableBlockPos();
    private int level, pass;
    /** MapPaint's input: colour with the WATER / CANOPY bits (0 = nothing loaded) and ground height, one per cell. */
    final int[] rgb=new int[MapPaint.GRID*MapPaint.GRID], y=new int[MapPaint.GRID*MapPaint.GRID];
    /** Where the centre lies inside its lattice cell, 0 to 1. */
    double slideX, slideZ;
    /** Cells inside the dial that have surface data. */
    int known;

    /** radius: blocks from the centre to the rim, at most 120 so the dial stays within the cache. */
    void sample(Minecraft mc,double x,double z,double radius){
        int now=System.identityHashCode(mc.level);
        if(now!=level){level=now;Arrays.fill(key,Long.MIN_VALUE);}
        pass++;known=0;
        double size=radius*2/MapPaint.SPAN, ox=Math.floor(x/size), oz=Math.floor(z/size);
        slideX=x/size-ox;slideZ=z/size-oz;
        for(int j=0;j<MapPaint.GRID;j++)for(int i=0;i<MapPaint.GRID;i++){
            int c=j*MapPaint.GRID+i, slot=MapPaint.DISC[c]?column(mc,(int)Math.floor((ox+i-MapPaint.HALF+0.5)*size),
                (int)Math.floor((oz+j-MapPaint.HALF+0.5)*size)):-1;
            rgb[c]=slot<0?0:colour[slot];y[c]=slot<0?0:height[slot];
            if(rgb[c]!=0)known++;
        }
    }
    /** Cache slot of the block column, -1 while its chunk is unloaded. The colour is the top block's; the height is the
     *  ground below leaves and trunks, so relief and contours ignore the tree tops. */
    private int column(Minecraft mc,int x,int z){
        int slot=(x&SLOTS-1)*SLOTS+(z&SLOTS-1);
        long at=(long)x<<32|z&0xFFFFFFFFL;
        if(key[slot]==at&&(stamp[slot]==pass||(z&3)!=(pass&3)))return slot;
        var chunk=mc.level.getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk==null){key[slot]=Long.MIN_VALUE;return -1;}
        int min=mc.level.getMinBuildHeight(), top=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15), found=0, canopy=0;
        for(int dy=0;dy<32&&top-dy>=min;dy++){
            probe.set(x,top-dy,z);
            var st=chunk.getBlockState(probe);
            if(st.getFluidState().is(FluidTags.WATER)){found=canopy!=0?canopy:MapPaint.WATER;top-=dy;break;}
            if(st.isAir()||!st.blocksMotion())continue;
            int col=st.getMapColor(mc.level,probe).col;
            if(col==0)continue;
            if(st.is(BlockTags.LEAVES)||st.is(BlockTags.LOGS)){
                if(canopy==0)canopy=col|MapPaint.CANOPY;
                continue;
            }
            found=canopy!=0?canopy:col;top-=dy;break;
        }
        if(found==0)found=canopy;
        key[slot]=at;stamp[slot]=pass;colour[slot]=found;height[slot]=found==0?0:top;
        return slot;
    }
}
