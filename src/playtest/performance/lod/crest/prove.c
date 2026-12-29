#include "capsule.h"
int main(void) {
  unsigned char in[16], out[4], scratch[1] = {0};
  __CPROVER_havoc_object(in);
  crest(in, out, scratch);
  int has_peak = 0, has_low = 0;
  unsigned flags = 0;
  for (unsigned i = 0; i < 16; i += 4) {
    __CPROVER_assert(out[1] > in[i+1] || (out[1] == in[i+1] && out[0] >= in[i]), "peak dominates");
    __CPROVER_assert(out[2] <= in[i+2], "lower bound");
    flags |= in[i+3];
    has_peak |= out[0] == in[i] && out[1] == in[i+1];
    has_low |= out[2] == in[i+2];
  }
  __CPROVER_assert(has_peak && has_low && flags == out[3], "both extrema witnessed and all flags preserved");
  return 0;
}
