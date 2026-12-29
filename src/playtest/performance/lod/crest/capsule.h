#pragma once
/* Four surface records, NW, NE, SW, SE. Each contains the highest
 * block's ID, top Y plus one, minimum top and a union of coverage flags.
 * Ties pick the greater unsigned ID. Zero top denotes empty sky.
 * All byte patterns are defined. Input, output and scratch are disjoint
 * loans of 16, 4 and 1 bytes respectively, valid only for this call. */
void crest(const unsigned char *input, unsigned char *out, unsigned char *scratch);
