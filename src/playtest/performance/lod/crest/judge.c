#include "capsule.h"
#include <capsule_c/judge.h>
#include <capsule_c/tasks.h>
#include <stdio.h>
#include <string.h>

const cap_widths capsule_task_widths = {16, 4, 1};

static void oracle(const unsigned char *in, unsigned char *out, unsigned char *scratch) {
  (void)scratch;
  unsigned best = 0, lowest = 255, flags = 0;
  for (unsigned i = 0; i < 16; i += 4) {
    if (in[i+1] > in[best+1] || (in[i+1] == in[best+1] && in[i] > in[best])) best = i;
    if (in[i+2] < lowest) lowest = in[i+2];
    flags |= in[i+3];
  }
  out[0] = in[best];
  out[1] = in[best+1];
  out[2] = (unsigned char)lowest;
  out[3] = (unsigned char)flags;
}

static cap_verdict compare(cap_fn fn, char *why, size_t room) {
  unsigned char in[16], expected[4], actual[4], scratch[1] = {0};
  for (unsigned n = 0; n < 4096; n++) {
    for (unsigned i = 0; i < 4; i++) {
      in[4*i] = (unsigned char)(n + i * 71);
      in[4*i+1] = (unsigned char)(n < 256 ? n : (n >> i) & 127);
      in[4*i+2] = (unsigned char)(n * (i + 1));
      in[4*i+3] = (unsigned char)(1u << ((n+i) % 8));
    }
    oracle(in, expected, scratch);
    ((cap_kernel)fn)(in, actual, scratch);
    if (memcmp(actual, expected, 4)) {
      snprintf(why, room, "case %u, heights %u %u %u %u", n, in[1], in[5], in[9], in[13]);
      return CAP_FAIL;
    }
  }
  snprintf(why, room, "4096 cases including ties and flags");
  return CAP_PASS;
}

static void workload(cap_fn f) {
  unsigned char in[16] = {0}, out[4], scratch[1] = {0};
  for (unsigned n = 0; n < 4096; n++) {
    in[n % 16] = (unsigned char)(n / 16);
    ((cap_kernel)f)(in, out, scratch);
  }
}

static const cap_check checks[] = {{"terrain/summary", "Compared", compare}};
static const cap_judge judge = {
  .symbol = "crest", .reference = (cap_fn)oracle, .checks = checks, .count = 1,
  .work = workload, .units = 4096
};
const cap_judge *capsule_judge(void) { return &judge; }
