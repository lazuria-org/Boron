/* Offline mesh for the Playtest client. Coordinates span [-radius, radius)
 * chunks, grouped in 8 by 8 regions. Tile inputs stay in the private lab. */
#include <capsule_c/tasks.h>
#include "crest/capsule.h"
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

enum { MAX = 256, TILE = 32, REGION = 8, BLOCKS = 16, AREA = 256, CHUNKS = TILE*TILE };
typedef uint8_t row[4];
typedef struct { uint8_t id, y; } column;
typedef struct { uint16_t x, z; uint8_t high, low, id, code; } quad;
_Static_assert(sizeof(quad) == 8 && sizeof(column) == 2, "packed fields");
static column *surface;
static uint8_t *seen;
static int radius, side;
static size_t cells, faces, edges, transitions;
static column raw[CHUNKS][AREA];
static row levels[CHUNKS * AREA], folded[CHUNKS * AREA/4];
static uint8_t input[CHUNKS * AREA/4][16], scratch[4];
static quad group[5 * REGION * REGION * AREA];
static int count;
CAP_DEFINE_MAP(summarize, crest, 16, 4, 1);

static void check(int ok, const char *why) {
    if (!ok) { fprintf(stderr, "horizon failed, %s\n", why); exit(1); }
}

static size_t at(int x, int z) { return (size_t)(z * side + x); }

static int detail(int x, int z) {
    int cx = x / BLOCKS - radius, cz = z / BLOCKS - radius;
    int a = cx < 0 ? -1 - cx : cx, b = cz < 0 ? -1 - cz : cz;
    int r = a > b ? a : b;
    return r < 8 ? 0 : r < 16 ? 1 : r < 32 ? 2 : r < 64 ? 3 : 4;
}

/* Deliberately separate from the four-child kernel and its traversal. */
static void publish(int cx, int cz, int index, int level) {
    int step = 1 << level, width = BLOCKS / step;
    for (int j = 0; j < width; j++) for (int i = 0; i < width; i++) {
        const uint8_t *v = levels[(index * width + j) * width + i];
        column best = {0};
        for (int dz = 0; dz < step; dz++) for (int dx = 0; dx < step; dx++) {
            column p = raw[index][(j*step+dz)*BLOCKS + i*step+dx];
            check(p.y <= 128 && (p.id == 0) == (p.y == 0), "invalid height");
            if (p.y > best.y || (p.y == best.y && p.id > best.id)) best = p;
        }
        check(best.id == v[0] && best.y == v[1], "direct scan mismatch");
        for (int dz = 0; dz < step; dz++) for (int dx = 0; dx < step; dx++)
            surface[at(cx*BLOCKS+i*step+dx,cz*BLOCKS+j*step+dz)] = (column){v[0],v[1]};
        cells++;
    }
}

static void load(cap_pool *pool, int tx, int tz) {
    char name[64];
    snprintf(name, sizeof name, "%d_%d.tile", tx, tz);
    FILE *f = fopen(name, "rb");
    if (!f) { perror(name); exit(2); }
    check(fread(raw, sizeof raw, 1, f) == 1 && fgetc(f) == EOF && !ferror(f), "invalid tile size");
    check(!fclose(f), "tile close");
    for (int i = 0; i < CHUNKS; i++) for (int j = 0; j < AREA; j++) {
        column v = raw[i][j];
        uint8_t *a = levels[i * AREA + j];
        a[0] = v.id; a[1] = v.y; a[2] = v.y; a[3] = 0;
    }
    for (int level = 0, w = BLOCKS; level <= 4; level++, w /= 2) {
        for (int i = 0; i < CHUNKS; i++) {
            int x = tx*TILE - TILE/2 + i%TILE + radius, z = tz*TILE - TILE/2 + i/TILE + radius;
            if (x >= 0 && z >= 0 && x < 2*radius && z < 2*radius &&
                detail(x*BLOCKS,z*BLOCKS) == level) publish(x,z,i,level);
        }
        if (w == 1) break;
        size_t n = 0;
        for (int row0 = 0; row0 < CHUNKS*w; row0 += 2) for (int x = 0; x < w; x += 2) {
            memcpy(input[n], levels + row0*w+x, 8);
            memcpy(input[n++] + 8, levels + (row0+1)*w+x, 8);
        }
        cap_batch b = {{16,4,1}, n, 16, 4, (uint8_t *)input, sizeof input,
                       (uint8_t *)folded, sizeof folded, scratch, sizeof scratch, 0};
        check(cap_pool_map(pool, &summarize, &b) == CAP_DONE, "reduction refused");
        memcpy(levels, folded, n * sizeof(row));
    }
}

static void emit(int x, int z, int level, int face, column top, uint8_t low) {
    check((size_t)count < sizeof group / sizeof *group, "region overflow");
    group[count++] = (quad){(uint16_t)x,(uint16_t)z,top.y,low,top.id,(uint8_t)(face*16+level)};
}

