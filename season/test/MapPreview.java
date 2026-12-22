package dev.afterglow.ui;

import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Draws the HUD minimap over synthetic terrain with the game's own MapPaint, for test/preview/hud*.json.
 *  From season/: javac -d /tmp/map ui/MapPaint.java test/MapPreview.java
 *                java -Djava.awt.headless=true -cp /tmp/map dev.afterglow.ui.MapPreview test/preview
 *  Writes terrain.png, terrain-edge.png (half of the chunks missing) and terrain-radar.png (the radar page's detail), and
 *  checks that terrain holds still under the sliding lattice. */
final class MapPreview {
    private static double hash(int x,int z){double s=Math.sin(x*127.1+z*311.7)*43758.5453;return s-Math.floor(s);}
    private static double noise(double x,double z){
        int i=(int)Math.floor(x), j=(int)Math.floor(z);
        double u=x-i, v=z-j;u=u*u*(3-2*u);v=v*v*(3-2*v);
        return (hash(i,j)*(1-u)+hash(i+1,j)*u)*(1-v)+(hash(i,j+1)*(1-u)+hash(i+1,j+1)*u)*v;
    }
    private static int[][] world(int ox,int oz,boolean edge){
        int n=MapPaint.GRID;
        int[] rgb=new int[n*n], y=new int[n*n];
        for(int j=0;j<n;j++)for(int i=0;i<n;i++){
            int c=j*n+i, x=ox+i, z=oz+j;
            if(!MapPaint.DISC[c]||edge&&Math.floorDiv(x,16)>=4)continue;
            double e=noise(x/34.+3,z/34.+7)*.66+noise(x/13.,z/13.)*.26+noise(x/4.,z/4.)*.08;
            y[c]=(int)Math.round(40+e*62);
            if(e<.40){y[c]=65;rgb[c]=MapPaint.WATER;}
            else if(e<.43)rgb[c]=0xF7E9A3;
            else if(e>.70)rgb[c]=0x707070;
            else if(noise(x/9.+40,z/9.)>.60&&hash(x,z)>.12)rgb[c]=0x007C00|MapPaint.CANOPY;
            else rgb[c]=0x7FB238;
        }
        return new int[][]{rgb,y};
    }
    private static BufferedImage radar(){
        var image=new BufferedImage(512,512,BufferedImage.TYPE_INT_ARGB);
        var g=image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        var cells=world(0,0,false);
        var paint=new MapPaint(5);
        paint.terrain(cells[0],cells[1],70);
        paint.ground(g,512,512,.5,.5);
        paint.waypoint(g,300,120,new Color(0xFCEA00));
        MapPaint.pointer(g,256+Math.cos(2.6)*243,256+Math.sin(2.6)*243,2.6,new Color(0x24BAFC));
        MapPaint.heading(g,256,256,2.3);
        g.dispose();
        return image;
    }
    private static BufferedImage draw(int[][] cells,double fx,double fz,boolean marks){
        var image=new BufferedImage(256,256,BufferedImage.TYPE_INT_ARGB);
        var g=image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        var paint=new MapPaint(2);
        paint.terrain(cells[0],cells[1],70);
        paint.ground(g,256,256,fx,fz);
        if(marks){
            MapPaint.creature(g,96,150,MapPaint.OTHER);MapPaint.creature(g,102,158,MapPaint.OTHER);MapPaint.creature(g,176,196,MapPaint.OTHER);
            MapPaint.creature(g,170,92,MapPaint.HOSTILE);MapPaint.creature(g,186,104,MapPaint.HOSTILE);
            MapPaint.creature(g,92,84,MapPaint.PLAYER);
            paint.waypoint(g,150,60,new Color(0xFCEA00));
            MapPaint.pointer(g,128+Math.cos(2.6)*118,128+Math.sin(2.6)*118,2.6,new Color(0x24BAFC));
        }
        g.dispose();
        return image;
    }
    public static void main(String[] args)throws Exception{
        ImageIO.write(draw(world(0,0,false),.5,.5,true),"png",new File(args[0],"terrain.png"));
        ImageIO.write(draw(world(0,0,true),.5,.5,true),"png",new File(args[0],"terrain-edge.png"));
        ImageIO.write(radar(),"png",new File(args[0],"terrain-radar.png"));
        // One cell east: the lattice moves by one, the picture must move by exactly one cell and not re-shade.
        var a=draw(world(0,0,false),.999999,.5,false);
        var b=draw(world(1,0,false),0,.5,false);
        int worst=0;
        for(int v=60;v<196;v++)for(int u=60;u<196;u++)for(int s=0;s<24;s+=8)
            worst=Math.max(worst,Math.abs((a.getRGB(u,v)>>s&255)-(b.getRGB(u,v)>>s&255)));
        if(worst>3)throw new AssertionError("terrain shimmers when the lattice steps: "+worst);
        var paint=new MapPaint(2);
        paint.terrain(world(0,0,false)[0],world(0,0,false)[1],70);
        if(paint.stale(75)||!paint.stale(76)||!paint.stale(-64))throw new AssertionError("height anchor");
        paint.terrain(new int[MapPaint.GRID*MapPaint.GRID],new int[MapPaint.GRID*MapPaint.GRID],70);
        var cells=world(0,0,false);
        long t=System.nanoTime();
        for(int k=0;k<200;k++)paint.terrain(cells[0],cells[1],70);
        System.out.printf("PASS minimap: lattice step differs by %d/255, terrain rebuild %.2f ms%n",worst,(System.nanoTime()-t)/200e6);
    }
}
