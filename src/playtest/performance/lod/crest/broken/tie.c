/* rejected-by: terrain/summary */
#include "capsule.h"
void crest(const unsigned char *a, unsigned char *out, unsigned char *scratch) {
  (void)scratch;
  unsigned best = 0;
  out[2] = 255;
  out[3] = 0;
  for (unsigned i = 0; i < 16; i += 4) {
    if (a[i+1] > a[best+1]) best = i;
    if (a[i+2] < out[2]) out[2] = a[i+2];
    out[3] |= a[i+3];
  }
  out[0] = a[best];
  out[1] = a[best+1];
}
