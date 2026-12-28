package dev.boron;

/** Bounded render-thread scratch. A worker owns its stream until publication. */
final class Streams {
    static final int MAX_WORDS = 1 << 18;
    static final int LIMIT = 2 << 20;
    private final int[][][] spare = new int[19][16][];
    private final int[] count = new int[19];
    int retained;
    long copied, reused, allocated, scratch;

    int[] copy(int[] source, int n) {
        int[] data=take(n);
        System.arraycopy(source,0,data,0,n);
        copied+=4L*n;
        return data;
    }

    int[] take(int n) {
        int words=n>MAX_WORDS ? n : Integer.highestOneBit(n-1)<<1;
        int bucket=Integer.numberOfTrailingZeros(words);
        int[] data;
        if (words<=MAX_WORDS && count[bucket]!=0) {
            int p=--count[bucket];
            data=spare[bucket][p];
            spare[bucket][p]=null;
            reused+=4L*words;
            retained-=words;
        } else {
            data=new int[words];
            allocated+=4L*words;
        }
        return data;
    }

    void recycle(int[] data) {
        if (data==null || data.length>MAX_WORDS || retained+data.length>LIMIT) return;
        int bucket=Integer.numberOfTrailingZeros(data.length);
        if (count[bucket]==spare[bucket].length) return;
        spare[bucket][count[bucket]++]=data;
        retained+=data.length;
    }
}
