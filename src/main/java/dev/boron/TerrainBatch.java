package dev.boron;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.ContextCapabilities;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GLContext;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL13.*;
import static org.lwjgl.opengl.GL31.*;
import static org.lwjgl.opengl.GL30.GL_RGBA32UI;
import static org.lwjgl.opengl.NVFogDistance.*;

/** One ordered run of sections across terrain buffers. Owned by the render thread. */
final class TerrainBatch {
    private static final int LIMIT = 256;
    // The four client matrix operations round at different boundaries. Collapsing the
    // translations into one world-space offset changes which texel wins at chunk seams.
    private static final String VERTEX =
        "#version 400 compatibility\n"
        + "#extension GL_ARB_shader_draw_parameters : require\n"
        + "uniform usamplerBuffer surface[" + RegionBuffers.SLABS + "];\n"
        + "uniform vec4 offsets[" + LIMIT + "];\n"
        + "void main() {\n"
        + "    precise mat4 m = gl_ModelViewMatrix;\n"
        + "    vec3 t = offsets[gl_DrawIDARB].xyz;\n"
        + "    m[3] = (m[0]*t.x + m[1]*t.y) + (m[2]*t.z + m[3]);\n"
        + "    m[3] = (m[0]*-8. + m[1]*-8.) + (m[2]*-8. + m[3]);\n"
        + "    m[0] *= 1.000001; m[1] *= 1.000001; m[2] *= 1.000001;\n"
        + "    m[3] = (m[0]*8. + m[1]*8.) + (m[2]*8. + m[3]);\n"
        + "    uvec4 data = texelFetch(surface[int(offsets[gl_DrawIDARB].w)], gl_VertexID);\n"
        + "    int key = int(data.x);\n"
        + "    vec4 v;\n"
        + "    if (key < 0) v = vec4(uintBitsToFloat(texelFetch(surface[int(offsets[gl_DrawIDARB].w)], gl_VertexID-key).xyz), 1.);\n"
        + "    else if (key >= (1 << 30)) v = vec4(vec3(key&1023, (key>>10)&1023, (key>>20)&1023)*(1./32.), 1.);\n"
        + "    else {\n"
        + "        int start = key >> 12;\n"
        + "        int corner = key >> (3*(gl_VertexID & 3));\n"
        + "        v = vec4((start & 31)+(corner & 1), ((start >> 5) & 31)+((corner >> 1) & 1),\n"
        + "            (start >> 10)+((corner >> 2) & 1), 1.);\n"
        + "    }\n"
        + "    precise vec3 eye = (fma(m[3], vec4(v.w), fma(m[2], vec4(v.z),\n"
        + "        fma(m[1], vec4(v.y), m[0]*v.x)))).xyz;\n"
        + "    precise float d = fma(eye.z, eye.z, fma(eye.y, eye.y, eye.x*eye.x));\n"
        + "    precise float distance = 1. / abs(inversesqrt(d));\n"
        + "    mat4 q = gl_ProjectionMatrix * m;\n"
        + "    gl_Position = q[1]*v.y + q[0]*v.x + q[2]*v.z + q[3]*v.w;\n"
        + "    precise vec4 color = vec4((data.wwww >> uvec4(0,8,16,24)) & 255u) * (1./255.);\n"
        + "    gl_FrontColor = gl_BackColor = color;\n"
        + "    gl_TexCoord[0] = gl_TextureMatrix[0] * vec4(uintBitsToFloat(data.yz),0.,1.);\n"
        + "    gl_FogFragCoord = distance;\n"
        + "}\n";

    // A separate multiply/subtract, or fusing the final mix, changes color bytes.
    private static final String FRAGMENT =
        "#version 400 compatibility\n"
        + "uniform sampler2D atlas;\n"
        + "void main() {\n"
        + "    vec4 base = texture2D(atlas, gl_TexCoord[0].xy) * gl_Color;\n"
        + "    precise float amount = clamp(fma(-gl_FogFragCoord, gl_Fog.scale,\n"
        + "        gl_Fog.end*gl_Fog.scale), 0., 1.);\n"
        + "    precise vec3 color = mix(gl_Fog.color.xyz, base.xyz, amount);\n"
        + "    gl_FragColor = vec4(color, base.a);\n"
        + "}\n";

    private final IntBuffer first = BufferUtils.createIntBuffer(LIMIT);
    private final IntBuffer counts = BufferUtils.createIntBuffer(LIMIT);
    private final FloatBuffer transforms = BufferUtils.createFloatBuffer(4*LIMIT);
    private int program, offsets;
    private final int[] previous = new int[RegionBuffers.SLABS];
    private final int[] textures = new int[RegionBuffers.SLABS];
    private int count, unit;
    long mixed;
    private boolean active;
    long calls, sections;

