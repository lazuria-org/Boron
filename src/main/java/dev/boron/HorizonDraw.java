package dev.boron;

import java.nio.IntBuffer;
import java.nio.FloatBuffer;
import org.lwjgl.BufferUtils;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL13.*;
import static org.lwjgl.opengl.GL14.glMultiDrawArrays;
import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL30.GL_R32UI;
import static org.lwjgl.opengl.GL31.*;

/** Render-thread owner. Never draws unknown cells or a previous tenant of a ring slot. */
final class HorizonDraw {
    private static final int LIMIT=HorizonMap.LIMIT, WORDS=HorizonMap.WORDS;
    private static final int BUDGET=8;
    private final IntBuffer staging=BufferUtils.createIntBuffer(WORDS*BUDGET);
    private final IntBuffer starts=BufferUtils.createIntBuffer(LIMIT);
    private final IntBuffer lengths=BufferUtils.createIntBuffer(LIMIT);
    private final HorizonMap.Region[] resident=new HorizonMap.Region[LIMIT];
    private final boolean[] uploaded=new boolean[LIMIT];
    private final FloatBuffer model=BufferUtils.createFloatBuffer(16);
    private final FloatBuffer projection=BufferUtils.createFloatBuffer(16);
    private final double[] planes=new double[16];
    private final HorizonMap map;
    private int buffer, texture, program, origin, fraction, cutoff, residents;
    long draws, cells, bytes, transfers;
    boolean failed;

    HorizonDraw(HorizonMap map) { this.map=map; }

    // Three camera-facing quads per cell. All arithmetic before subtracting
    // the camera's integral part is integral even at large world coordinates.
    private static final String VERTEX =
        "#version 400 compatibility\n"+
        "uniform usamplerBuffer cells; uniform ivec2 origin; uniform vec3 fraction;\n"+
        "out vec3 rel; flat out vec3 tint, distantTint; out vec2 uv, distantUV; flat out float blend;\n"+
        "uint word(int i){return texelFetch(cells,i).r;}\n"+
        "vec3 rgb(uint a){return vec3((a>>16u)&31u,(a>>21u)&63u,(a>>27u)&31u)/vec3(31,63,31);}\n"+
        "vec2 atlasUV(uint a,vec2 q){return (vec2((a>>8u)&15u,(a>>12u)&15u)+.04+.92*q)/16.;}\n"+
        "void main(){\n"+
        "int k=gl_VertexID/12; int page=(k/"+WORDS+")*"+WORDS+"; int i=k-page-2;\n"+
        "uint a=word(k); if(a==0u){gl_Position=vec4(2,2,2,1);return;}\n"+
        "ivec2 base=ivec2(word(page),word(page+1))*128-origin;\n"+
        "bool farCell=i>=1024; int chunk=farCell?i-1024:i/16; int size=farCell?16:4;\n"+
        // Reach the coarse height and atlas coordinates before replacing the grid.
        "vec2 d=abs(vec2(base)+64.-fraction.xz);\n"+
        "blend=farCell?0.:smoothstep(544.,760.,max(d.x,d.y));\n"+
        "uint peak=blend>0.?word(page+1026+chunk):a;\n"+
        "base+=ivec2(chunk%8,chunk/8)*16;\n"+
        "if(!farCell)base+=ivec2(i%4,(i/4)%4)*4;\n"+
        "int face=(gl_VertexID/4)%3, c=gl_VertexID%4;\n"+
        "float u=(c==1||c==2)?1.:0., v=c>=2?1.:0.;\n"+
        "vec3 p=vec3(base.x,mix(float(a&255u),float(peak&255u),blend),base.y);\n"+
        "if(face==0)p.xz+=vec2(u,v)*float(size);\n"+
        "else{ivec2 side=face==1?ivec2(base.x<0?1:-1,0):ivec2(0,base.y<0?1:-1);\n"+
        "ivec2 local=ivec2(chunk%8,chunk/8);\n"+
        "if(!farCell)local=local*4+ivec2(i%4,(i/4)%4); local+=side;\n"+
        "float low=0.; int limit=farCell?8:32;\n"+
        "if(min(local.x,local.y)>=0 && max(local.x,local.y)<limit){\n"+
        "int adj=farCell ? 1024+local.y*8+local.x : (local.y/4*8+local.x/4)*16+(local.y%4)*4+local.x%4;\n"+
        "low=float(word(page+2+adj)&255u);\n"+
        "if(low>0.&&blend>0.)low=mix(low,float(word(page+1026+adj/16)&255u),blend);}\n"+
        "p.y=mix(min(low,p.y),p.y,v); if(face==1){p.x+=base.x<0?float(size):0.;p.z+=u*size;}\n"+
        "else{p.z+=base.y<0?float(size):0.;p.x+=u*size;}}\n"+
        "rel=p-fraction; gl_Position=gl_ModelViewProjectionMatrix*vec4(rel,1.);\n"+
        "gl_Position.z=gl_Position.w-.04;\n"+
        "float shade=face==0?1.:face==1?.67:.81; tint=rgb(a)*shade; distantTint=rgb(peak)*shade;\n"+
        "uv=atlasUV(a,vec2(u,1.-v)); vec2 q=(vec2(i%4,(i/4)%4)+vec2(u,v))*.25;\n"+
        "distantUV=atlasUV(peak,vec2(face==1?q.y:q.x,1.-(face==0?q.y:v)));}\n";
    private static final String FRAGMENT =
        "#version 400 compatibility\n"+
        "uniform sampler2D atlas; uniform float cutoff; in vec3 rel; flat in vec3 tint, distantTint;\n"+
        "in vec2 uv,distantUV; flat in float blend;\n"+
        "out vec4 color; void main(){\n"+
        "float r=max(abs(rel.x),abs(rel.z)); if(r<cutoff||r>=4096.)discard;\n"+
        "vec3 t=texture2D(atlas,uv).rgb*tint;\n"+
        "if(blend>0.)t=mix(t,texture2D(atlas,distantUV).rgb*distantTint,blend);\n"+
        "float fog=.29+.71*smoothstep(cutoff,4096.,r);\n"+
        "color=vec4(mix(t,gl_Fog.color.rgb,fog),1.);}\n";

