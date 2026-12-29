import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import javax.imageio.ImageIO;
import net.minecraft.client.render.world.WorldRenderer;
import net.minecraft.entity.mob.MobEntity;
import org.lwjgl.BufferUtils;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL13.*;
import static org.lwjgl.opengl.GL14.glMultiDrawArrays;
import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL30.GL_RG32UI;
import static org.lwjgl.opengl.GL31.*;

/** Disposable desktop driver. The product never reads this data or replaces a provider. */
final class HorizonLab extends WorldRenderer {
    private static final int REGION = 8;
    private final RouteClient client;
    private final int full, across, texture, buffer, program, eye, marker;
    private final int[] start, length;
    private final IntBuffer first, size;
    private int radius, draws, visible, trace;
    private boolean all;
    private final ByteBuffer[] shots=new ByteBuffer[5];

    HorizonLab(RouteClient game, Path path) throws IOException {
        super(game,game.textureManager);
        client=game;
        long fileSize=Files.size(path);
        if (fileSize<16 || fileSize>64*1024*1024) throw new IOException("Invalid map length");
        ByteBuffer src=ByteBuffer.wrap(Files.readAllBytes(path)).order(ByteOrder.LITTLE_ENDIAN);
        if (src.getInt()!=0x31485242) throw new IOException("Wrong horizon version");
        full=src.getInt();
        if ((full!=128 && full!=256) || src.getInt()!=REGION || src.getInt()!=777777)
            throw new IOException("Wrong extent or fixture");
        across=2*full/REGION;
        int groups=across*across;
        start=new int[groups]; length=new int[groups];
        first=BufferUtils.createIntBuffer(groups);
        size=BufferUtils.createIntBuffer(groups);
        ByteBuffer quads=BufferUtils.createByteBuffer(src.remaining());
        for (int i=0;i<groups;i++) {
            int n=src.getInt();
            if (n<0 || n>5*REGION*REGION*256 || n>src.remaining()/8)
                throw new IOException("Invalid group size");
            start[i]=quads.position()/2;
            length[i]=4*n;
            quads.put(src.array(),src.position(),n*8);
            src.position(src.position()+n*8);
        }
        if (src.hasRemaining() || quads.position()==0 || quads.position()/8>glGetInteger(GL_MAX_TEXTURE_BUFFER_SIZE))
            throw new IOException("Invalid or unsupported mesh");
        quads.flip();
        int prev=glGetInteger(GL_TEXTURE_BINDING_BUFFER), binding=glGetInteger(GL_TEXTURE_BUFFER);
        glFinish();
        long before=System.nanoTime();
        buffer=glGenBuffers();
        texture=glGenTextures();
        glBindBuffer(GL_TEXTURE_BUFFER,buffer);
        glBufferData(GL_TEXTURE_BUFFER,quads,GL_STATIC_DRAW);
        glBindTexture(GL_TEXTURE_BUFFER,texture);
        glTexBuffer(GL_TEXTURE_BUFFER,GL_RG32UI,buffer);
        glBindTexture(GL_TEXTURE_BUFFER,prev);
        glBindBuffer(GL_TEXTURE_BUFFER,binding);
        glFinish();
        System.out.println("HORIZON radius="+full+" bytes="+quads.limit()+" uploadNS="+(System.nanoTime()-before));
        program=glCreateProgram();
        shader(GL_VERTEX_SHADER,VERTEX);
        shader(GL_FRAGMENT_SHADER,FRAGMENT);
        glLinkProgram(program);
        IntBuffer ok=BufferUtils.createIntBuffer(4);
        glGetProgram(program,GL_LINK_STATUS,ok);
        if (ok.get(0)==0) throw new IOException(glGetProgramInfoLog(program,4096));
        eye=glGetUniformLocation(program,"eye");
        marker=glGetUniformLocation(program,"marker");
        int old=glGetInteger(GL_CURRENT_PROGRAM);
        glUseProgram(program);
        glUniform1i(glGetUniformLocation(program,"data"),0);
        glUseProgram(old);
        check();
    }

    private void shader(int kind,String code) throws IOException {
        int id=glCreateShader(kind);
        glShaderSource(id,code);
        glCompileShader(id);
        IntBuffer ok=BufferUtils.createIntBuffer(4);
        glGetShader(id,GL_COMPILE_STATUS,ok);
        if(ok.get(0)==0) throw new IOException(glGetShaderInfoLog(id,4096));
        glAttachShader(program,id);
        glDeleteShader(id);
    }

    private static void check() {
        int code=glGetError();
        if(code!=GL_NO_ERROR) throw new IllegalStateException("Horizon GL error "+code);
    }