    void open() {
        ContextCapabilities caps = GLContext.getCapabilities();
        if (!caps.OpenGL40 || !caps.GL_NV_fog_distance
                || !glGetString(GL_EXTENSIONS).contains("GL_ARB_shader_draw_parameters")) return;
        if (glGetInteger(GL_MAX_TEXTURE_BUFFER_SIZE)<2097152) return;
        int candidate = glCreateProgram();
        if (candidate == 0) return;
        try {
            IntBuffer ok = BufferUtils.createIntBuffer(4);
            if (!attach(candidate, GL_VERTEX_SHADER, VERTEX, ok)
                    || !attach(candidate, GL_FRAGMENT_SHADER, FRAGMENT, ok)) return;
            glLinkProgram(candidate);
            glGetProgram(candidate, GL_LINK_STATUS, ok);
            if (ok.get(0) == 0) return;
            offsets = glGetUniformLocation(candidate, "offsets[0]");
            int[] samplers = new int[textures.length];
            for (int i=0; i<samplers.length; i++) {
                samplers[i]=glGetUniformLocation(candidate,"surface["+i+"]");
                if (samplers[i]<0) return;
            }
            if (offsets>=0) {
                int current=glGetInteger(GL_CURRENT_PROGRAM);
                glUseProgram(candidate);
                for (int i=0; i<samplers.length; i++) glUniform1i(samplers[i],i+1);
                glUseProgram(current);
                program = candidate;
            }
        } finally {
            if (program == 0) glDeleteProgram(candidate);
        }
    }

    private static boolean attach(int program, int type, String source, IntBuffer ok) {
        int shader = glCreateShader(type);
        if (shader == 0) return false;
        try {
            glShaderSource(shader, source);
            glCompileShader(shader);
            glGetShader(shader, GL_COMPILE_STATUS, ok);
            if (ok.get(0) == 0) return false;
            glAttachShader(program, shader);
            return true;
        } finally {
            glDeleteShader(shader);
        }
    }

    boolean linked() { return program != 0; }
    int texture(int id) {
        int texture = glGenTextures();
        if (texture==0) return 0;
        int old = glGetInteger(GL_TEXTURE_BINDING_BUFFER);
        glBindTexture(GL_TEXTURE_BUFFER,texture);
        glTexBuffer(GL_TEXTURE_BUFFER,GL_RGBA32UI,id);
        glBindTexture(GL_TEXTURE_BUFFER,old);
        return texture;
    }

    // Each slab stays on its own texture unit until this ordered run ends.
    // The spare component of each offset selects its slab in the shader.
    void bind(int texture) {
        for (int i=0; i<count; i++) {
            if (textures[i]==texture) {
                unit=i;
                return;
            }
        }
        if (count==textures.length) end();
        if (count==1) mixed++;
        unit=count++;
        textures[unit]=texture;
        glActiveTexture(GL_TEXTURE1+unit);
        previous[unit]=glGetInteger(GL_TEXTURE_BINDING_BUFFER);
        glBindTexture(GL_TEXTURE_BUFFER,texture);
        glActiveTexture(GL_TEXTURE0);
    }

    boolean available() {
        return program != 0 && glGetInteger(GL_ACTIVE_TEXTURE) == GL_TEXTURE0
            && glGetInteger(GL_CURRENT_PROGRAM) == 0
            && glIsEnabled(GL_FOG) && glGetInteger(GL_FOG_MODE) == GL_LINEAR
            && glGetInteger(GL_FOG_DISTANCE_MODE_NV) == GL_EYE_RADIAL_NV
            && glIsEnabled(GL_TEXTURE_2D) && !glIsEnabled(GL_LIGHTING);
    }

    void add(int base, SectionMesh.Layer layer) {
        if (!active) {
            glUseProgram(program);
            active = true;
        }
        first.put(base);
        counts.put(layer.vertices());
        transforms.put(layer.transform, 1, 3).put((float)unit);
        if (!first.hasRemaining()) flush();
    }

    void flush() {
        if (first.position() == 0) return;
        calls++;
        sections += first.position();
        first.flip();
        counts.flip();
        transforms.flip();
        glUniform4(offsets, transforms);
        GL14.glMultiDrawArrays(GL_QUADS, first, counts);
        transforms.clear();
        first.clear();
        counts.clear();
    }

    void end() {
        if (active) {
            flush();
            glUseProgram(0);
            active=false;
        }
        if (count>0) {
            while (count>0) {
                --count;
                glActiveTexture(GL_TEXTURE1+count);
                glBindTexture(GL_TEXTURE_BUFFER,previous[count]);
            }
            glActiveTexture(GL_TEXTURE0);
        }
    }

    void close() {
        if (program != 0) glDeleteProgram(program);
        program = 0;
    }
}
