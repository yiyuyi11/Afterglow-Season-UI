import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Rebuild with java EventIcons.java assets/apricityui/apricity/afterglow */
class EventIcons {
    static final int S=12, N=48;
    static void poly(Graphics2D g, int... xy){
        Polygon p=new Polygon();
        for(int j=0;j<xy.length;j+=2)p.addPoint(xy[j],xy[j+1]);
        g.fillPolygon(p);
    }
    public static void main(String[] args)throws Exception{
        for(int n=0;n<4;n++){
            var large=new BufferedImage(S*N,S*N,BufferedImage.TYPE_INT_ARGB_PRE);
            var g=large.createGraphics();
            g.scale(S*N/72.,S*N/72.);
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(3f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            switch(n){
                case 0->{
                    g.setColor(new Color(0xc9fdff));g.drawOval(14,14,44,44);
                    g.setColor(Color.WHITE);
                    for(int i=0;i<4;i++){g.drawLine(36,5,36,19);g.rotate(Math.PI/2,36,36);}
                    poly(g,36,21,46,47,36,40,26,47);
                }
                case 1->{
                    g.setColor(new Color(0xc09afa));poly(g,10,18,36,8,62,18,54,48,36,63,18,48);
                    g.setColor(new Color(0x26222d));poly(g,16,22,36,14,56,22,49,44,36,55,23,44);
                    g.setColor(Color.WHITE);poly(g,36,23,43,35,36,44,29,35);
                }
                case 2->{
                    g.setColor(new Color(0xffc764));poly(g,36,5,62,21,62,51,36,67,10,51,10,21);
                    g.setColor(new Color(0x33271c));g.drawLine(11,21,61,51);g.drawLine(11,51,61,21);g.drawLine(36,36,36,66);
                }
                case 3->{
                    g.setStroke(new BasicStroke(4));g.drawRect(14,11,44,50);
                    g.drawLine(23,26,49,26);g.drawLine(23,36,46,36);g.drawLine(23,46,39,46);
                }
            }
            g.dispose();
            var small=new BufferedImage(N,N,BufferedImage.TYPE_INT_ARGB);
            for(int x=0;x<N;x++)for(int y=0;y<N;y++){
                int a=0,r=0,b=0,v=0;
                for(int i=0;i<S;i++)for(int j=0;j<S;j++){
                    int c=large.getRGB(x*S+i,y*S+j);
                    if((c>>>24)==0)continue;
                    a++;r+=c>>16&255;v+=c>>8&255;b+=c&255;
                }
                if(a>0)small.setRGB(x,y,((255*a+S*S/2)/(S*S)<<24)|(r/a<<16)|(v/a<<8)|b/a);
            }
            ImageIO.write(small,"png",new File(args[0],"event-icon-"+n+".png"));
        }
    }
}
