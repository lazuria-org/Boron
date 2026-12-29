#include "capsule.h"

/* Form the two-byte rank explicitly so host byte order is irrelevant. */
void crest(const unsigned char *a, unsigned char *out, unsigned char *scratch) {
  (void)scratch;
#define RANK(i) ((unsigned)a[i] | ((unsigned)a[(i)+1] << 8))
  unsigned nw = RANK(0), ne = RANK(4), sw = RANK(8), se = RANK(12);
#undef RANK
  /* A comparison produces zero or one. Toggle only the differing bits. */
#define PICK(x,y,take_y) ((unsigned)(x) ^ (((unsigned)(x) ^ (unsigned)(y)) * (unsigned)(take_y)))
  unsigned north = PICK(nw, ne, ne > nw);
  unsigned south = PICK(sw, se, se > sw);
  unsigned top = PICK(north, south, south > north);
  unsigned lo = PICK(a[2], a[6], a[6] < a[2]);
  unsigned hi = PICK(a[10], a[14], a[14] < a[10]);
  out[0] = (unsigned char)(top & 255u);
  out[1] = (unsigned char)(top >> 8);
  out[2] = (unsigned char)PICK(lo, hi, hi < lo);
  out[3] = (unsigned char)(a[3] | a[7] | a[11] | a[15]);
#undef PICK
}
