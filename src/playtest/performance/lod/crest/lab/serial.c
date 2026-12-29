#include "capsule.h"

void crest(const unsigned char *a, unsigned char *out, unsigned char *scratch) {
  (void)scratch;
  unsigned rank = 0, floor = 255, flags = 0;
#define MERGE(i) { \
  unsigned v = (unsigned)a[i] | ((unsigned)a[(i)+1] << 8); \
  rank = v * (v > rank) + rank * (v <= rank); \
  floor = floor * (floor < a[(i)+2]) + (unsigned)a[(i)+2] * (floor >= a[(i)+2]); \
  flags |= a[(i)+3]; \
}
  MERGE(0);
  MERGE(4);
  MERGE(8);
  MERGE(12);
#undef MERGE
  out[0] = (unsigned char)(rank & 255u);
  out[1] = (unsigned char)(rank >> 8);
  out[2] = (unsigned char)floor;
  out[3] = (unsigned char)flags;
}
