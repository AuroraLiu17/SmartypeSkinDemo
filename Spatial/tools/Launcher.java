import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.File;

/** Source for the orthographic Android icon and the matching two signed-distance
 * layers used by the Spatial launcher. All geometry is analytic, in 1024 px units. */
class Launcher {
    static final String DIR="app/src/main/res/";
    static final int N=1024;
    static double sat(double n) { return Math.max(0,Math.min(1,n)); }
    static int mix(int a,int b,double v) {
        int c=0;
        for(int i=0;i<24;i+=8) {
            int x=(a>>i)&255, y=(b>>i)&255;
            c|=((int)Math.round(x+(y-x)*sat(v)))<<i;
        }
        return c;
    }
    static int alpha(int c,double d) { return (int)Math.round(255*sat(.5-d))<<24 | c; }
    static int field(double d) { return (int)Math.round(255*sat(-d/32))*0x01010101; }
    static double box(double x,double y,double w,double h,double r) {
        double u=Math.abs(x)-w+r, v=Math.abs(y)-h+r;
        return Math.hypot(Math.max(0,u),Math.max(0,v))+Math.min(0,Math.max(u,v))-r;
    }
    static double star(double x,double y) {
        return (Math.sqrt(Math.abs(x)/31)+Math.sqrt(Math.abs(y)/35)-1)*23;
    }
    static BufferedImage layer() { return new BufferedImage(N,N,BufferedImage.TYPE_INT_ARGB); }
    static void write(BufferedImage b,String path) throws Exception {
        if(!ImageIO.write(b,"png",new File(DIR+path+".png"))) throw new IllegalStateException();
    }
    public static void main(String[] args) throws Exception {
        BufferedImage bg=layer(), fg=layer(), sd0=layer(), sd1=layer(), icon=layer(), flat=layer();
        for(int j=0;j<N;j++) for(int i=0;i<N;i++) {
            double x=i+.5-512, y=j+.5-512, rad=Math.hypot(x,y);
            double outline=rad-512;
            int base=mix(0x1D3051,0x0B142B,(y+420)/830);
            base=mix(base,0x235683, .50*sat(1-Math.hypot(x+180,y+290)/440));
            double plate=box(x,y-4,309,219,88);
            base=mix(base,0x162135,sat(.5-plate));
            base=mix(base,0x6083B3,.64*sat(2-Math.abs(plate+4)));
            base=mix(base,0x32D1DB,.70*Math.exp(-Math.pow(box(x,y-141,209,29,26)/83,2)));
            int nearest=(int)Math.round(x/178);
            nearest=Math.max(-1,Math.min(1,nearest));
            double cx=x-nearest*178;
            boolean space=y>=77;
            double cy=space?y-137:y+52;
            double w=space?253:75, h=space?42:101, r=space?27:39;
            double d=box(space?x:cx,cy,w,h,r);
            double face=box(space?x:cx,cy+12,w,h-12,r);
            boolean special=!space && nearest==1;
            int top=space?0xADFFF2:special?0xFFF7A1:0xFFFFFF;
            int end=space?0x45EDDF:special?0xFFAD31:0xC8DCF8;
            int edge=space?0x169DAD:special?0xDB6E15:0x7293B9;
            int cap=mix(edge,mix(top,end,(cy+h)/(h*1.84)),sat(.5-face));
            cap=mix(cap,0xFFFFFF,.55*sat(2.4-Math.abs(face+4)));
            if (special) cap=mix(cap,0x673619,sat(.5-star(cx,cy+12)));
            if (space) cap=mix(cap,0x168F9B,.88*sat(.5-box(x,cy+10,79,6,6)));
            if (!space && !special) cap=mix(cap,0x6A8FB4,.85*sat(.5-box(cx,cy+52,28,7,7)));
            base=mix(base,0x040F28,.7*sat(1-Math.max(0,d)/19)*sat(.55+cy/h));
            int merged=mix(base,cap,sat(.5-d));
            bg.setRGB(i,j,alpha(base,outline));
            fg.setRGB(i,j,alpha(cap,d));
            sd0.setRGB(i,j,field(outline));
            sd1.setRGB(i,j,field(d));
            icon.setRGB(i,j,alpha(merged,outline));
            flat.setRGB(i,j,0xff000000|merged);
        }
        write(icon,"mipmap-xxxhdpi/ic_spatial_launcher");
        write(flat,"drawable/ic_launcher_foreground");
        write(bg,"drawable/icon_3d_layer_0");
        write(fg,"drawable/icon_3d_layer_1");
        write(sd0,"drawable/icon_3d_sdf_0");
        write(sd1,"drawable/icon_3d_sdf_1");
    }
}