    private boolean open() {
        if (glGetInteger(GL_MAX_TEXTURE_BUFFER_SIZE)<LIMIT*WORDS) return false;
        program=glCreateProgram();
        IntBuffer ok=BufferUtils.createIntBuffer(4);
        if (program==0 || !TerrainBatch.attach(program,GL_VERTEX_SHADER,VERTEX,ok) ||
                !TerrainBatch.attach(program,GL_FRAGMENT_SHADER,FRAGMENT,ok)) return false;
        glLinkProgram(program);
        glGetProgram(program,GL_LINK_STATUS,ok);
        if (ok.get(0)==0) return false;
        origin=glGetUniformLocation(program,"origin");
        fraction=glGetUniformLocation(program,"fraction");
        cutoff=glGetUniformLocation(program,"cutoff");
        glUseProgram(program);
        glUniform1i(glGetUniformLocation(program,"atlas"),0);
        glUniform1i(glGetUniformLocation(program,"cells"),1);
        buffer=glGenBuffers();
        texture=glGenTextures();
        if (buffer==0 || texture==0) return false;
        glBindBuffer(GL_TEXTURE_BUFFER,buffer);
        glBufferData(GL_TEXTURE_BUFFER,4L*WORDS*LIMIT,GL_DYNAMIC_DRAW);
        glGetBufferParameter(GL_TEXTURE_BUFFER,GL_BUFFER_SIZE,ok);
        if (ok.get(0)!=4*WORDS*LIMIT) return false;
        glBindTexture(GL_TEXTURE_BUFFER,texture);
        glTexBuffer(GL_TEXTURE_BUFFER,GL_R32UI,buffer);
        return true;
    }

    private void upload() {
        // Adjacent pages share a single driver call. Never include a skipped or stale page.
        int left=BUDGET;
        while (left>0 && map.pending()!=0) {
            HorizonMap.Region r=map.take();
            int first=r.slot;
            staging.clear();
            for (;;) {
                staging.put(r.data);
                if (!uploaded[r.slot]) {
                    resident[residents++]=r;
                    uploaded[r.slot]=true;
                }
                map.uploads++;
                if (--left==0 || !map.nextSlot(r.slot+1)) break;
                r=map.take();
            }
            staging.flip();
            bytes+=4L*staging.remaining();
            glBufferSubData(GL_TEXTURE_BUFFER,4L*first*WORDS,staging);
            transfers++;
        }
    }