    // The camera sweep stays within +/- 20 degrees of the horizon. Enclose the horizontal
    // field in a wider cone. Replay every witness without region rejection as a control.
    private void select(MobEntity camera) {
        first.clear();
        size.clear();
        double yaw=Math.toRadians(camera.yaw), fx=-Math.sin(yaw), fz=Math.cos(yaw);
        int half=REGION*8, extent=radius*16;
        for (int i=0;i<start.length;i++) {
            int x=(i%across*REGION-full)*16+half, z=(i/across*REGION-full)*16+half;
            int r=Math.max(Math.abs(x),Math.abs(z));
            if (r<128 || r>=extent || length[i]==0) continue;
            double dx=x-camera.x,dz=z-camera.z;
            if (!all && Math.abs(camera.pitch)<=20 &&
                    (dx*fx+dz*fz)*3.5+half*6 < Math.abs(dx*fz-dz*fx)) continue;
            first.put(start[i]);
            size.put(length[i]);
        }
        first.flip();
        size.flip();
        visible=first.remaining();
    }

    @Override public int render(MobEntity camera,int pass,double delta) {
        if (pass==0 && radius>0) {
            select(camera);
            int old=glGetInteger(GL_CURRENT_PROGRAM), active=glGetInteger(GL_ACTIVE_TEXTURE);
            glActiveTexture(GL_TEXTURE0);
            int prev=glGetInteger(GL_TEXTURE_BINDING_BUFFER);
            glPushAttrib(GL_ENABLE_BIT|GL_DEPTH_BUFFER_BIT|GL_COLOR_BUFFER_BIT);
            try {
                glDisable(GL_CULL_FACE);
                glDisable(GL_ALPHA_TEST);
                glDisable(GL_BLEND);
                glEnable(GL_DEPTH_TEST);
                glDepthFunc(GL_LEQUAL);
                glDepthMask(true);
                glUseProgram(program);
                glBindTexture(GL_TEXTURE_BUFFER,texture);
                glUniform3f(eye,full*16+(float)camera.x,(float)camera.y,full*16+(float)camera.z);
                glUniform1f(marker,trace==0?0:(radius-16)*16);
                glMultiDrawArrays(GL_QUADS,first,size);
                // This driver draws between sky and opaque terrain. The near renderer
                // uses a different depth projection and owns the next depth pass.
                glClear(GL_DEPTH_BUFFER_BIT);
                draws++;
            } finally {
                glUseProgram(old);
                glBindTexture(GL_TEXTURE_BUFFER,prev);
                glActiveTexture(active);
                glPopAttrib();
            }
        }
        if (radius==0) return super.render(camera,pass,delta);
        glPushAttrib(GL_FOG_BIT);
        try {
            glFogf(GL_FOG_END,430f);
            return super.render(camera,pass,delta);
        } finally { glPopAttrib(); }
    }

    private static final String VERTEX=
        "#version 330 compatibility\n"+
        "uniform usamplerBuffer data; uniform vec3 eye; out vec3 tint; out vec3 rel;\n"+
        "void main(){uvec2 q=texelFetch(data,gl_VertexID>>2).xy; uint a=q.y; int d=int(a>>28u);"+
        "float stepSize=float(1<<int((a>>24u)&15u)); float y=float(a&255u), low=float((a>>8u)&255u);"+
        "int id=int((a>>16u)&255u); int c=gl_VertexID&3; float u=(c==1||c==2)?1.:0.; float v=c>=2?1.:0.;"+
        "vec3 p=vec3(q.x&65535u,y,q.x>>16u);"+
        "if(d==0)p.xz+=vec2(u,v)*stepSize; else {p.y=mix(low,y,v);"+
        "if(d<=2){p.z+=u*stepSize;if(d==2)p.x+=1.;}else{p.x+=u*stepSize;if(d==4)p.z+=1.;}}"+
        "rel=p-eye; gl_Position=gl_ModelViewProjectionMatrix*vec4(rel,1.);"+
        "gl_Position.z=gl_Position.w-2.;"+
        "vec3 m=vec3(.39,.54,.24);"+
        "if(id==8||id==9)m=vec3(.15,.24,.61);else if(id==12)m=vec3(.86,.81,.59);"+
        "else if(id==78||id==80)m=vec3(.95,.98,1.);else if(id==79)m=vec3(.63,.78,.98);"+
        "else if(id==18||id==17)m=vec3(.20,.39,.18);else if(id==1||id==13)m=vec3(.48,.48,.48);"+
        "else if(id==3)m=vec3(.53,.38,.26);"+
        "if(d!=0&&(id==78||id==80))m=vec3(.60,.61,.63);tint=m*(d==0?.93:d<3?.69:.84)*clamp(.98+(y-64.)*.004,.82,1.15);}";
    private static final String FRAGMENT=
        "#version 330 compatibility\n"+
        "in vec3 tint; in vec3 rel; uniform float marker; out vec4 color;"+
        "void main(){float r=max(abs(rel.x),abs(rel.z));float haze=.29+.55*smoothstep(120.,3500.,length(rel));"+
        "vec2 xy=floor(rel.xz*2.);float grain=fract(52.982*fract(dot(xy,vec2(.06711,.0058388))))-.5;"+
        "vec3 m=tint*(1.+grain*.12*(1.-smoothstep(140.,420.,r)));"+
        "color=marker>0.&&r>=marker?vec4(1.,0.,1.,1.):vec4(mix(m,gl_Fog.color.rgb,haze),1.);}";

