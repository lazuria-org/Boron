package dev.boron;

import java.nio.*;
import org.lwjgl.BufferUtils;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL15.*;

/**
 * Delay the duplicate fixed-function draw until it is actually requested.
 * Only on the verified stock, single-stream path. GL stays on the owner thread.
 */
final class DeferredLists {
    private static final int MASK=32767;
    private final SectionMesh.Layer[] pending=new SectionMesh.Layer[MASK+1];
    private ByteBuffer vertices;
    private IntBuffer packed;
    private int staging;

    void close() {
        if (staging!=0) glDeleteBuffers(staging);
    }
    long avoided, restored, downloads;

    boolean defer(int id,SectionMesh.Layer layer) {
        int key=id&MASK;
        if (pending[key]!=null || layer.words==null || layer.count%6!=0 || !layer.standardTransform()) return false;
        layer.list=id;
        layer.detach();
        pending[key]=layer;
        avoided++;
        return true;
    }

    boolean has(int id) {
        SectionMesh.Layer layer=pending[id&MASK];
        return layer!=null && layer.list==id;
    }

    void forget(int id) {
        if (has(id)) pending[id&MASK]=null;
    }

    void restore(IntBuffer ids) {
        for (int i=ids.position(); i<ids.limit(); i++) restore(ids.get(i));
    }

    void restore(int id) {
        if (!has(id)) return;
        SectionMesh.Layer layer=pending[id&MASK];
        if (vertices==null) vertices=BufferUtils.createByteBuffer(98304*32);
        vertices.clear();
        if (layer.source!=null) {
            // The immutable source remains readable even while the worker encodes it.
            vertices.asIntBuffer().put(layer.source,0,layer.count*8);
        } else {
            if (packed==null) {
                packed=BufferUtils.createIntBuffer(65536*4);
                staging=glGenBuffers();
                int previous=glGetInteger(GL_ARRAY_BUFFER_BINDING);
                glBindBuffer(GL_ARRAY_BUFFER,staging);
                glBufferData(GL_ARRAY_BUFFER,65536L*16,GL_STREAM_READ);
                glBindBuffer(GL_ARRAY_BUFFER,previous);
            }
            layer.location.read(packed,staging);
            SurfaceMesh.expand(packed,vertices.asIntBuffer(),layer.vertices());
            downloads++;
        }
        int before=glGetInteger(GL_ARRAY_BUFFER_BINDING);
        glPushClientAttrib(GL_CLIENT_VERTEX_ARRAY_BIT);
        try {
            glBindBuffer(GL_ARRAY_BUFFER,0);
            glEnableClientState(GL_VERTEX_ARRAY);
            glEnableClientState(GL_TEXTURE_COORD_ARRAY);
            glEnableClientState(GL_COLOR_ARRAY);
            glDisableClientState(GL_NORMAL_ARRAY);
            // The older LWJGL bundled by some launchers only exposes the typed overloads.
            FloatBuffer coordinates = vertices.asFloatBuffer();
            glVertexPointer(3,32,coordinates);
            vertices.position(12);
            glTexCoordPointer(2,32,vertices.asFloatBuffer());
            vertices.position(20);
            glColorPointer(4,true,32,vertices);
            glNewList(id,GL_COMPILE);
            glPushMatrix();
            float[] t=layer.transform;
            for (int i=0;i<16;i+=4) {
                if (t[i]==0) glTranslatef(t[i+1],t[i+2],t[i+3]);
                else glScalef(t[i+1],t[i+2],t[i+3]);
            }
            glDrawArrays(GL_TRIANGLES,0,layer.count);
            glPopMatrix();
            glEndList();
        } finally {
            glPopClientAttrib();
            glBindBuffer(GL_ARRAY_BUFFER,before);
        }
        pending[id&MASK]=null;
        restored++;
    }
}