    // Only lateral planes apply. The vertex shader supplies its own depth.
    private void frustum(double x,double y,double z) {
        glGetFloat(GL_MODELVIEW_MATRIX,model);
        glGetFloat(GL_PROJECTION_MATRIX,projection);
        for (int p=0;p<4;p++) {
            int base=4*p, axis=p/2;
            for (int c=0;c<4;c++) {
                double value=0;
                for (int k=0;k<4;k++) value+=model.get(4*c+k)*
                        (projection.get(4*k+3)+(p%2==0?1:-1)*projection.get(4*k+axis));
                planes[base+c]=value;
            }
            double a=planes[base], b=planes[base+1], d=planes[base+2];
            planes[base+3]+=65*(Math.abs(a)+Math.abs(b)+Math.abs(d))-a*x+b*(64-y)-d*z;
        }
    }

    private boolean visible(int x,int z) {
        for (int i=0;i<16;i+=4)
            if (planes[i]*x+planes[i+2]*z+planes[i+3]<0) return false;
        return true;
    }

    private void select(int x,int z,int near) {
        starts.clear();
        lengths.clear();
        for (int j=0;j<residents;j++) {
            HorizonMap.Region r=resident[j];
            if (r.queued || r.known==0) continue;
            int dx=Math.abs(r.x()*128+64-x), dz=Math.abs(r.z()*128+64-z);
            int d=Math.max(dx,dz);
            if (d+65<near || d-65>4096 || !visible(r.x()*128+64,r.z()*128+64)) continue;
            boolean coarse=d>=768;
            int first=r.slot*WORDS+2+(coarse?HorizonMap.NEAR:0);
            int count=coarse ? HorizonMap.FAR : HorizonMap.NEAR;
            starts.put(first*12);
            lengths.put(count*12);
            cells+=count;
        }
        starts.flip();
        lengths.flip();
    }

    void draw(double x,double y,double z) {
        if (failed || map.used==0 || glGetInteger(GL_CURRENT_PROGRAM)!=0 ||
                glGetInteger(GL_FOG_MODE)!=GL_LINEAR || glGetInteger(GL_ACTIVE_TEXTURE)!=GL_TEXTURE0 ||
                glGetInteger(GL_TEXTURE_BINDING_2D)==0) return;
        int near=Math.max(32,(int)glGetFloat(GL_FOG_END)/2);
        int ix=(int)Math.floor(x), iz=(int)Math.floor(z);
        int bound=glGetInteger(GL_TEXTURE_BUFFER);
        glActiveTexture(GL_TEXTURE1);
        int previous=glGetInteger(GL_TEXTURE_BINDING_BUFFER);
        glPushAttrib(GL_ENABLE_BIT|GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);
        try {
            if (program==0 && !open()) { failed=true; return; }
            glBindBuffer(GL_TEXTURE_BUFFER,buffer);
            glBindTexture(GL_TEXTURE_BUFFER,texture);
            upload();
            frustum(x,y,z);
            select(ix,iz,near);
            if (!starts.hasRemaining()) return;
            glDisable(GL_CULL_FACE);
            glDisable(GL_ALPHA_TEST);
            glDisable(GL_BLEND);
            glEnable(GL_DEPTH_TEST);
            glDepthFunc(GL_LEQUAL);
            glDepthMask(true);
            glUseProgram(program);
            glUniform2i(origin,ix,iz);
            glUniform3f(fraction,(float)(x-ix),(float)y,(float)(z-iz));
            glUniform1f(cutoff,near);
            glMultiDrawArrays(GL_QUADS,starts,lengths);
            draws++;
        } finally {
            glUseProgram(0);
            glBindTexture(GL_TEXTURE_BUFFER,previous);
            glBindBuffer(GL_TEXTURE_BUFFER,bound);
            glPopAttrib();
            glActiveTexture(GL_TEXTURE0);
            if (failed) close();
        }
    }

    void close() {
        if (texture!=0) glDeleteTextures(texture);
        if (buffer!=0) glDeleteBuffers(buffer);
        if (program!=0) glDeleteProgram(program);
        program=buffer=texture=0;
    }
}