    private void pose(float yaw, float pitch, double y) {
        client.player.lastY=client.player.prevY=client.player.y=y;
        client.player.lastYaw=client.player.yaw=yaw;
        client.player.lastPitch=client.player.pitch=pitch;
    }

    private long frame(int extent) {
        radius=extent;
        int previous=draws;
        long before=System.nanoTime();
        client.drawFrame();
        glFinish();
        long ns=System.nanoTime()-before;
        if (draws-previous!=(extent==0?0:1)) throw new AssertionError("Missing or repeated horizon pass");
        check();
        return ns;
    }

    private ByteBuffer pixels(int extent,int slot) {
        frame(extent);
        int w=client.width,h=client.height;
        if (shots[slot]==null) shots[slot]=BufferUtils.createByteBuffer(w*h*4);
        ByteBuffer b=shots[slot];
        glReadPixels(0,0,w,h,GL_RGBA,GL_UNSIGNED_BYTE,b);
        check();
        return b;
    }

    private void image(ByteBuffer b,String name) throws IOException {
        int w=client.width,h=client.height;
        BufferedImage out=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        ByteBuffer rgb=b.duplicate().order(ByteOrder.BIG_ENDIAN);
        for(int y=0;y<h;y++) for(int x=0;x<w;x++)
            out.setRGB(x,h-y-1,rgb.getInt((y*w+x)*4) >>> 8);
        ImageIO.write(out,"png",Paths.get(name+".png").toFile());
    }

    private static int changed(ByteBuffer a,ByteBuffer b) {
        int n=0;
        for (int i=0;i<a.limit();i+=4) if (a.getInt(i)!=b.getInt(i)) n++;
        return n;
    }

    private void witness(int extent,int i) throws Exception {
        pose(45*i, i%2==0?6:12, i%2==0?105:180);
        for (int j=0;j<18;j++) frame(0);
        ByteBuffer before=pixels(0,0);
        all=true;
        ByteBuffer complete=pixels(extent,1);
        all=false;
        ByteBuffer actual=pixels(extent,2);
        trace=1;
        ByteBuffer tagged=pixels(extent,3);
        trace=0;
        ByteBuffer after=pixels(0,4);
        int far=changed(actual,tagged), delta=changed(before,actual);
        System.out.println("VIEW "+extent+" "+i+" regions="+visible+" changed="+delta+" outer="+far+
            " control="+changed(before,after)+" cull="+changed(complete,actual));
        if (i<2 || i==5) {
            image(before,"near"+i);
            image(actual,"far"+extent+"-"+i);
        }
        if (!before.equals(after) || !complete.equals(actual) || delta==0)
            throw new AssertionError("Invalid paired image");
        if (far==0) throw new AssertionError("Missing outer ring");
    }

    void run() throws Exception {
        client.options.hideGui=true;
        // Let the client converge its sky brightness before the paused comparisons.
        for(int i=0;i<80;i++) client.gameRenderer.tick();
        pose(0,8,120);
        for(int i=0;i<360;i++) frame(0);
        int[] arms=full==128 ? new int[]{0,128} : new int[]{0,128,256};
        for (int extent:arms) if (extent>0)
            for(int i=0;i<8;i++) witness(extent,i);
        int count=Integer.getInteger("scene.count",600);
        if (count<6 || count>10000 || count%6!=0) throw new IllegalArgumentException("Use 6 to 9996 frames in groups of six");
        long[][] elapsed=new long[arms.length][count];
        for(int i=-90;i<count;i++){
            pose(i*360f/count,8,120);
            for(int j=0;j<arms.length;j++){
                int step=arms.length==3 && Math.floorMod(i,6)>=3 ? -j : j;
                int a=Math.floorMod(i+step,arms.length);
                long ns=frame(arms[a]);
                if (i>=0) elapsed[a][i]=ns;
            }
        }
        for(int a=0;a<arms.length;a++){
            long sum=0;
            int over=0;
            for(int i=0;i<count;i++) {
                long ns=elapsed[a][i];
                sum+=ns;
                if(ns>16666667L) over++;
                System.out.println("HFRAME "+arms[a]+" "+i+" "+ns);
            }
            long[] ns=elapsed[a];
            Arrays.sort(ns);
            System.out.println("RESULT radius="+arms[a]+" n="+count+" fps="+(1e9*count/sum)+
                " median="+((ns[count/2]+ns[count/2-1])/2)+" p95="+ns[(int)Math.ceil(.95*count)-1]+
                " p99="+ns[(int)Math.ceil(.99*count)-1]+" max="+ns[count-1]+" above16ms="+over);
        }
        glDeleteTextures(texture);
        glDeleteBuffers(buffer);
        glDeleteProgram(program);
        check();
        System.out.println("HORIZON_COMPLETE "+draws);
    }
}
