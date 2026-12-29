/* Time only in-memory batches. Keep every output observable, including warmups. */
#define _POSIX_C_SOURCE 200809L
#include <capsule_c/tasks.h>
#include "crest/capsule.h"
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

enum { COUNT = 53125 };
static _Alignas(64) unsigned char rows[COUNT][16], want[COUNT][4], actual[COUNT][4];

static void read_all(const char *name, void *bytes, size_t length) {
  FILE *f = fopen(name, "rb");
  if (!f || fread(bytes, 1, length, f) != length || fgetc(f) != EOF || ferror(f) || fclose(f)) {
    fprintf(stderr, "invalid corpus %s\n", name);
    exit(2);
  }
}

static uint64_t ns(void) {
  struct timespec now;
  if (clock_gettime(CLOCK_MONOTONIC, &now)) exit(2);
  return (uint64_t)now.tv_sec * 1000000000u + (uint64_t)now.tv_nsec;
}

/* Historical fixed grouping, kept as a control beside the generated map. */
static void group(const unsigned char *in, unsigned char *out, unsigned char *scratch) {
  (void)scratch;
  for (int k = 0; k < 125; k++) {
    unsigned char one = 0;
    crest(in + 16*k, out + 4*k, &one);
  }
}

CAP_DEFINE_MAP(tiles, crest, 16, 4, 1);

static void measure(size_t workers, size_t grain, size_t records) {
  unsigned char scratch[4] = {0};
  cap_pool *team = workers ? cap_pool_open(workers, NULL) : NULL;
  if (workers && !team) exit(2);
  cap_batch b = {
    .width = {16*records, 4*records, 1}, .count = COUNT/records,
    .input_stride = 16*records, .output_stride = 4*records,
    .input = (const unsigned char *)rows, .input_capacity = sizeof rows,
    .output = (unsigned char *)actual, .output_capacity = sizeof actual,
    .scratch = scratch, .scratch_capacity = sizeof scratch, .grain = grain
  };
  for (int trial = 0; trial < 35; trial++) {
    uint64_t start = ns();
    if (workers) {
      cap_status result = records == 1 ? cap_pool_map(team, &tiles, &b) : cap_pool_run(team, group, &b);
      if (result != CAP_DONE) exit(2);
    } else {
      for (int i = 0; i < COUNT; i++) {
        scratch[0] = 0;
        crest(rows[i], actual[i], scratch);
      }
    }
    uint64_t elapsed = ns() - start;
    if (memcmp(actual, want, sizeof want)) {
      fprintf(stderr, "wrong batch at workers=%zu grain=%zu\n", workers, grain);
      exit(1);
    }
    if (trial >= 5) printf("%zu %zu %zu %llu\n", workers, grain, records, (unsigned long long)elapsed);
  }
  cap_pool_close(team);
}

int main(void) {
  read_all("rows.bin", rows, sizeof rows);
  read_all("expected.bin", want, sizeof want);
  measure(0, 0, 1);
  for (size_t n = 1; n <= 4; n *= 2) measure(n, 0, 1);
  measure(2, 4096, 1);
  measure(4, 4096, 1);
  for (size_t n = 1; n <= 4; n *= 2) measure(n, 0, 125);
  return 0;
}
