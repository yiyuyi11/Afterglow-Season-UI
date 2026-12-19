import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.geom.*;
import java.io.File;
import java.util.Locale;

class OrbitOutline {
 public static void main(String[] args) throws Exception {
  Font font=Font.createFont(Font.TRUETYPE_FONT,new File(args[0])).deriveFont(264f);
  var vector=font.createGlyphVector(new FontRenderContext(null,true,true),args.length>1?args[1]:"AFTERGLOW");
  var path=new Path2D.Double();
  for(int i=0;i<vector.getNumGlyphs();i++)path.append(vector.getGlyphOutline(i,-10.5f*i,0),false);
  var bounds=path.getBounds2D();
  var transform=AffineTransform.getTranslateInstance(2-bounds.getMinX(),2-bounds.getMinY());
  var out=new StringBuilder();
  double[] xy=new double[6];
  for(var it=path.getPathIterator(transform);!it.isDone();it.next()){
   int op=it.currentSegment(xy);
   out.append("MLQCZ".charAt(op));
   for(int j=0;j<(new int[]{2,2,4,6,0})[op];j++)out.append(String.format(Locale.ROOT,"%.2f ",xy[j]));
  }
  System.out.printf(Locale.ROOT,"<svg class=\"outline\" viewBox=\"0 0 %.1f %.1f\" fill=\"none\"><path stroke=\"#ffffff\" stroke-width=\"1.5\" d=\"%s\"/></svg>",bounds.getWidth()+4,bounds.getHeight()+4,out);
 }
}