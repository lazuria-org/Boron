/* Verify the pyramid against direct scans of a private, populated overworld.
 * The meshes are CPU data. The outside of the capture has no known neighbor. */
#include "crest/capsule.h"
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

enum { SIDE = 400, CHUNKS = 25, LEVELS = 5, CELLS = SIDE * SIDE };
typedef unsigned char cell[4];
typedef struct {
  uint16_t x, z;
  uint8_t top, bottom, material, code;
} quad;
_Static_assert(sizeof(quad) == 8, "eight bytes per strip");

static cell pyramid[LEVELS][CELLS];
static unsigned char mixed[LEVELS][CELLS];
static cell view[CELLS];
static unsigned char seen[5][CELLS];
static quad mesh[5 * CELLS];

static void require(int ok, const char *message) {
  if (!ok) {
    fprintf(stderr, "lod failed, %s\n", message);
    exit(1);
  }
}

static FILE *open_file(const char *name, const char *mode) {
  FILE *f = fopen(name, mode);
  if (!f) { perror(name); exit(2); }
  return f;
}

static void load(void) {
  FILE *f = open_file("surface.bin", "rb");
  for (int cz = 0; cz < CHUNKS; cz++) for (int cx = 0; cx < CHUNKS; cx++)
    for (int z = 0; z < 16; z++)
      require(fread(pyramid[0] + (cz * 16 + z) * SIDE + cx * 16, 4, 16, f) == 16, "short surface");
  require(fgetc(f) == EOF && !ferror(f), "trailing surface bytes");
  require(!fclose(f), "surface close");
  for (int i = 0; i < CELLS; i++) {
    const unsigned char *a = pyramid[0][i];
    require(a[1] == a[2] && a[1] <= 128 && (a[0] == 0) == (a[1] == 0), "invalid column");
    require(a[3] == 1 || a[3] == 2 || a[3] == 4 || a[3] == 8, "invalid coverage");
  }
}

static void scan(int x, int z, int size, cell out) {
  cell answer = {0, 0, 255, 0};
  for (int row = z; row < z + size; row++) for (int col = x; col < x + size; col++) {
    const unsigned char *a = pyramid[0][row * SIDE + col];
    if (a[1] > answer[1] || (a[1] == answer[1] && a[0] > answer[0])) {
      answer[0] = a[0];
      answer[1] = a[1];
    }
    if (a[1] < answer[2]) answer[2] = a[1];
    answer[3] |= a[3];
  }
  memcpy(out, answer, 4);
}

static void build(void) {
  FILE *inputs = open_file("rows.bin", "wbx"), *answers = open_file("expected.bin", "wbx");
  for (int level = 1; level < LEVELS; level++) {
    int step = 1 << level, half = step / 2, rows = 0, worst = 0;
    unsigned long error = 0;
    for (int z = 0; z < SIDE; z += step) for (int x = 0; x < SIDE; x += step) {
      unsigned char a[16], scratch = 0;
      cell direct;
      int index = z * SIDE + x;
      for (int child = 0; child < 4; child++)
        memcpy(a + 4 * child, pyramid[level-1][index + half * ((child & 1) + SIDE * (child / 2))], 4);
      for (int k = 0; k < 4; k++) {
        int child = index + half * ((k & 1) + SIDE * (k / 2));
        if (mixed[level-1][child] || a[0] != a[k*4]) mixed[level][index] = 1;
      }
      unsigned char *out = pyramid[level][index];
      crest(a, out, &scratch);
      scan(x, z, step, direct);
      require(!memcmp(direct, out, 4), "reduction disagrees with full scan");
      require(fwrite(a, 16, 1, inputs) == 1 && fwrite(direct, 4, 1, answers) == 1, "corpus write");
      for (int j = 0; j < step; j++) for (int i = 0; i < step; i++) {
        int rise = out[1] - pyramid[0][index + j * SIDE + i][1];
        require(rise >= 0, "lost peak");
        error += (unsigned)rise;
        if (rise > worst) worst = rise;
      }
      rows++;
    }
    printf("level=%d step=%d samples=%d mean_rise=%.3f max_rise=%d\n",
           level, step, rows, (double)error / CELLS, worst);
  }
  require(!fclose(inputs) && !fclose(answers), "corpus close");
}

/* Refine a tile if height error would exceed two blocks, or if its
 * coverage categories differ. Never invent the material of a custom block. */
static int project(int x, int z, int level, int adaptive) {
  int size = 1 << level;
  const unsigned char *p = pyramid[level][z * SIDE + x];
  if (adaptive && level && (p[1] - p[2] > 2 || (p[3] & (p[3] - 1)) ||
                            (adaptive == 3 && p[1] != p[2]) || (adaptive >= 2 && mixed[level][z * SIDE + x]))) {
    int count = 0;
    for (int k = 0; k < 4; k++)
      count += project(x + (k % 2) * size / 2, z + (k / 2) * size / 2, level - 1, adaptive);
    return count;
  }
  for (int j = 0; j < size; j++) for (int i = 0; i < size; i++)
    memcpy(view[(z + j) * SIDE + x + i], p, 4);
  return 1;
}