static const int dx[] = {0,-1,1,0,0}, dz[] = {0,0,0,-1,1};

static void cell(int x, int z, int level) {
    int w = 1 << level;
    column top = surface[at(x,z)];
    if (!top.y) return;
    emit(x,z,level,0,top,top.y);
    for (int face = 1; face <= 4; face++) {
        int ex = x + (face == 2 ? w-1 : 0), ez = z + (face == 4 ? w-1 : 0);
        int nx = ex + dx[face], nz = ez + dz[face];
        if (nx < 0 || nz < 0 || nx >= side || nz >= side) continue;
        int other = detail(nx,nz);
        int segment = other < level ? other : level;
        for (int k = 0; k < w; k += 1 << segment) {
            int ox = face >= 3 ? k : 0, oz = face <= 2 ? k : 0;
            uint8_t low = surface[at(nx+ox,nz+oz)].y;
            if (top.y > low) {
                emit(ex+ox,ez+oz,segment,face,top,low);
                if (other != level) transitions++;
            }
        }
    }
}

/* Decode every unit of every strip before allowing it into the GL client. */
static void inspect(quad q) {
    int face = q.code >> 4, length = 1 << (q.code & 15);
    check(face <= 4 && length <= BLOCKS, "bad strip");
    for (int j = 0; j < (face >= 3 ? 1 : length); j++)
        for (int i = 0; i < (face == 1 || face == 2 ? 1 : length); i++) {
            int x = q.x+i, z = q.z+j, nx = x+dx[face], nz = z+dz[face];
            check(x < side && z < side && nx >= 0 && nz >= 0 && nx < side && nz < side, "outside surface");
            size_t pos = at(x,z);
            column top = surface[pos];
            check(q.id == top.id && q.high == top.y && q.low == surface[at(nx,nz)].y, "incorrect height");
            check(!(seen[pos] & (1 << face)), "duplicate strip");
            seen[pos] |= (uint8_t)(1u << face);
        }
}

static void verify(void) {
    for (int z = 0; z < side; z++) for (int x = 0; x < side; x++) {
        int y = surface[at(x,z)].y, mask = y > 0;
        for (int face = 1; face <= 4; face++) {
            int nx = x+dx[face], nz = z+dz[face];
            if (nx >= 0 && nz >= 0 && nx < side && nz < side && y > surface[at(nx,nz)].y) {
                mask |= 1 << face;
                edges++;
            }
        }
        check(seen[at(x,z)] == mask, "hole or extra face");
    }
}

static void word(FILE *out, int value) {
    uint32_t v = (uint32_t)value;
    check(fwrite(&v, sizeof v, 1, out) == 1, "write header");
}

int main(int argc, char **argv) {
    uint16_t little = 1;
    check(*(uint8_t *)&little && argc == 3, "expected little-endian host, radius and output");
    radius = !strcmp(argv[1],"256") ? 256 : !strcmp(argv[1],"128") ? 128 : !strcmp(argv[1],"32") ? 32 : 0;
    check(radius && radius <= MAX, "invalid radius");
    side = 2*radius*BLOCKS;
    surface = calloc((size_t)(side*side), sizeof *surface);
    seen = calloc((size_t)(side*side), 1);
    cap_pool *pool = cap_pool_open(4,NULL);
    check(surface && seen && pool, "storage");
    for (int tz = -radius/TILE; tz <= radius/TILE; tz++)
        for (int tx = -radius/TILE; tx <= radius/TILE; tx++) load(pool,tx,tz);
    cap_pool_close(pool);
    FILE *out = fopen(argv[2],"wbx");
    check(out != NULL, "need a new output path");
    word(out,0x31485242); word(out,radius); word(out,REGION); word(out,777777);
    for (int gz = 0; gz < 2*radius; gz += REGION) for (int gx = 0; gx < 2*radius; gx += REGION) {
        count = 0;
        for (int cx = gx; cx < gx+REGION; cx++) for (int cz = gz; cz < gz+REGION; cz++) {
            int level = detail(cx*BLOCKS,cz*BLOCKS);
            for (int z = 0; z < BLOCKS; z += 1 << level)
                for (int x = 0; x < BLOCKS; x += 1 << level) cell(cx*BLOCKS+x,cz*BLOCKS+z,level);
        }
        for (int i = 0; i < count; i++) inspect(group[i]);
        word(out,count);
        check(fwrite(group,sizeof *group,(size_t)count,out) == (size_t)count, "write strips");
        faces += (size_t)count;
    }
    verify();
    check(transitions != 0 && !fclose(out), "no transitions or failed close");
    printf("radius=%d chunks=%d columns=%d cells=%zu quads=%zu wallUnits=%zu transitionQuads=%zu\n",
           radius,4*radius*radius,side*side,cells,faces,edges,transitions);
    free(surface);
    free(seen);
}