/* Directions are top, west, east, north, south. At a seam, the higher
 * column emits the wall once. Vertical strips also run in the XZ plane. */
static int bottom(int x, int z, int face) {
  static const int dx[] = {0, -1, 1, 0, 0}, dz[] = {0, 0, 0, -1, 1};
  int a = x + dx[face], b = z + dz[face];
  if (a < 0 || b < 0 || a >= SIDE || b >= SIDE) return 256;
  return face ? view[b * SIDE + a][1] : 0;
}

static int emit(int merge) {
  int count = 0;
  for (int face = 0; face < 5; face++) {
    int along_z = face == 1 || face == 2;
    for (int line = 0; line < SIDE; line++) for (int t = 0; t < SIDE;) {
      int x = along_z ? line : t, z = along_z ? t : line;
      int low = bottom(x, z, face), run = 1;
      const unsigned char *p = view[z * SIDE + x];
      if (p[1] > low) {
        while (merge && (t % 16) + run < 16) {
          int nx = x + (along_z ? 0 : run), nz = z + (along_z ? run : 0);
          const unsigned char *next = view[nz * SIDE + nx];
          if (next[0] != p[0] || next[1] != p[1] || bottom(nx, nz, face) != low) break;
          run++;
        }
        require(count < 5 * CELLS, "mesh capacity");
        mesh[count++] = (quad){(uint16_t)x, (uint16_t)z, p[1], (uint8_t)low, p[0],
                               (uint8_t)(face * 16 + run - 1)};
      }
      t += run;
    }
  }
  return count;
}

/* Decode every strip into oriented unit columns. An independent walk
 * below requires exactly one wall for every unequal pair of neighbors. */
static int verify(int count) {
  memset(seen, 0, sizeof seen);
  for (int i = 0; i < count; i++) {
    quad q = mesh[i];
    int face = q.code >> 4, run = 1 + (q.code & 15);
    require(face <= 4 && q.x < SIDE && q.z < SIDE, "invalid face");
    int along_z = face == 1 || face == 2;
    require((along_z ? q.z : q.x) % 16 + run <= 16, "strip leaves chunk");
    for (int k = 0; k < run; k++) {
      int pos = q.z * SIDE + q.x + k * (along_z ? SIDE : 1);
      require(!seen[face][pos] && q.material == view[pos][0] &&
              q.top == view[pos][1] && q.top > q.bottom, "overlap or wrong surface");
      seen[face][pos] = (unsigned char)(q.bottom + 1);
    }
  }
  int seams = 0;
  for (int i = 0; i < CELLS; i++) {
    int x = i % SIDE, z = i / SIDE, y = view[i][1];
    int adjacent[] = {0, x ? view[i-1][1] : y, x+1 < SIDE ? view[i+1][1] : y,
                     z ? view[i-SIDE][1] : y, z+1 < SIDE ? view[i+SIDE][1] : y};
    for (int face = 0; face < 5; face++) {
      int want = y > adjacent[face] ? adjacent[face] + 1 : 0;
      require(seen[face][i] == want, "hole or extra face");
      if (want && ((face == 1 && x % 16 == 0) || (face == 2 && x % 16 == 15) ||
                   (face == 3 && z % 16 == 0) || (face == 4 && z % 16 == 15))) seams++;
    }
  }
  return seams;
}

static void scene(int adaptive) {
  int leaves = 0, worst = 0, changed = 0;
  for (int z = 0; z < CHUNKS; z++) for (int x = 0; x < CHUNKS; x++) {
    int dx = abs(x-12), dz = abs(z-12), r = dx > dz ? dx : dz;
    int level = r <= 2 ? 0 : r <= 5 ? 1 : r <= 8 ? 2 : r <= 10 ? 3 : 4;
    for (int j = 0; j < 16; j += 1 << level) for (int i = 0; i < 16; i += 1 << level)
      leaves += project(x*16+i, z*16+j, level, adaptive);
  }
  for (int i = 0; i < CELLS; i++) {
    int delta = view[i][1] - pyramid[0][i][1];
    require(delta >= 0 && (!adaptive || (delta <= 2 && view[i][3] == pyramid[0][i][3])), "excess error");
    if (delta > worst) worst = delta;
    changed += view[i][0] != pyramid[0][i][0];
  }
  require(adaptive < 2 || !changed, "material mismatch");
  require(adaptive != 3 || worst == 0, "height mismatch");
  int single = emit(0), seams = verify(single);
  int strips = emit(1);
  require(verify(strips) == seams && strips <= single, "seam mismatch");
  printf("adaptive=%d leaves=%d max_rise=%d changed_ids=%d unit_faces=%d strips=%d bytes=%zu seam_walls=%d\n",
         adaptive, leaves, worst, changed, single, strips, sizeof(quad)*(size_t)strips, seams);
}

int main(void) {
  load();
  build();
  scene(0);
  scene(1);
  scene(2);
  scene(3);
  return 0;
}
